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
