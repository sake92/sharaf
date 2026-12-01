package ba.sake.sharaf.handlers

import java.nio.file.{Files, Path}
import java.time.{Instant, ZoneId, ZonedDateTime}
import java.time.format.{DateTimeFormatter, DateTimeParseException}
import java.io.{OutputStream, RandomAccessFile}
import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.*
import sttp.model.*

final class FilesHandler(
    rootPath: Path,
    notFoundHandler: SharafHandler,
    enableCaching: Boolean = true,
    maxCacheAge: Long = FilesHandler.DefaultMaxCacheAge,
    enableRangeRequests: Boolean = true
) extends SharafHandler {

  private val absoluteRoot = rootPath.toAbsolutePath.normalize()
  if !Files.exists(absoluteRoot) then throw IllegalArgumentException(s"Root path does not exist: $absoluteRoot")
  if !Files.isDirectory(absoluteRoot) then
    throw IllegalArgumentException(s"Root path is not a directory: $absoluteRoot")
  private val realRoot = absoluteRoot.toRealPath()

  override def handle(context: RequestContext): Response[?] =
    given Request = context.request
    val method = context.params.method
    val path = context.params.path
    if method != HttpMethod.GET && method != HttpMethod.HEAD then
      throw MethodNotAllowedException("Invalid method", s"Only GET and HEAD are supported, got: $method")
    val withBody = method == HttpMethod.GET
    val relativePath = path.segments.mkString("/").stripPrefix("/")
    try serve(relativePath, withBody)
    catch {
      case _: NotFoundException => notFoundHandler.handle(context)
    }

  private def serve(relativePath: String, withBody: Boolean)(using Request): Response[?] = {
    val filePath = resolvePath(relativePath)
    if !Files.exists(filePath) then throw NotFoundException("File")
    else if !Files.isRegularFile(filePath) then throw RejectedException("Invalid path", "Not a regular file")
    else if !Files.isReadable(filePath) then throw RejectedException("Invalid path", "File not readable")
    else {
      val realPath = filePath.toRealPath()
      if !realPath.startsWith(realRoot) then throw RejectedException("Invalid path", "Path traversal attempt")
      serveFile(realPath, FileMimeTypes.forPath(filePath), withBody)
    }
  }

  /** Resolves and validates a path, preventing directory traversal attacks etc.
    */
  private def resolvePath(relativePath: String): Path = {
    val cleanPath = relativePath.stripPrefix("/")
    val isSuspicious = cleanPath.contains("..") ||
      cleanPath.contains("~") ||
      cleanPath.startsWith("/") ||
      cleanPath.contains("\\")
    if isSuspicious then throw RejectedException("Invalid path", "Suspicious path detected")
    val resolvedPath = absoluteRoot.resolve(cleanPath).normalize().toAbsolutePath
    if !resolvedPath.startsWith(absoluteRoot) then throw RejectedException("Invalid path", "Path traversal attempt")
    resolvedPath
  }

  private def serveFile(
      filePath: Path,
      mimeType: String,
      withBody: Boolean
  )(using request: Request): Response[?] = {
    val fileSize = Files.size(filePath)
    val lastModified = Files.getLastModifiedTime(filePath).toInstant

    val etag = Option.when(enableCaching) {
      generateETag(fileSize, lastModified)
    }
    val matchingETag = etag.filter { tag =>
      request.headers.get(HttpString(HeaderNames.IfNoneMatch)) match {
        case Some(Seq(clientETag, _*)) => clientETag == tag
        case _                         => false
      }
    }

    matchingETag match {
      case Some(tag) => Response.withStatus(StatusCode.NotModified).settingHeader("ETag", tag)
      case None =>
        // RFC 9110 defines range handling only for GET, so HEAD gets the full representation's headers.
        val range =
          if enableRangeRequests && withBody && ifRangeMatches(etag, lastModified) then
            request.headers.get(HttpString(HeaderNames.Range)).flatMap(_.headOption).map { header =>
              FilesHandler.parseRange(header, fileSize)
            }
          else None
        range match {
          case Some(FilesHandler.ByteRange.Satisfiable(start, end)) =>
            servePartialFile(filePath, fileSize, start, end, mimeType, etag, lastModified)
          case Some(FilesHandler.ByteRange.Unsatisfiable) =>
            Response
              .withStatus(StatusCode.RangeNotSatisfiable)
              .settingHeader("Content-Range", s"bytes */$fileSize")
          case Some(FilesHandler.ByteRange.Ignored) | None =>
            serveFullFile(filePath, fileSize, mimeType, etag, lastModified, withBody)
        }
    }
  }

  private def serveFullFile(
      filePath: Path,
      fileSize: Long,
      mimeType: String,
      etag: Option[String],
      lastModified: Instant,
      withBody: Boolean
  ): Response[?] = {
    val headers = representationHeaders(mimeType, etag, lastModified) :+ ("Content-Length" -> fileSize.toString)
    val finalHeaders = headers.map((k, v) => (HttpString(k), Seq(v)))
    if withBody then Response.withBody(filePath).settingHeaders(finalHeaders)
    else Response.default.settingHeaders(finalHeaders)
  }

  /** Serves bytes `start` to `end` (inclusive), streaming them from the file. */
  private def servePartialFile(
      filePath: Path,
      fileSize: Long,
      start: Long,
      end: Long,
      mimeType: String,
      etag: Option[String],
      lastModified: Instant
  ): Response[?] = {
    val length = end - start + 1
    val headers = representationHeaders(mimeType, etag, lastModified) ++ Seq(
      "Content-Length" -> length.toString,
      "Content-Range" -> s"bytes $start-$end/$fileSize"
    )
    val finalHeaders = headers.map((k, v) => (HttpString(k), Seq(v)))
    Response
      .withStatus(StatusCode.PartialContent)
      .withBody(new FilesHandler.FileSlice(filePath, start, length, mimeType))
      .settingHeaders(finalHeaders)
  }

  private def representationHeaders(
      mimeType: String,
      etag: Option[String],
      lastModified: Instant
  ): Seq[(String, String)] = {
    var headers = Seq(
      "Content-Type" -> mimeType,
      "Last-Modified" -> formatHttpDate(lastModified)
    )
    if enableRangeRequests then headers = headers.appended("Accept-Ranges" -> "bytes")
    if enableCaching && etag.isDefined then
      headers = headers.appended("ETag" -> etag.get)
      headers = headers.appended("Cache-Control" -> s"public, max-age=$maxCacheAge")
    else headers = headers.appended("Cache-Control" -> "no-cache, no-store, must-revalidate")
    headers
  }

  /** A Range applies only when an `If-Range` validator, if present, still matches (RFC 9110, 13.1.5). An entity tag
    * must match strongly, so a weak ETag never satisfies it; a date must equal `Last-Modified`.
    */
  private def ifRangeMatches(etag: Option[String], lastModified: Instant)(using request: Request): Boolean =
    request.headers.get(HttpString(HeaderNames.IfRange)).flatMap(_.headOption).map(_.trim) match {
      case None                                  => true
      case Some(value) if value.startsWith("W/") => false
      case Some(value) if value.startsWith("\"") => etag.contains(value)
      case Some(value)                           =>
        try ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toEpochSecond == lastModified.getEpochSecond
        catch { case _: DateTimeParseException => false }
    }

  private def generateETag(size: Long, lastModified: Instant): String =
    s"""W/"$size-${lastModified.getEpochSecond}-${lastModified.getNano}""""

  /** Formats an Instant as HTTP date (RFC 7231).
    */
  private def formatHttpDate(instant: Instant): String = {
    val formatter = DateTimeFormatter.RFC_1123_DATE_TIME
    ZonedDateTime.ofInstant(instant, ZoneId.of("GMT")).format(formatter)
  }
}

