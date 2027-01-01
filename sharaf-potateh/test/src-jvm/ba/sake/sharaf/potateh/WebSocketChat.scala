package ba.sake.sharaf.potateh

import java.util.concurrent.{ArrayBlockingQueue, ConcurrentHashMap}
import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.WebSocketClosedException

/** Playground: run it and open http://localhost:8181 in two tabs. */
object WebSocketChat {

  /** Each client has a queue and a thread that sends from it, so that a slow client cannot block the others. */
  private val clients = ConcurrentHashMap[WebSocket, ArrayBlockingQueue[String]]()

  // A client that is 100 messages behind is dropped.
  private def broadcast(text: String): Unit =
    clients.forEach((ws, queue) => if !queue.offer(text) then ws.abort())

  private val routes = Routes {
    case GET -> Path() => Response.withBody(page)
    case GET -> Path("chat", name) =>
      Response.webSocket { ws =>
        val queue = ArrayBlockingQueue[String](100)
        val sender = Thread.ofVirtual().start { () =>
          try while true do ws.send(queue.take())
          catch { case _: (InterruptedException | WebSocketClosedException) => () }
        }
        clients.put(ws, queue)
        try {
          broadcast(s"$name joined")
          ws.foreach {
            case WebSocketMessage.Text(text) => broadcast(s"$name: $text")
            case WebSocketMessage.Binary(_)  => ()
          }
        } finally {
          clients.remove(ws)
          sender.interrupt()
          broadcast(s"$name left")
        }
      }
  }

  def main(args: Array[String]): Unit = {
    PotatehSharafServer(routes, "localhost", 8181).start()
    println("Chat at http://localhost:8181")
  }

  private def page = html"""
    <!DOCTYPE html>
    <html>
    <body>
      <h1>Sharaf chat</h1>
      <form id="form"><input id="text" autofocus autocomplete="off"><button>Send</button></form>
      <ul id="messages"></ul>
      <script>
        const name = "user" + Math.floor(Math.random() * 1000);
        const ws = new WebSocket("ws://" + location.host + "/chat/" + name);
        ws.onmessage = (event) => {
          const item = document.createElement("li");
          item.textContent = event.data;
          document.getElementById("messages").append(item);
        };
        document.getElementById("form").onsubmit = (event) => {
          event.preventDefault();
          const input = document.getElementById("text");
          ws.send(input.value);
          input.value = "";
        };
      </script>
    </body>
    </html>
  """
}
