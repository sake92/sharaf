package ba.sake.sharaf.undertow

import java.net.Socket
import java.nio.charset.StandardCharsets.ISO_8859_1
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.{CountDownLatch, TimeUnit}
import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.WebSocketClosedException

class WebSocketLifecycleTest extends munit.FunSuite {

  test("stopping the server says goodbye with 1001 and lets the handler finish") {
    val finished = CountDownLatch(1)
    val routes = Routes { case GET -> Path("ws") =>
      Response.webSocket { ws =>
        ws.send("ready")
        ws.foreach(_ => ())
        finished.countDown()
      }
    }
    val server = UndertowSharafServer(routes)
    server.start()
    val socket = Socket("127.0.0.1", server.port)
    try {
      handshake(socket)
      val in = socket.getInputStream
      assertEquals(in.readNBytes(7).drop(2).toSeq, "ready".getBytes(ISO_8859_1).toSeq)
      server.stop()
      assertEquals(finished.getCount, 0L)
      assertEquals(in.readNBytes(4).map(_ & 0xff).toSeq, Seq(0x88, 2, 1001 >> 8, 1001 & 0xff))
    } finally {
      socket.close()
      server.stop()
    }
  }

  test("abort does not wait for a TLS write that is stuck on a client that does not read") {
    val aborted = CountDownLatch(1)
    val sendFailed = CountDownLatch(1)
    val routes = Routes { case GET -> Path("ws") =>
      Response.webSocket { ws =>
        val sent = AtomicInteger()
        val watcher = Thread { () =>
          var previous = -1
          while sent.get() != previous do {
            previous = sent.get()
            Thread.sleep(300)
          }
          ws.abort()
          aborted.countDown()
        }
        watcher.start()
        try
          while true do {
            ws.send(new Array[Byte](100_000))
            sent.incrementAndGet()
          }
        catch { case _: WebSocketClosedException => sendFailed.countDown() }
      }
    }
    val tls = TlsTestSupport.config()
    val server = UndertowSharafServer(routes, tls = Some(tls))
    server.start()
    try {
      val socket = tls.context.getSocketFactory.createSocket("127.0.0.1", server.port)
      try {
        handshake(socket)
        assert(aborted.await(5, TimeUnit.SECONDS), "abort is blocked")
        assert(sendFailed.await(5, TimeUnit.SECONDS), "send is blocked")
      } finally socket.close()
    } finally server.stop()
  }

  private def handshake(socket: Socket): Unit = {
    socket.setSoTimeout(5_000)
    val request = "GET /ws HTTP/1.1\r\nHost: localhost\r\nConnection: Upgrade\r\nUpgrade: websocket\r\n" +
      "Sec-WebSocket-Version: 13\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\r\n"
    socket.getOutputStream.write(request.getBytes(ISO_8859_1))
    val head = StringBuilder()
    while !head.endsWith("\r\n\r\n") do head.append(socket.getInputStream.read().toChar)
    assert(head.startsWith("HTTP/1.1 101"), head.toString)
  }
}
