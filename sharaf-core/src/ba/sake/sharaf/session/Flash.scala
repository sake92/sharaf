package ba.sake.sharaf.session

/** Messages for the next request, e.g. "Customer created" after a POST that redirects (Post/Redirect/Get).
  *
  * A message set during one request can be read during the whole next request, any number of times, and is gone
  * after it. Flash is stored in the session, so it needs [[ba.sake.sharaf.SharafHandler.sessions]].
  *
  * {{{
  * case POST -> Path("customers") =>
  *   customers.create(data)
  *   Flash.set("success", "Customer created")
  *   Response.redirect("/customers")
  *
  * case GET -> Path("customers") =>
  *   Response.withBody(CustomersPage(Flash.get("success")))
  * }}}
  */
object Flash {

  /** Session key of the messages set during this request, shown in the next one. */
  private[sharaf] val NextKey = "sharaf.flash"

  /** Session key of the messages set during the previous request; removed before the session is saved. */
  private[sharaf] val CurrentKey = "sharaf.flash.current"

  /** Sets a message for the next request, replacing an earlier one with the same key. */
  def set(key: String, message: String): Unit = {
    val session = Session.current
    val next = session.getOpt[Map[String, String]](NextKey).getOrElse(Map.empty)
    session.set(NextKey, next.updated(key, message))
  }

  /** The message the previous request set under this key. */
  def get(key: String): Option[String] =
    all.get(key)

  /** All messages the previous request set. */
  def all: Map[String, String] =
    Session.current.getOpt[Map[String, String]](CurrentKey).getOrElse(Map.empty)

  /** Makes the messages from the previous request current. Called when a request starts. */
  private[sharaf] def startRequest(session: Session): Unit =
    if session.keys.contains(NextKey) then {
      session.getOpt[Map[String, String]](NextKey).foreach(session.set(CurrentKey, _))
      session.remove(NextKey)
    }

  /** Drops the messages of this request, so only those set for the next request are saved. */
  private[sharaf] def endRequest(session: Session): Unit =
    if session.keys.contains(CurrentKey) then session.remove(CurrentKey)
}
