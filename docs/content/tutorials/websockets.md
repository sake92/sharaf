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

Let's make a chatroom. This example requires JDK 21 or newer for virtual threads, and a snapshot version of Sharaf. Create
a file `websocket_chat.sc` and paste this code into it:

<!-- example:start examples/scala-cli/websocket_chat.sc -->
```scala
//> using scala 3.9.0
//> using repository https://central.sonatype.com/repository/maven-snapshots/
//> using dep ba.sake::sharaf-potateh:0.26.1-SNAPSHOT

import java.util.concurrent.ArrayBlockingQueue
import scala.collection.mutable
import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.WebSocketClosedException
import ba.sake.sharaf.potateh.PotatehSharafServer
import ba.sake.tupson.{JsonRW, toJson}

// What browsers receive: a new line in the chat, when it happened (epoch millis), and who is in the room now
case class ChatEvent(time: Long, text: String, people: Seq[String]) derives JsonRW

// The outbox holds messages waiting to be sent to this person
class Person(val name: String, val outbox: ArrayBlockingQueue[String])

// One lock for everything, so that all browsers see the same order of events
object Room:
  private val people = mutable.LinkedHashMap[WebSocket, Person]()

  def join(ws: WebSocket, person: Person): Unit = synchronized {
    people.put(ws, person)
    broadcast(s"${person.name} joined")
  }

  def leave(ws: WebSocket): Unit = synchronized {
    people.remove(ws).foreach(person => broadcast(s"${person.name} left"))
  }

  // Drops anyone who is 100 messages behind, so a slow connection cannot hold up the others
  def broadcast(text: String): Unit = synchronized {
    val event = ChatEvent(System.currentTimeMillis(), text, people.values.map(_.name).toSeq).toJson()
    people.foreach((ws, person) => if !person.outbox.offer(event) then ws.abort())
  }

val routes = Routes:
  case GET -> Path() =>
    Response.withBody(ChatView)

  case GET -> Path("chat", name) =>
    Response.webSocket { ws =>
      val person = Person(name, ArrayBlockingQueue[String](100))
      val sender = Thread.ofVirtual().start { () =>
        try while true do ws.send(person.outbox.take())
        catch case _: (InterruptedException | WebSocketClosedException) => ()
      }
      try
        Room.join(ws, person)
        ws.foreach {
          case WebSocketMessage.Text(text) => Room.broadcast(s"$name: $text")
          case WebSocketMessage.Binary(_)  => ()
        }
      finally
        Room.leave(ws)
        sender.interrupt()
    }

PotatehSharafServer(routes, host = "localhost", port = 8181).start()

println("Server started at http://localhost:8181")

def ChatView =
  html"""
    <!DOCTYPE html>
    <html>
    <body>
      <h1>Sharaf chatroom</h1>
      <form id="join">
        <fieldset>
          <legend>1. Join</legend>
          <input name="name" placeholder="Your name" required autofocus>
          <button>Join</button>
        </fieldset>
      </form>
      <form id="send">
        <fieldset disabled>
          <legend>2. Chat</legend>
          <input name="text" placeholder="Message" required autocomplete="off">
          <button>Send</button>
        </fieldset>
      </form>
      <p>In the room: <b id="people">join to see</b></p>
      <ul id="messages"></ul>
      <script>
        const join = document.getElementById("join");
        const send = document.getElementById("send");
        const people = document.getElementById("people");
        const setJoined = (joined) => {
          join.querySelector("fieldset").disabled = joined;
          send.querySelector("fieldset").disabled = !joined;
        };
        const show = (time, text) => {
          const item = document.createElement("li");
          // en-GB is hh:mm:ss, in the time zone of the browser
          item.textContent = new Date(time).toLocaleTimeString("en-GB") + " " + text;
          document.getElementById("messages").prepend(item);
        };
        join.onsubmit = (event) => {
          event.preventDefault();
          const name = encodeURIComponent(join.elements.name.value);
          const ws = new WebSocket("ws://" + location.host + "/chat/" + name);
          ws.onopen = () => {
            setJoined(true);
            send.elements.text.focus();
          };
          ws.onmessage = (event) => {
            const chatEvent = JSON.parse(event.data);
            show(chatEvent.time, chatEvent.text);
            people.textContent = chatEvent.people.join(", ");
          };
          ws.onclose = () => {
            setJoined(false);
            show(Date.now(), "Disconnected");
            people.textContent = "join to see";
          };
          send.onsubmit = (event) => {
            event.preventDefault();
            ws.send(send.elements.text.value);
            send.reset();
          };
          // otherwise the browser can keep the connection open for its back button
          window.onpagehide = () => ws.close();
        };
      </script>
    </body>
    </html>
  """
```
<!-- example:end -->

and run it like this:
```sh
scala websocket_chat.sc
```

Go to [http://localhost:8181](http://localhost:8181) in two browser tabs and join with different names.

`send` waits for a browser that reads slowly. That is why each person has an outbox, and a thread that sends from it:
`broadcast` only puts the message in every outbox, so nobody holds up the others. `abort` drops a browser that is too far
behind; `close` would wait for the blocked `send`.

As with server-sent events, this works for one instance of your application.
