package ba.sake.sharaf.handlers

import java.io.{ByteArrayOutputStream, DataInputStream}
import java.net.{Socket, URI}
import java.nio.charset.StandardCharsets.{ISO_8859_1, UTF_8}
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.{CountDownLatch, TimeUnit}
import scala.concurrent.duration.*
import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.WebSocketClosedException

// A raw client, because there is no WebSocket client that runs on both the JVM and Scala Native.
abstract class AbstractWebSocketTest extends munit.FunSuite with ServerFixture {

  private val closedOnSend = CountDownLatch(1)
  private val stuckSendAborted = CountDownLatch(1)
  private val silentDropped = CountDownLatch(1)
  private val clientLeft = CountDownLatch(1)

  private val routes = Routes {
    case GET -> Path("echo", name) =>
      Response
        .webSocket { ws =>
          ws.send(s"Hello $name")
          ws.foreach {
            case WebSocketMessage.Text(text)    => ws.send(s"echo: $text")
            case WebSocketMessage.Binary(bytes) => ws.send(bytes.reverse)
          }
        }
        .settingCookie(Cookie("visited", "yes"))
    case GET -> Path("push") =>
      Response.webSocket { ws =>
        val pusher = Thread(() => (1 to 3).foreach(i => ws.send(s"push $i")))
        pusher.start()
        pusher.join()
      }
    case GET -> Path("fails") =>
      Response.webSocket(_ => throw RuntimeException("expected by the test"))
    case GET -> Path("send-after-close") =>
      Response.webSocket { ws =>
        ws.close()
        try ws.send("too late")
        catch { case _: WebSocketClosedException => closedOnSend.countDown() }
      }
    case GET -> Path("abort") =>
      Response.webSocket { ws =>
        val sent = AtomicInteger()
        val watcher = Thread { () =>
          var previous = -1
          while sent.get() != previous do {
            previous = sent.get()
            Thread.sleep(300)
          }
          ws.abort()
        }
        watcher.start()
        try
          while true do {
            ws.send(new Array[Byte](100_000))
            sent.incrementAndGet()
          }
        catch { case _: WebSocketClosedException => if ws.receive().isEmpty then stuckSendAborted.countDown() }
      }
    case GET -> Path("slow") =>
      Response.webSocket { ws =>
        Thread.sleep(300)
        ws.foreach {
          case WebSocketMessage.Text(text) => ws.send(text)
          case WebSocketMessage.Binary(_)  => ()
        }
      }
    case GET -> Path("senders") =>
      Response.webSocket { ws =>
        val senders = (0 until 4).map(id => Thread(() => (0 until 200).foreach(i => ws.send(s"$id:$i"))))
        senders.foreach(_.start())
        senders.foreach(_.join())
      }
    case GET -> Path("pinged") =>
      Response.webSocket(WebSocketSettings.default.withPingInterval(300.millis)) { ws =>
        ws.foreach(_ => ())
        silentDropped.countDown()
      }
    case GET -> Path("left") =>
      Response.webSocket { ws =>
        ws.send("ready")
        ws.foreach(_ => ())
        clientLeft.countDown()
      }
    case GET -> Path("small") =>
      Response.webSocket(WebSocketSettings.default.withMaxMessageBytes(5))(_.foreach(_ => ()))
    case GET -> Path("partner") =>
      val settings = WebSocketSettings.default.withAllowedOrigins(Set("https://partner.example"))
      Response.webSocket(settings)(_.send("welcome"))
  }

  test("receives and sends text and binary messages until the client closes") {
    connect("/echo/Ana") { client =>
      assertEquals(client.status, 101)
      assert(client.head.contains("Set-Cookie: visited=yes"), client.head)
      assertEquals(client.readText(), "Hello Ana")
      client.write(0x1, "čao".getBytes(UTF_8))
      assertEquals(client.readText(), "echo: čao")
      client.write(0x2, Array[Byte](1, 2, 3))
      assertEquals(client.read().payload.toSeq, Seq[Byte](3, 2, 1))
      client.write(0x8, Array[Byte](0x03, 0xe8.toByte))
      assertEquals(client.readCloseCode(), 1000)
    }
  }

  test("another thread can send, and returning closes with 1000") {
    connect("/push") { client =>
      assertEquals(Seq.fill(3)(client.readText()), Seq("push 1", "push 2", "push 3"))
      assertEquals(client.readCloseCode(), 1000)
    }
  }

  test("a failed handler closes with 1011") {
    connect("/fails")(client => assertEquals(client.readCloseCode(), 1011))
  }

  test("a message over the limit closes with 1009") {
    connect("/small") { client =>
      client.write(0x1, "123456".getBytes(UTF_8))
      assertEquals(client.readCloseCode(), 1009)
    }
  }

  test("sending after close throws Sharaf's exception") {
    connect("/send-after-close") { client =>
      assertEquals(client.readCloseCode(), 1000)
      assert(closedOnSend.await(5, TimeUnit.SECONDS))
    }
  }

  test("abort frees a send that is stuck on a client that does not read") {
    connect("/abort")(_ => assert(stuckSendAborted.await(10, TimeUnit.SECONDS)))
  }

