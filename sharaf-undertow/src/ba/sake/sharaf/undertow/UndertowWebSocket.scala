package ba.sake.sharaf.undertow

import java.io.IOException
import java.nio.charset.StandardCharsets.UTF_8
import java.util.concurrent.{CompletableFuture, CountDownLatch, ExecutionException, LinkedBlockingQueue}
import java.util.concurrent.{RejectedExecutionException, TimeUnit}
import java.util.concurrent.locks.ReentrantLock
import scala.util.control.NonFatal
import io.undertow.websockets.core.{
  AbstractReceiveListener,
  BufferedBinaryMessage,
  BufferedTextMessage,
  CloseMessage,
  StreamSourceFrameChannel,
  WebSocketCallback,
  WebSocketChannel,
  WebSockets
}
import org.xnio.IoUtils
import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.WebSocketClosedException

/** Makes Undertow's callback-based WebSocket blocking.
  *
  * The IO thread puts received messages in a queue, and stops reading while it is full, so a slow handler slows the
  * client down. Sending starts the write and waits for its callback. Undertow's own blocking methods would pin virtual
  * threads to their carriers on JDK 21.
  */
private[undertow] final class UndertowWebSocket(channel: WebSocketChannel, settings: WebSocketSettings)
    extends WebSocket {
  import UndertowWebSocket.*

  private val inbox = LinkedBlockingQueue[WebSocketMessage | Ended.type]()
  // Guards pausing and resuming reads together with the inbox size.
  private val flow = ReentrantLock()
  private var paused = false

  // One message is sent at a time.
  private val sending = ReentrantLock()
  @volatile private var inFlight: CompletableFuture[Unit] = null

  /** This side closed or aborted. */
  @volatile private var closed = false

  /** The connection or the closing handshake is over. */
  private val ended = CountDownLatch(1)
  private val served = CountDownLatch(1)

  // Used by the receiving thread.
  private var endReceived = false
  private var pingSentNanos = 0L
  private var pingUnanswered = false
  @volatile private var lastReceivedNanos = System.nanoTime()

  override def receive(): Option[WebSocketMessage] = {
    var result: Option[WebSocketMessage] = None
    while result.isEmpty && !endReceived && !closed do
      nextItem() match {
        case null =>
          if quietNanos < settings.pingInterval.toNanos then () // a Pong arrived meanwhile
          else if pingUnanswered then abort()
          else {
            pingSentNanos = System.nanoTime()
            pingUnanswered = true
            WebSockets.sendPing(java.nio.ByteBuffer.allocate(0), channel, null)
          }
        case Ended                     => endReceived = true
        case message: WebSocketMessage => result = Some(message)
      }
    result
  }

  /** Since the last frame from the client, or since our unanswered ping. */
  private def quietNanos: Long = {
    if pingUnanswered && lastReceivedNanos - pingSentNanos > 0 then pingUnanswered = false
    System.nanoTime() - (if pingUnanswered then pingSentNanos else lastReceivedNanos)
  }

  /** The next message, or null when the client has been quiet for the ping interval. */
  private def nextItem(): WebSocketMessage | Ended.type | Null = {
    val interval = settings.pingInterval.toNanos
    val item = if interval == 0 then inbox.take() else inbox.poll(interval - quietNanos, TimeUnit.NANOSECONDS)
    withFlow {
      if paused && inbox.size <= ResumeAt then {
        paused = false
        channel.resumeReceives()
      }
    }
    item
  }

  override def send(text: String): Unit = sendMessage(WebSockets.sendText(text, channel, _))

  override def send(bytes: Array[Byte]): Unit =
    sendMessage(WebSockets.sendBinary(java.nio.ByteBuffer.wrap(bytes), channel, _))

  private def sendMessage(start: WebSocketCallback[Void] => Unit): Unit = withSending {
    if closed then throw WebSocketClosedException()
    awaitSent(start)
  }

  override def close(code: Int, reason: String): Unit = {
    require(isSendable(code), s"Invalid close code $code")
    require(reason.getBytes(UTF_8).length <= 123, "The close reason exceeds 123 bytes")
    withSending {
      if !closed then {
        closed = true
        try awaitSent(WebSockets.sendClose(CloseMessage(code, reason), channel, _))
        // The client left or closed first.
        catch { case _: WebSocketClosedException => () }
      }
    }
  }

  override def abort(): Unit = {
    closed = true
    // On the IO thread, so that it neither waits for a write nor races with a read.
    try channel.getIoThread.execute(() => IoUtils.safeClose(channel))
    catch { case _: RejectedExecutionException => IoUtils.safeClose(channel) }
    end()
  }

  private def awaitSent(start: WebSocketCallback[Void] => Unit): Unit = {
    val sent = CompletableFuture[Unit]()
    inFlight = sent
    // `end` fails the message in flight, and may have missed this one.
    if ended.getCount == 0 then sent.completeExceptionally(IOException("The connection is closed"))
    else
      start(new WebSocketCallback[Void] {
        override def complete(channel: WebSocketChannel, context: Void): Unit = sent.complete(())
        override def onError(channel: WebSocketChannel, context: Void, error: Throwable): Unit =
          sent.completeExceptionally(error)
      })
    try sent.get()
    catch {
      case e: ExecutionException =>
        throw WebSocketClosedException(e.getCause match {
          case cause: Exception => cause
          case _                => e
        })
    }
  }

  /** Receiving ends after the messages that have arrived, and a blocked send fails. */
  private def end(): Unit = {
    ended.countDown()
    inbox.put(Ended)
    val sent = inFlight
    if sent != null then sent.completeExceptionally(IOException("The connection is closed"))
  }

  // Lifetime

  /** Starts receiving and runs `handle` on a new virtual thread. */
  private[undertow] def start(handle: WebSocket => Unit, onFinished: () => Unit): Unit = {
    channel.getReceiveSetter.set(listener)
    channel.addCloseTask(_ => end())
    Thread.ofVirtual().name("sharaf-websocket").start { () =>
      try serve(handle)
      finally {
        served.countDown()
        onFinished()
      }
    }
    channel.resumeReceives()
  }

  private def serve(handle: WebSocket => Unit): Unit =
    try {
      handle(this)
      close()
    } catch {
      // The client left while the handler was sending: a normal end, not a failure.
      case _: WebSocketClosedException => ()
      case NonFatal(error) =>
        scribe.error("WebSocket handler failed", error)
        close(CloseMessage.UNEXPECTED_ERROR, "")
    } finally {
      // Messages are discarded now, until the client confirms the close.
      closed = true
      withFlow {
        inbox.clear()
        paused = false
        channel.resumeReceives()
      }
      if !ended.await(CloseTimeoutSeconds, TimeUnit.SECONDS) then abort()
    }

  /** Says goodbye because the server is stopping. Does not wait. */
  private[undertow] def goAway(): Unit = {
    closed = true
    WebSockets.sendClose(
      CloseMessage(CloseMessage.GOING_AWAY, ""),
      channel,
      new WebSocketCallback[Void] {
        override def complete(channel: WebSocketChannel, context: Void): Unit = end()
        override def onError(channel: WebSocketChannel, context: Void, error: Throwable): Unit = end()
      }
    )
  }

  private[undertow] def awaitServed(nanos: Long): Unit = served.await(nanos, TimeUnit.NANOSECONDS)

  // Called on the IO thread.
  private val listener = new AbstractReceiveListener {
    private var confirmingClose = false

    override def getMaxTextBufferSize: Long = settings.maxMessageBytes
    override def getMaxBinaryBufferSize: Long = settings.maxMessageBytes

    override def onFullTextMessage(channel: WebSocketChannel, message: BufferedTextMessage): Unit =
      enqueue(WebSocketMessage.Text(message.getData))

    override def onFullBinaryMessage(channel: WebSocketChannel, message: BufferedBinaryMessage): Unit = {
      val data = message.getData
      try {
        val buffer = WebSockets.mergeBuffers(data.getResource*)
        val bytes = new Array[Byte](buffer.remaining)
        buffer.get(bytes)
        enqueue(WebSocketMessage.Binary(bytes))
      } finally data.free()
    }

    override def onPong(channel: WebSocketChannel, frame: StreamSourceFrameChannel): Unit = {
      lastReceivedNanos = System.nanoTime()
      super.onPong(channel, frame)
    }

    override def onPing(channel: WebSocketChannel, frame: StreamSourceFrameChannel): Unit = {
      lastReceivedNanos = System.nanoTime()
      super.onPing(channel, frame)
    }

    override def onFullCloseMessage(channel: WebSocketChannel, message: BufferedBinaryMessage): Unit = {
      confirmingClose = true
      try super.onFullCloseMessage(channel, message)
      finally end()
    }

    // Also called without a close message, when the client has gone.
    override def onCloseMessage(message: CloseMessage, channel: WebSocketChannel): Unit =
      if !confirmingClose then end()

    override def onError(channel: WebSocketChannel, error: Throwable): Unit = {
      super.onError(channel, error)
      end()
    }

    private def enqueue(message: WebSocketMessage): Unit = {
      lastReceivedNanos = System.nanoTime()
      withFlow {
        if !closed then {
          inbox.put(message)
          if !paused && inbox.size >= PauseAt then {
            paused = true
            channel.suspendReceives()
          }
        }
      }
    }
  }

  private inline def withFlow[T](inline body: T): T = {
    flow.lock()
    try body
    finally flow.unlock()
  }

  private inline def withSending[T](inline body: T): T = {
    sending.lock()
    try body
    finally sending.unlock()
  }
}

private[undertow] object UndertowWebSocket {
  private object Ended

  private val PauseAt = 16
  private val ResumeAt = 4
  private val CloseTimeoutSeconds = 5L

  /** Codes that may appear in a close frame; 1004 to 1006 and 1015 are reserved. */
  private def isSendable(code: Int): Boolean =
    (code >= 1000 && code <= 1003) || (code >= 1007 && code <= 1014) || (code >= 3000 && code <= 4999)
}
