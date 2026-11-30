package ba.sake.sharaf.potateh

import java.nio.charset.StandardCharsets
import scala.collection.immutable.ArraySeq
import ba.sake.potateh.{Headers, ResponseBody}
import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.UnsupportedMethodException

private[potateh] object PotatehConversions {
  import ManagedHeader.*

  def parseMethod(value: String): HttpMethod = value match {
    case "GET"     => HttpMethod.GET
    case "POST"    => HttpMethod.POST
    case "PUT"     => HttpMethod.PUT
    case "DELETE"  => HttpMethod.DELETE
    case "OPTIONS" => HttpMethod.OPTIONS
    case "PATCH"   => HttpMethod.PATCH
    case "HEAD"    => HttpMethod.HEAD
    case _         => throw UnsupportedMethodException(value)
  }

  def toResponse[T](response: Response[T], requestMethod: String): ba.sake.potateh.Response = {
    // Apply explicit header updates to the body serializer's default headers.
    val contentHeaders = response.body match {
      case Some(value) => response.rw.headers(value)
      case None        => Nil
    }
    val resolved = response.headerUpdates.resolve(contentHeaders)
    val status = response.status.code

    // One pass: keep connection and framing headers for validation, forward the rest.
    var connection: Seq[String] = Nil
    var upgrade: Seq[String] = Nil
    var trailer: Seq[String] = Nil
    var lengths: Seq[String] = Nil
    var transferEncoding: Seq[String] = Nil
    // Forwarded fields never outnumber the resolved values plus one per cookie, so one array holds them.
    var capacity = response.cookieUpdates.updates.size
    resolved.foreach {
      case HeaderUpdate.Set(_, headerValues) => capacity += headerValues.size
      case _                                 => ()
    }
    val fields = new FieldArray(capacity)
    resolved.foreach {
      case HeaderUpdate.Set(name, headerValues) =>
        val headerName = name.toString
        ManagedHeader.of(headerName) match {
          case Unmanaged         => headerValues.foreach(fields.add(headerName, _))
          case Connection        => connection = headerValues
          case KeepAlive         => ()
          case Trailer           => trailer = headerValues
          case ContentLength     => lengths = headerValues
          case TransferEncoding  => transferEncoding = headerValues
          case Upgrade =>
            upgrade = headerValues
            // 426 responses must name the protocol to upgrade to.
            if status == 426 then headerValues.foreach(fields.add(headerName, _))
        }
      case _ => ()
    }

    // Reject connection features Potateh cannot honor on a response.
    val connectionFields = if connection.isEmpty then Nil else connection.flatMap(_.split(',')).map(_.trim)
    require(!connectionFields.exists(_.equalsIgnoreCase("close")), "Potateh does not support response-requested close")
    require(status == 426 || upgrade.isEmpty, "Potateh does not support protocol upgrades")
    require(trailer.isEmpty, "Potateh does not support response trailers")

    // Validate the requested framing before handing control to Potateh. -1 means no length.
    val length = contentLength(lengths)
    require(length < 0 || transferEncoding.isEmpty, "Conflicting response framing")
    val encoded = encodedBody(response)
    val knownBodyLength = if encoded == null then -1L else encoded.length.toLong
    val bodyIsSuppressed = requestMethod == "HEAD" || status == 204 || status == 205 || status == 304
    require(
      bodyIsSuppressed || length < 0 || knownBodyLength < 0 || length == knownBodyLength,
      "Response Content-Length does not match body length"
    )

    // Headers named by Connection are hop-by-hop; Potateh manages the connection. Cookies are always sent.
    if connectionFields.nonEmpty then
      fields.retain { name =>
        val requiredUpgrade = status == 426 && name.equalsIgnoreCase("Upgrade")
        requiredUpgrade || !connectionFields.exists(name.equalsIgnoreCase)
      }
    response.cookieUpdates.updates.foreach { cookie =>
      fields.add("Set-Cookie", CookieHeaders.render(cookie))
    }
    // Potateh validates every field while it serializes the head, before anything is committed, and answers an
    // invalid one with a 500; checking them here as well would be a second pass per response.
    val headers = Headers.unchecked(fields.result())

    // -1 means unknown: Potateh then chooses chunked or close-delimited framing.
    val bodyLength =
      if length >= 0 then length
      else if transferEncoding.nonEmpty then -1L
      else knownBodyLength
    val body = response.body match {
      case None if length >= 0 && (requestMethod == "HEAD" || status == 304) =>
        ResponseBody.Writer(Some(length))(_ => ())
      case None =>
        require(length <= 0, "Nonzero Content-Length without a body")
        ResponseBody.Empty
      // Potateh does not copy the array, and `encoded` can be the handler's own Array[Byte] body: it must not be
      // modified after the handler returns. Nothing in Sharaf touches the response after this point.
      case Some(_) if encoded != null && bodyLength == encoded.length => ResponseBody.bytes(encoded)
      // Everything else, including a user-set Transfer-Encoding, is serialized when Potateh writes the response.
      case Some(value) =>
        val writerLength = if bodyLength < 0 then None else Some(bodyLength)
        ResponseBody.Writer(writerLength) { output => response.rw.write(value, output) }
    }
    ba.sake.potateh.Response(status, headers, body)
  }

  /** The single requested Content-Length, or -1 when there is none. */
  private def contentLength(values: Seq[String]): Long =
    if values.isEmpty then -1L
    else {
      val text = values.head
      require(
        values.size == 1 && text.nonEmpty && text.forall(c => c >= '0' && c <= '9'),
        "Invalid response Content-Length"
      )
      text.toLongOption.getOrElse(throw new IllegalArgumentException("Response Content-Length overflow"))
    }

  /** Encodes built-in String bodies once, up front, which also gives their length; byte arrays already have one. A
    * custom serializer for these types may encode differently, so it keeps the deferred path (null).
    */
  private def encodedBody(response: Response[?]): Array[Byte] = response.body match {
    case Some(text: String) if response.rw eq StringWritable      => text.getBytes(StandardCharsets.UTF_8)
    case Some(bytes: Array[Byte]) if response.rw eq BytesWritable => bytes
    case _                                                        => null
  }

  private val StringWritable = ResponseWritable[String]
  private val BytesWritable = ResponseWritable[Array[Byte]]

}

