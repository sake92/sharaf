package ba.sake.sharaf.session

/** Request-scoped session holder, one per thread.
  *
  * Every server adapter runs a request's whole handler chain synchronously on one thread (platform or virtual), and
  * the handlers that set it clear it in `finally`. A thread-local is required on Scala Native too: Potateh and http4s
  * serve concurrent requests on several threads there.
  */
private[sharaf] object SessionHolder {

  private val threadLocal = new ThreadLocal[Session]()

  def get: Option[Session] = Option(threadLocal.get())

  def set(session: Session): Unit = threadLocal.set(session)

  def clear(): Unit = threadLocal.remove()
}