  test("keeps the order of many messages that arrive faster than they are handled") {
    connect("/slow") { client =>
      val texts = (1 to 500).map(i => s"message $i")
      texts.foreach(text => client.write(0x1, text.getBytes(UTF_8)))
      assertEquals(texts.map(_ => client.readText()), texts)
    }
  }

  test("several threads can send") {
    connect("/senders") { client =>
      val received = Seq.fill(800)(client.readText().split(':').map(_.toInt))
      val perSender = received.groupMap(_(0))(_(1))
      assertEquals(perSender, (0 until 4).map(id => id -> (0 until 200)).toMap[Int, Seq[Int]])
      assertEquals(client.readCloseCode(), 1000)
    }
  }

  test("a silent client is pinged, and dropped when it does not answer") {
    connect("/pinged") { client =>
      (1 to 2).foreach { _ =>
        val ping = client.read()
        assertEquals(ping.opcode, 0x9)
        client.write(0xa, ping.payload)
      }
      assertEquals(client.read().opcode, 0x9)
      assert(silentDropped.await(5, TimeUnit.SECONDS))
    }
  }

  test("receiving ends when the client disappears") {
    connect("/left")(client => assertEquals(client.readText(), "ready"))
    assert(clientLeft.await(5, TimeUnit.SECONDS))
  }

  test("only the server's own and allowed origins can connect") {
    connect("/push", origin = host => Some(s"http://$host"))(client => assertEquals(client.status, 101))
    connect("/push", origin = host => Some(s"https://$host"))(client => assertEquals(client.status, 101))
    connect("/push", origin = _ => Some("https://evil.example"))(client => assertEquals(client.status, 403))
    connect("/push", origin = _ => Some("null"))(client => assertEquals(client.status, 403))
    connect("/partner", origin = _ => Some("https://partner.example"))(client => assertEquals(client.status, 101))
  }

  test("an ordinary GET is told to upgrade") {
    connect("/push", handshake = false)(client => assertEquals(client.status, 426))
  }

  test("compression leaves WebSockets alone") {
    val handler = SharafHandler.exceptions(SharafHandler.gzip(SharafHandler.routes(routes)))
    withHandler(handler, BodyLimits.default) { url =>
      withClient(url, "/echo/Ana", _ => None, handshake = true)(c => assertEquals(c.readText(), "Hello Ana"))
    }
  }

  private def connect(path: String, origin: String => Option[String] = _ => None, handshake: Boolean = true)(
      check: Client => Unit
  ): Unit = withDefaultRoutes(routes)(url => withClient(url, path, origin, handshake)(check))

  private def withClient(url: String, path: String, origin: String => Option[String], handshake: Boolean)(
      check: Client => Unit
  ): Unit = {
    val uri = URI.create(url)
    val socket = Socket(uri.getHost, uri.getPort)
    socket.setSoTimeout(10_000)
    try check(Client(socket, path, origin(s"${uri.getHost}:${uri.getPort}"), handshake))
    finally socket.close()
  }

  private class Client(socket: Socket, path: String, origin: Option[String], handshake: Boolean) {
    private val in = DataInputStream(socket.getInputStream)

    val head: String = {
      val upgrade =
        if handshake then
          Seq(
            "Connection: Upgrade",
            "Upgrade: websocket",
            "Sec-WebSocket-Version: 13",
            "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==",
            "Accept-Encoding: gzip"
          )
        else Seq.empty
      val lines = Seq(s"GET $path HTTP/1.1", s"Host: ${socket.getInetAddress.getHostAddress}:${socket.getPort}")
        .appendedAll(upgrade)
        .appendedAll(origin.map(o => s"Origin: $o"))
      socket.getOutputStream.write(lines.mkString("", "\r\n", "\r\n\r\n").getBytes(ISO_8859_1))
      val bytes = ByteArrayOutputStream()
      while !bytes.toString("ISO-8859-1").endsWith("\r\n\r\n") do bytes.write(in.readUnsignedByte())
      bytes.toString("ISO-8859-1")
    }

    def status: Int = head.split(' ')(1).toInt

    /** Writes one short frame with an all-zero mask, which leaves the payload as it is. */
    def write(opcode: Int, payload: Array[Byte]): Unit = {
      val frame = Array[Byte]((0x80 | opcode).toByte, (0x80 | payload.length).toByte, 0, 0, 0, 0)
      socket.getOutputStream.write(frame.appendedAll(payload))
    }

    def read(): (opcode: Int, payload: Array[Byte]) = {
      val opcode = in.readUnsignedByte() & 0x0f
      val payload = new Array[Byte](in.readUnsignedByte())
      in.readFully(payload)
      (opcode = opcode, payload = payload)
    }

    def readText(): String = {
      val frame = read()
      assertEquals(frame.opcode, 0x1)
      String(frame.payload, UTF_8)
    }

    def readCloseCode(): Int = {
      val frame = read()
      assertEquals(frame.opcode, 0x8)
      (frame.payload(0) & 0xff) << 8 | (frame.payload(1) & 0xff)
    }
  }
}
