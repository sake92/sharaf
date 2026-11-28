package ba.sake.potateh

/** Test access to the body length Potateh frames a response with; `ResponseBody.Bytes` hides its contents. */
object PotatehBodyAccess {
  def length(body: ResponseBody): Option[Long] = internal.ResponseHeadWriter.length(body)
}
