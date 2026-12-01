package ba.sake.potateh

/** Test access to what Potateh keeps private in a response body. */
object PotatehBodyAccess {

  /** Marks a body whose length is not known up front, as Potateh does internally. */
  inline val UnknownLength = -1L

  /** The body length, or [[UnknownLength]]; a primitive so no `Option` is allocated. */
  def length(body: ResponseBody): Long = body match {
    case ResponseBody.Empty          => 0L
    case bytes: ResponseBody.Bytes   => bytes.value.length.toLong
    case writer: ResponseBody.Writer => writer.length.getOrElse(UnknownLength)
  }

  def bytes(body: ResponseBody.Bytes): Array[Byte] = body.value
}
