package ba.sake.sharaf.session

/** One-time messages, e.g. "Customer created" after a POST that redirects (Post/Redirect/Get).
  *
  * A message stays in the session until a request reads it. That request can read it any number of times, and the
  * message is deleted when it ends. Requests that do not read flash leave it alone, so an htmx poll or an asset request
  * between the POST and the redirected page does not lose it. Flash needs [[ba.sake.sharaf.SharafHandler.sessions]].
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

  /** Session key of the messages nobody has read yet. */
  private[sharaf] val NextKey = "sharaf.flash"

  /** Session key of the messages read during this request; removed before the session is saved. */
  private[sharaf] val CurrentKey = "sharaf.flash.current"

  /** Sets a message for the next request that reads flash, replacing an unread one with the same key. */
  def set(key: String, message: String): Unit = {
    val session = Session.current
    val next = session.getOpt[Map[String, String]](NextKey).getOrElse(Map.empty)
    session.set(NextKey, next.updated(key, message))
  }

  /** The message under this key; it is deleted when this request ends. */
  def get(key: String): Option[String] =
    all.get(key)

  /** All messages; they are deleted when this request ends. */
  def all: Map[String, String] = {
    val session = Session.current
    val read = session.getOpt[Map[String, String]](CurrentKey).getOrElse(Map.empty)
    if !session.keys.contains(NextKey) then read
    else {
      val unread = session.getOpt[Map[String, String]](NextKey).getOrElse(Map.empty)
      val all = read ++ unread
      session.set(CurrentKey, all)
      session.remove(NextKey)
      all
    }
  }

  /** Deletes the messages read during this request. Called before the session is saved. */
  private[sharaf] def endRequest(session: Session): Unit =
    if session.keys.contains(CurrentKey) then session.remove(CurrentKey)
}
