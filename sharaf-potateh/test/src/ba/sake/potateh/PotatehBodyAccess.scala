package ba.sake.potateh

/** Test access to what Potateh keeps private in a response body. */
object PotatehBodyAccess {
  def length(body: ResponseBody): Option[Long] = internal.ResponseHeadWriter.length(body)

  def bytes(body: ResponseBody.Bytes): Array[Byte] = body.value
}
