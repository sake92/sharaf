package ba.sake.sharaf

import scala.collection.immutable.ArraySeq

/** Headers represented as a series of immutable transformations. This is handy when you dynamically remove header(s),
  * maybe set by a previous Undertow handler.
  *
  * @param updates
  *   Series of header transformations
  */
private[sharaf] final case class HeaderUpdates(updates: Seq[HeaderUpdate]) {

  def effective(name: HttpString, bodyHeaders: Seq[(HttpString, Seq[String])]): Option[Seq[String]] = {
    var effectiveValues = Option.empty[Seq[String]]
    bodyHeaders.foreach { case (headerName, values) =>
      if name == headerName then {
        effectiveValues = Option.when(values.nonEmpty)(values)
      }
    }
    updates.foreach {
      case HeaderUpdate.Set(headerName, values) if name == headerName =>
        effectiveValues = Option.when(values.nonEmpty)(values)
      case HeaderUpdate.Remove(headerName) if name == headerName =>
        effectiveValues = None
      case _ =>
        ()
    }
    effectiveValues
  }

  /** Whether the body headers or any update, including a removal, names this header. */
  def mentions(name: HttpString, bodyHeaders: Seq[(HttpString, Seq[String])]): Boolean =
    bodyHeaders.exists(_._1 == name) || updates.exists {
      case HeaderUpdate.Set(headerName, _) => headerName == name
      case HeaderUpdate.Remove(headerName) => headerName == name
    }

  /** Body headers precede explicit updates. Keep removals so adapters can clear headers from earlier handlers.
    *
    * One update per header name, in the order names first appear; the last update for a name wins. A `Set` without
    * values is a removal.
    */
  def resolve(bodyHeaders: Seq[(HttpString, Seq[String])]): Seq[HeaderUpdate] = {
    // A response has a few header names, so a linear scan of one array beats building a map.
    val resolved = new Array[HeaderUpdate](bodyHeaders.size + updates.size)
    var count = 0

    def put(name: HttpString, update: HeaderUpdate): Unit = {
      var index = 0
      while index < count && !sameName(resolved(index), name) do index += 1
      resolved(index) = update
      if index == count then count += 1
    }

    bodyHeaders.foreach { (name, values) =>
      put(name, if values.isEmpty then HeaderUpdate.Remove(name) else HeaderUpdate.Set(name, values))
    }
    updates.foreach {
      case update @ HeaderUpdate.Set(name, values) =>
        put(name, if values.isEmpty then HeaderUpdate.Remove(name) else update)
      case update @ HeaderUpdate.Remove(name) => put(name, update)
    }
    ArraySeq.unsafeWrapArray(if count == resolved.length then resolved else java.util.Arrays.copyOf(resolved, count))
  }

  private def sameName(update: HeaderUpdate, name: HttpString): Boolean = {
    val existing = update match {
      case HeaderUpdate.Set(n, _) => n
      case HeaderUpdate.Remove(n) => n
    }
    // HttpString caches its case-insensitive hash, which rules out most names without comparing characters.
    existing.hashCode == name.hashCode && existing == name
  }

  def setting(name: HttpString, values: Seq[String]): HeaderUpdates =
    copy(updates = updates.appended(HeaderUpdate.Set(name, values)))

  def setting(name: HttpString, value: String): HeaderUpdates =
    copy(updates = updates.appended(HeaderUpdate.Set(name, Seq(value))))

  def removing(name: HttpString): HeaderUpdates =
    copy(updates = updates.appended(HeaderUpdate.Remove(name)))

}

private[sharaf] enum HeaderUpdate:
  case Set(name: HttpString, values: Seq[String])
  case Remove(name: HttpString)
