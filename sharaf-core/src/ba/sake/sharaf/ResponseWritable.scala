package ba.sake.sharaf

import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.io.{FileInputStream, InputStream, OutputStream}
import scala.util.Using
import sttp.model.HeaderNames
import ba.sake.tupson.{JsonRW, writeJson}
import java.util.concurrent.TimeUnit

private val ContentTypeHttpString = HttpString(HeaderNames.ContentType)
private val ContentDispositionHttpString = HttpString(HeaderNames.ContentDisposition)
private val CacheControlHttpString = HttpString(HeaderNames.CacheControl)
private val ConnectionHttpString = HttpString(HeaderNames.Connection)

trait ResponseWritable[-T]:
  def write(value: T, outputStream: OutputStream): Unit
  def headers(value: T): Seq[(HttpString, Seq[String])]

object ResponseWritable extends LowPriResponseWritableInstances {

  def apply[T](using rw: ResponseWritable[T]): ResponseWritable[T] = rw

  /* instances */
  given ResponseWritable[String] with {
    override def write(value: String, outputStream: OutputStream): Unit =
      outputStream.write(value.getBytes(StandardCharsets.UTF_8))
    override def headers(value: String): Seq[(HttpString, Seq[String])] = Seq(
      ContentTypeHttpString -> Seq("text/plain; charset=utf-8")
    )
  }

  /** [[html.Html]], [[html.Xml]] and any other [[html.Content]], with its content type in UTF-8. */
  given ResponseWritable[html.Content] with {
    override def write(value: html.Content, outputStream: OutputStream): Unit =
      outputStream.write(value.body.getBytes(StandardCharsets.UTF_8))
    override def headers(value: html.Content): Seq[(HttpString, Seq[String])] = Seq(
      ContentTypeHttpString -> Seq(s"${value.contentType}; charset=utf-8")
    )
  }

  given ResponseWritable[Array[Byte]] with {
    override def write(value: Array[Byte], outputStream: OutputStream): Unit =
      outputStream.write(value)

    // application/octet-stream says "it can be anything"
    override def headers(value: Array[Byte]): Seq[(HttpString, Seq[String])] = Seq(
      ContentTypeHttpString -> Seq("application/octet-stream")
    )
  }

  given ResponseWritable[InputStream] with {
    override def write(value: InputStream, outputStream: OutputStream): Unit =
      Using.resource(value) { is =>
        is.transferTo(outputStream)
      }

    // application/octet-stream says "it can be anything"
    override def headers(value: InputStream): Seq[(HttpString, Seq[String])] = Seq(
      ContentTypeHttpString -> Seq("application/octet-stream")
    )
  }

  given ResponseWritable[Path] with {
    override def write(value: Path, outputStream: OutputStream): Unit =
      ResponseWritable[InputStream].write(
        new FileInputStream(value.toFile),
        outputStream
      )

    // https://stackoverflow.com/questions/20508788/do-i-need-content-type-application-octet-stream-for-file-download
    override def headers(value: Path): Seq[(HttpString, Seq[String])] = Seq(
      ContentTypeHttpString -> Seq("application/octet-stream"),
      ContentDispositionHttpString -> Seq(s""" attachment; filename="${value.getFileName}" """.trim)
    )
  }

  given [T: JsonRW]: ResponseWritable[T] with {
    override def write(value: T, outputStream: OutputStream): Unit =
      value.writeJson(outputStream)
    override def headers(value: T): Seq[(HttpString, Seq[String])] = Seq(
      ContentTypeHttpString -> Seq("application/json; charset=utf-8")
    )
  }

  given ResponseWritable[SseSender] with {
    override def write(value: SseSender, outputStream: OutputStream): Unit = {
      value.initPingThread()
      try {
        var done = false
        while !done && !value._isDone do {
          val event = value.queue.poll(50, TimeUnit.MILLISECONDS)
          if event != null then {
            done = event.isInstanceOf[ServerSentEvent.Done]
            outputStream.write(event.sseBytes)
            outputStream.flush()
          }
        }
        if !value._isDone then value.invokeOnComplete()
      } catch {
        case e: Exception => value.invokeOnError(e)
      }
    }

    override def headers(value: SseSender): Seq[(HttpString, Seq[String])] = Seq(
      ContentTypeHttpString -> Seq("text/event-stream"),
      CacheControlHttpString -> Seq("no-cache"),
      ConnectionHttpString -> Seq("keep-alive")
    )
  }

  given ResponseWritable[geny.Writable] with {
    override def write(value: geny.Writable, outputStream: OutputStream): Unit =
      value.writeBytesTo(outputStream)

    // application/octet-stream says "it can be anything"
    override def headers(value: geny.Writable): Seq[(HttpString, Seq[String])] =
      Seq(
        ContentTypeHttpString -> Seq(value.httpContentType.getOrElse("application/octet-stream"))
      )
  }
}

trait LowPriResponseWritableInstances {}
