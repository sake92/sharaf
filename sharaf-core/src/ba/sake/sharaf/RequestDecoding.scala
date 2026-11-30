package ba.sake.sharaf

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.{CharacterCodingException, CodingErrorAction}
import java.nio.charset.StandardCharsets.UTF_8
import scala.collection.immutable.ArraySeq
import ba.sake.sharaf.exceptions.BadRequestException
import ba.sake.sharaf.routing.Path

private[sharaf] object RequestDecoding {
  def path(raw: String): Path = {
    val start = if raw.startsWith("/") then 1 else 0
    var end = raw.length
    while end > start && raw.charAt(end - 1) == '/' do end -= 1
    if end == start then Path()
    else {
      // Count first so the segments fill one exact array: request paths have only a few.
      var count = 1
      var index = start
      while index < end do {
        if raw.charAt(index) == '/' then count += 1
        index += 1
      }
      val segments = new Array[String](count)
      var segment = 0
      var segmentStart = start
      index = start
      while index < end do {
        if raw.charAt(index) == '/' then {
          segments(segment) = pathComponent(raw.substring(segmentStart, index))
          segment += 1
          segmentStart = index + 1
        }
        index += 1
      }
      segments(segment) = pathComponent(raw.substring(segmentStart, end))
      Path(ArraySeq.unsafeWrapArray(segments)*)
    }
  }

  private def pathComponent(value: String): String =
    if value.indexOf('%') < 0 then value
    else component(value, plusAsSpace = false)

  private def utf8(bytes: Array[Byte]): String =
    try
      UTF_8
        .newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes))
        .toString
    catch case _: CharacterCodingException => throw BadRequestException("Invalid UTF-8 in request")

  private def component(value: String, plusAsSpace: Boolean): String = {
    val bytes = new ByteArrayOutputStream()
    var index = 0
    while index < value.length do {
      value.charAt(index) match {
        case '%' =>
          if index + 2 >= value.length then throw BadRequestException("Invalid percent escape in request")
          val hi = hex(value.charAt(index + 1))
          val lo = hex(value.charAt(index + 2))
          if hi < 0 || lo < 0 then throw BadRequestException("Invalid percent escape in request")
          bytes.write(hi * 16 + lo)
          index += 3
        case '+' if plusAsSpace =>
          bytes.write(' ')
          index += 1
        case _ =>
          val end = value.indexOf('%', index) match {
            case -1 => value.length
            case n  => n
          }
          val literal = value.substring(index, end)
          val normalized = if plusAsSpace then literal.replace('+', ' ') else literal
          bytes.write(normalized.getBytes(UTF_8))
          index = end
      }
    }
    utf8(bytes.toByteArray)
  }

  private def hex(char: Char): Int = char match {
    case c if c >= '0' && c <= '9' => c - '0'
    case c if c >= 'a' && c <= 'f' => c - 'a' + 10
    case c if c >= 'A' && c <= 'F' => c - 'A' + 10
    case _                         => -1
  }
}
