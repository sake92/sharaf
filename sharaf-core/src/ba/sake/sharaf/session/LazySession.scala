package ba.sake.sharaf.session

import java.time.Instant
import ba.sake.tupson.JsonRW

/** The session of a request that came without a valid session cookie.
  *
  * It reads as an empty session and creates a session in `store` only when a value is set or its ID is needed, so
  * requests that never store anything (static files, bots, anonymous pages) leave nothing in the store and get no
  * cookie.
  */
private[sharaf] final class LazySession(store: SessionStore) extends Session {

  private val startedAt = Instant.now()
  private var underlying: Option[Session] = None

  /** The created session, if this request created one. */
  def materialized: Option[Session] = underlying

  private def session: Session = underlying.getOrElse {
    val created = store.create()
    underlying = Some(created)
    created
  }

  override def id: String = session.id

  override def previousId: Option[String] = underlying.flatMap(_.previousId)

  override def createdAt: Instant = underlying.fold(startedAt)(_.createdAt)

  override def lastAccessedAt: Instant = underlying.fold(startedAt)(_.lastAccessedAt)

  override def keys: Set[String] = underlying.fold(Set.empty[String])(_.keys)

  override def getOpt[T: JsonRW](key: String): Option[T] = underlying.flatMap(_.getOpt[T](key))

  override def set[T: JsonRW](key: String, value: T): Unit = session.set(key, value)

  override def remove(key: String): Unit = underlying.foreach(_.remove(key))

  override def touch(): Unit = underlying.foreach(_.touch())

  override def invalidate(): Unit = underlying.foreach(_.invalidate())

  override def isInvalid: Boolean = underlying.exists(_.isInvalid)

  // A session created during this request already has a fresh ID.
  override def regenerate(): Unit = underlying.foreach(_.regenerate())

  override def isRegenerated: Boolean = underlying.exists(_.isRegenerated)

  override def toString: String = s"LazySession(materialized=${underlying.isDefined})"
}

private[sharaf] object LazySession {

  /** The session behind `session`: `None` for a [[LazySession]] that never created one. */
  def resolve(session: Session): Option[Session] = session match {
    case lazySession: LazySession => lazySession.materialized
    case other                    => Some(other)
  }
}
