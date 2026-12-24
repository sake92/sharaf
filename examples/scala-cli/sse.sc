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
