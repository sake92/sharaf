---
layout: tutorial.html
title: WebSockets
description: Sharaf WebSockets
---

# {{ page.title }}

With a WebSocket the browser and the server send messages to each other over one connection: chat, collaborative
editing, games. When only the server sends, [server-sent events](/tutorials/sse.html) are simpler.

WebSockets work on Potateh, on the JVM and Scala Native, and on Undertow.

```scala
case GET -> Path("echo", name) =>
  Response.webSocket { ws =>
    ws.send(s"Hello $name")
    ws.foreach {
      case WebSocketMessage.Text(text)    => ws.send(s"echo: $text")
      case WebSocketMessage.Binary(bytes) => ws.send(bytes)
    }
  }
```

In the browser:

```js
const ws = new WebSocket("ws://localhost:8181/echo/Ana");
ws.onmessage = (event) => console.log(event.data);
ws.onopen = () => ws.send("hi");
```

## How does it work?

The code is blocking. `ws.receive()` waits for the next message and returns `None` once the WebSocket is closed, and
`ws.foreach` repeats that until then. When the function returns, the WebSocket closes. When it throws, the browser gets
the close code 1011.

Receive only on the thread that runs the function. Any thread can call `send`, `close` and `abort`. Sending to a closed
WebSocket throws a `WebSocketClosedException`.

The function runs after the response is sent, so the session, flash messages and request ID are not available in it.
Read them before:

```scala
case GET -> Path("chat") =>
  val user = Session.current.get[String]("user")
  Response.webSocket { ws => ws.send(s"Hello $user") }
```

On Undertow each function runs on its own virtual thread. On Potateh a WebSocket keeps its thread and its place in
`maxConnections`. For many of them raise that limit, and use virtual threads on the JVM with `ServerConfig.withExecutor`.

## Who can connect?

Any website can open a WebSocket to your server, and the browser sends your user's cookies with it. Sharaf therefore
rejects browsers from other origins with a `403`. Allow more origins, or change other limits, with settings:

```scala
val settings = WebSocketSettings.default
  .withAllowedOrigins(Set("https://app.example.com"))
  .withMaxMessageBytes(64 * 1024)

Response.webSocket(settings) { ws => ... }
```

The origin is compared with the `Host` header. If a reverse proxy changes that header, list your public origin too.

## How to send a message to all browsers?

`send` waits for a browser that reads slowly. Give each one a queue and a thread that sends from it, so that it cannot
hold up the others. `abort` drops a browser that is too far behind; `close` would wait for the blocked `send`.

```scala
import java.util.concurrent.{ArrayBlockingQueue, ConcurrentHashMap}

val clients = ConcurrentHashMap[WebSocket, ArrayBlockingQueue[String]]()

def broadcast(text: String): Unit =
  clients.forEach((ws, queue) => if !queue.offer(text) then ws.abort())

val routes = Routes:
  case GET -> Path("chat", name) =>
    Response.webSocket { ws =>
      val queue = ArrayBlockingQueue[String](100)
      val sender = Thread.ofVirtual().start { () =>
        try while true do ws.send(queue.take())
        catch { case _: (InterruptedException | WebSocketClosedException) => () }
      }
      clients.put(ws, queue)
      try
        ws.foreach {
          case WebSocketMessage.Text(text) => broadcast(s"$name: $text")
          case WebSocketMessage.Binary(_)  => ()
        }
      finally
        clients.remove(ws)
        sender.interrupt()
    }
```

`WebSocketClosedException` is in `ba.sake.sharaf.exceptions`. As with server-sent events, this works for one instance
of your application.
