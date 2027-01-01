---
layout: tutorial.html
title: Server Sent Events
description: Sharaf Server Sent Events
---

# {{ page.title }}

With Server-Sent Events (SSE) the server pushes messages to the browser over one long HTTP response: notifications,
progress, live numbers. The browser side is built in, as `EventSource`.

Use Potateh or Undertow for this: the http4s and snunit adapters send a response only when it is complete, so events
would not arrive one by one.

Let's make a page that receives 5 events, one per second. This example requires JDK 21 or newer for virtual threads.
Create a file `sse.sc` and paste this code into it:

<!-- example:start examples/scala-cli/sse.sc -->
```scala
//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0

import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.potateh.PotatehSharafServer

val routes = Routes:
  case GET -> Path() =>
    Response.withBody(IndexView)

  case GET -> Path("sse-events") =>
    @volatile var connected = true
    val sender = SseSender()
      .onComplete(() => println("All events sent"))
      .onError { e =>
        connected = false
        println(s"Browser disconnected: ${e.getMessage}")
      }
    Thread.ofVirtual().start { () =>
      var i = 1
      while connected && i <= 5 do
        sender.send(ServerSentEvent.Message(data = s"event $i"))
        Thread.sleep(1_000)
        i += 1
      sender.send(ServerSentEvent.Done())
    }
    Response.withBody(sender)

PotatehSharafServer(routes, host = "localhost", port = 8181).start()

println("Server started at http://localhost:8181")

def IndexView =
  html"""
    <!DOCTYPE html>
    <html>
    <body>
      <h1>Hello Sharaf SSE!</h1>
      <ul id="events"></ul>
      <script>
        const source = new EventSource("/sse-events");
        source.onmessage = (event) => {
          const item = document.createElement("li");
          item.textContent = event.data;
          document.getElementById("events").append(item);
        };
        source.addEventListener("stop", () => source.close());
      </script>
    </body>
    </html>
  """
```
<!-- example:end -->

and run it like this:
```sh
scala sse.sc
```

Go to [http://localhost:8181](http://localhost:8181) to see how it works.

## How does it work?

The route returns an `SseSender` right away, and the response stays open. Events are sent from another thread, with
`sender.send(...)`:

| Event | What it does |
| --- | --- |
| `ServerSentEvent.Message(data)` | Sends data to the browser. It can also have an `id`, an `event` name and a `retry` time in milliseconds |
| `ServerSentEvent.Done()` | Sends an event named `stop` and ends the response |
| `ServerSentEvent.Comment(text)` | Is ignored by the browser |

When a response ends, the browser connects again and everything starts over. That is why the page closes the
`EventSource` when it gets the `stop` event.

## What if the browser disconnects?

`send` only puts the event in a queue, so it does not fail when the browser is gone. `onError` tells you that. Use it to
stop the thread that sends events, or it keeps running and filling the queue.

`onComplete` is called after `Done` is sent. For each response only one of the two is called, so release resources in
both.

A closed connection is noticed only when something is written to it, so Sharaf sends a comment as a ping every second.
Change that with `withPingInterval`:

```scala
import scala.concurrent.duration.*

SseSender().withPingInterval(15.seconds)
```

`onComplete`, `onError` and `withPingInterval` return a new `SseSender`, so pass the last one to `Response.withBody`.

## How to send an event to all browsers?

Keep the senders of the connected browsers, and remove each one when it disconnects:

```scala
import java.util.concurrent.ConcurrentHashMap

val senders = ConcurrentHashMap.newKeySet[SseSender]()

def broadcast(text: String): Unit =
  senders.forEach(_.send(ServerSentEvent.Message(data = text)))

val routes = Routes:
  case GET -> Path("notifications") =>
    val sender = SseSender()
    senders.add(sender)
    Response.withBody(sender.onError(_ => senders.remove(sender)))
```

This works for one instance of your application. With more of them, each instance knows only its own browsers, so share
the events through something like Redis or PostgreSQL `LISTEN/NOTIFY`.

## How to use it with htmx?

The [htmx SSE extension](https://four.htmx.org/extensions/hx-sse/) puts HTML from events into the page, without JavaScript of
your own. Send HTML as the data: `ServerSentEvent.Message(data = html"<div>event ${i}</div>".toString)`. Connect an element with
`hx-sse:connect="/sse-events"`, and add `hx-sse:close="stop"` so that `ServerSentEvent.Done()` closes the connection;
without it, htmx reconnects. Messages with an `event` name are not put into the page, htmx triggers a DOM event with
that name instead. See the
[htmx example]({{site.data.project.gh.sourcesUrl}}/examples/htmx/htmx_sse.sc).
