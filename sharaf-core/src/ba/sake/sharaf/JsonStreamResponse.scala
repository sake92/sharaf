package ba.sake.sharaf

import java.io.OutputStream
import sttp.model.HeaderNames
import ba.sake.tupson.{JsonRW, writeJsonArray, writeJsonLines}

/** A response body of many JSON values, written one at a time, so they never have to be in memory together:
  * {{{
  * Response.withBody(JsonStreamResponse.array(cars)) // [{...},{...}]
  * Response.withBody(JsonStreamResponse.lines(cars)) // one {...} per line
  * }}}
  *
  * The values are read after the route has returned, so an iterator must not depend on something that the route closes,
  * such as a database connection. If `values` is `AutoCloseable`, it is closed after the response is written, also when
  * writing fails.
  */
final class JsonStreamResponse private (
    private[sharaf] val contentType: String,
    values: IterableOnce[?],
    writeValues: OutputStream => Unit
) {
  private[sharaf] def write(outputStream: OutputStream): Unit =
    try writeValues(outputStream)
    finally close()

  private[sharaf] def close(): Unit = values match {
    case closeable: AutoCloseable => closeable.close()
    case _                        => ()
  }
}

object JsonStreamResponse {

  /** One JSON array, sent as `application/json`. */
  def array[T: JsonRW](values: IterableOnce[T]): JsonStreamResponse =
    new JsonStreamResponse("application/json; charset=utf-8", values, out => values.writeJsonArray(out))

  /** Newline-delimited JSON (NDJSON, JSON Lines): one value per line, sent as `application/x-ndjson`. */
  def lines[T: JsonRW](values: IterableOnce[T]): JsonStreamResponse =
    new JsonStreamResponse("application/x-ndjson; charset=utf-8", values, out => values.writeJsonLines(out))

  given ResponseWritable[JsonStreamResponse] with {
    override def write(value: JsonStreamResponse, outputStream: OutputStream): Unit =
      value.write(outputStream)
    override def headers(value: JsonStreamResponse): Seq[(HttpString, Seq[String])] =
      Seq(HttpString(HeaderNames.ContentType) -> Seq(value.contentType))
  }
}