/** Response fields in order, in one array of a known maximum size. `result` hands Potateh a `Vector` over that array,
  * or over an exact copy when fewer fields were added, instead of a builder's 32-slot array copied again.
  */
private final class FieldArray(capacity: Int) {
  private val fields = new Array[AnyRef](capacity)
  private var size = 0

  def add(name: String, value: String): Unit = {
    // A named tuple is not statically an AnyRef, though at runtime it is a Tuple2.
    fields(size) = (name = name, value = value).asInstanceOf[AnyRef]
    size += 1
  }

  /** Keeps the fields whose name passes, in order. */
  def retain(keep: String => Boolean): Unit = {
    var kept = 0
    var index = 0
    while index < size do {
      val field = fields(index).asInstanceOf[(name: String, value: String)]
      if keep(field.name) then {
        fields(kept) = fields(index)
        kept += 1
      }
      index += 1
    }
    java.util.Arrays.fill(fields, kept, size, null)
    size = kept
  }

  def result(): Vector[(name: String, value: String)] = {
    val exact = if size == fields.length then fields else java.util.Arrays.copyOf(fields, size)
    // Vector.from reuses an Array[AnyRef] of up to 32 elements wrapped in an ArraySeq.
    Vector.from(ArraySeq.unsafeWrapArray(exact)).asInstanceOf[Vector[(name: String, value: String)]]
  }
}

/** Connection and framing headers that Potateh manages itself; every other header is `Unmanaged`. */
private enum ManagedHeader {
  case Unmanaged, Connection, KeepAlive, Upgrade, Trailer, ContentLength, TransferEncoding
}

private object ManagedHeader {

  /** Classifies a header name by length first, so most headers need no string comparison. */
  def of(name: String): ManagedHeader = name.length match {
    case 7 =>
      if name.equalsIgnoreCase("Upgrade") then Upgrade
      else if name.equalsIgnoreCase("Trailer") then Trailer
      else Unmanaged
    case 10 =>
      if name.equalsIgnoreCase("Connection") then Connection
      else if name.equalsIgnoreCase("Keep-Alive") then KeepAlive
      else Unmanaged
    case 14 => if name.equalsIgnoreCase("Content-Length") then ContentLength else Unmanaged
    case 17 => if name.equalsIgnoreCase("Transfer-Encoding") then TransferEncoding else Unmanaged
    case _  => Unmanaged
  }
}