object FilesHandler {

  val DefaultMaxCacheAge: Long = 86400 // 24 hours

  private[sharaf] enum ByteRange {

    /** Bytes `start` to `end`, both inclusive and within the file. */
    case Satisfiable(start: Long, end: Long)

    /** Well-formed, but no requested byte exists in the file: 416. */
    case Unsatisfiable

    /** Malformed, an unknown unit, or several ranges: serve the full file with 200, as RFC 9110 permits. */
    case Ignored
  }

  private val SingleByteRange = """(\d*)-(\d*)""".r

  /** Parses a single-range `Range` header such as `bytes=0-99`, `bytes=100-` or `bytes=-100` (RFC 9110, 14.1.2). */
  private[sharaf] def parseRange(header: String, fileSize: Long): ByteRange = {
    val equalsAt = header.indexOf('=')
    if equalsAt < 0 || !header.substring(0, equalsAt).trim.equalsIgnoreCase("bytes") then ByteRange.Ignored
    else {
      val specs = header.substring(equalsAt + 1).split(',').map(_.trim).filter(_.nonEmpty)
      if specs.length != 1 then ByteRange.Ignored
      else
        specs.head match {
          case SingleByteRange("", "")       => ByteRange.Ignored
          case SingleByteRange("", suffix)   =>
            val suffixLength = parseLength(suffix)
            if suffixLength == 0 || fileSize == 0 then ByteRange.Unsatisfiable
            else ByteRange.Satisfiable((fileSize - suffixLength).max(0), fileSize - 1)
          case SingleByteRange(first, last)  =>
            val start = parseLength(first)
            val end = if last.isEmpty then Long.MaxValue else parseLength(last)
            if end < start then ByteRange.Ignored
            else if start >= fileSize then ByteRange.Unsatisfiable
            else ByteRange.Satisfiable(start, end.min(fileSize - 1))
          case _ => ByteRange.Ignored
        }
    }
  }

  /** Digits only (the regex guarantees that); values beyond Long saturate, since any such offset is past the file. */
  private def parseLength(digits: String): Long =
    digits.toLongOption.getOrElse(Long.MaxValue)

  /** Streams `length` bytes of a file starting at `start`, without loading them into memory. */
  private[sharaf] final class FileSlice(path: Path, start: Long, length: Long, mimeType: String)
      extends geny.Writable {
    override def httpContentType: Option[String] = Some(mimeType)
    override def contentLength: Option[Long] = Some(length)
    override def writeBytesTo(out: OutputStream): Unit = {
      val file = new RandomAccessFile(path.toFile, "r")
      try {
        file.seek(start)
        val buffer = new Array[Byte](length.min(64 * 1024).toInt.max(1))
        var remaining = length
        while remaining > 0 do {
          val read = file.read(buffer, 0, remaining.min(buffer.length).toInt)
          if read < 0 then throw new java.io.EOFException(s"File $path ended before the requested range")
          out.write(buffer, 0, read)
          remaining -= read
        }
      } finally file.close()
    }
  }
}
