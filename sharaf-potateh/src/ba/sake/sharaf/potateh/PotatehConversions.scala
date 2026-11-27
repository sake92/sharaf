package ba.sake.sharaf.potateh

import ba.sake.potateh.{Headers, ResponseBody}
import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.UnsupportedMethodException

private[potateh] object PotatehConversions {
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
    val forwarded = Vector.newBuilder[(name: String, value: String)]
    resolved.foreach {
      case HeaderUpdate.Set(name, headerValues) =>
        val headerName = name.toString
        managedKind(headerName) match {
          case Unmanaged         => headerValues.foreach(value => forwarded += ((name = headerName, value = value)))
          case Connection        => connection = headerValues
          case KeepAlive         => ()
          case Trailer           => trailer = headerValues
          case ContentLength     => lengths = headerValues
          case TransferEncoding  => transferEncoding = headerValues
          case _ /* Upgrade */ =>
            upgrade = headerValues
            // 426 responses must name the protocol to upgrade to.
            if status == 426 then headerValues.foreach(value => forwarded += ((name = headerName, value = value)))
        }
      case _ => ()
    }

    // Reject connection features Potateh cannot honor on a response.
    val connectionFields = if connection.isEmpty then Nil else connection.flatMap(_.split(',')).map(_.trim)
    require(!connectionFields.exists(_.equalsIgnoreCase("close")), "Potateh does not support response-requested close")
    require(status == 426 || upgrade.isEmpty, "Potateh does not support protocol upgrades")
    require(trailer.isEmpty, "Potateh does not support response trailers")

    // Validate the requested framing before handing control to Potateh.
    val length = lengths.headOption.map { text =>
      require(
        lengths.size == 1 && text.nonEmpty && text.forall(c => c >= '0' && c <= '9'),
        "Invalid response Content-Length"
      )
      text.toLongOption.getOrElse(throw new IllegalArgumentException("Response Content-Length overflow"))
    }
    require(length.isEmpty || transferEncoding.isEmpty, "Conflicting response framing")
    val knownBodyLength = response.body.flatMap(KnownBodyLength.of)
    val bodyIsSuppressed =
      requestMethod == "HEAD" || status == 204 || status == 205 || status == 304
    require(
      bodyIsSuppressed || length.isEmpty || knownBodyLength.isEmpty || length == knownBodyLength,
      "Response Content-Length does not match body length"
    )

    // Headers named by Connection are hop-by-hop; Potateh manages the connection. Cookies are always sent.
    val fields =
      if connectionFields.isEmpty then forwarded
      else {
        val kept = Vector.newBuilder[(name: String, value: String)]
        forwarded.result().foreach { field =>
          val requiredUpgrade = status == 426 && field.name.equalsIgnoreCase("Upgrade")
          if requiredUpgrade || !connectionFields.exists(field.name.equalsIgnoreCase) then kept += field
        }
        kept
      }
    response.cookieUpdates.updates.foreach { cookie =>
      fields += ((name = "Set-Cookie", value = CookieHeaders.render(cookie)))
    }
    val headers = Headers.from(fields.result())

    // Defer body serialization until Potateh writes the response.
    val bodyLength =
      if length.nonEmpty then length
      else if transferEncoding.nonEmpty then None
      else knownBodyLength
    val body = response.body match {
      case None if length.nonEmpty && (requestMethod == "HEAD" || status == 304) =>
        ResponseBody.Writer(length)(_ => ())
      case None =>
        require(length.forall(_ == 0), "Nonzero Content-Length without a body")
        ResponseBody.Empty
      case Some(value) => ResponseBody.Writer(bodyLength) { output => response.rw.write(value, output) }
    }
    ba.sake.potateh.Response(response.status.code, headers, body)
  }

  // Connection and framing headers that Potateh manages itself.
  private inline val Unmanaged = 0
  private inline val Connection = 1
  private inline val KeepAlive = 2
  private inline val Upgrade = 3
  private inline val Trailer = 4
  private inline val ContentLength = 5
  private inline val TransferEncoding = 6

  /** Classifies a header name by length first, so most headers need no string comparison. */
  private def managedKind(name: String): Int = name.length match {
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
