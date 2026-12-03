package ba.sake.sharaf.handlers

import java.nio.file.{Files, Path}
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.io.{OutputStream, RandomAccessFile}
import java.nio.charset.StandardCharsets.UTF_8
import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.*
import sttp.model.*

/** Serves GET and HEAD from a filesystem directory.
  *
  * A request for a directory serves its first existing `indexFiles` entry. Without one, `directoryListing = true`
  * renders an HTML listing of the directory; otherwise the request goes to `notFoundHandler`. A directory URL without
  * a trailing `/` is redirected to one, so relative links in the index page and the listing resolve inside it. The
  * listing leaves out names starting with `.` unless `listHiddenFiles = true`; this only hides them from the listing,
  * it does not block requests for them.
  */
final class FilesHandler(
    rootPath: Path,
    notFoundHandler: SharafHandler,
    enableCaching: Boolean = true,
    maxCacheAge: Long = FilesHandler.DefaultMaxCacheAge,
    enableRangeRequests: Boolean = true,
    indexFiles: Seq[String] = FilesHandler.DefaultIndexFiles,
    directoryListing: Boolean = false,
    listHiddenFiles: Boolean = false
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
    val realPath = filePath.toRealPath()
    if !realPath.startsWith(realRoot) then throw RejectedException("Invalid path", "Path traversal attempt")
    if Files.isDirectory(realPath) then serveDirectory(realPath, relativePath, withBody)
    else if !Files.isRegularFile(realPath) then throw RejectedException("Invalid path", "Not a regular file")
    else if !Files.isReadable(realPath) then throw RejectedException("Invalid path", "File not readable")
    else serveFile(realPath, FileMimeTypes.forPath(filePath), withBody)
  }

  private def serveDirectory(directory: Path, relativePath: String, withBody: Boolean)(using
      request: Request
  ): Response[?] = {
    val indexFile = indexFiles.iterator
      .map(name => directory.resolve(name))
      .find(path => Files.isRegularFile(path) && Files.isReadable(path))
      .map(_.toRealPath())
      .filter(_.startsWith(realRoot))
    if indexFile.isEmpty && !directoryListing then throw NotFoundException("File")
    val rawPath = request.rawPath
    if !rawPath.endsWith("/") then {
      // Relative, so it works under any mount prefix; "./" keeps a segment like "a:b" from reading as a scheme.
      val lastSegment = rawPath.substring(rawPath.lastIndexOf('/') + 1)
      val query = request.queryStringRaw.fold("")("?" + _)
      Response.redirect(s"./$lastSegment/$query")
    } else
      indexFile match {
        case Some(index) => serveFile(index, FileMimeTypes.forPath(index), withBody)
        case None        => serveListing(directory, relativePath, withBody)
      }
  }

  private def serveListing(directory: Path, relativePath: String, withBody: Boolean): Response[?] = {
    val stream = Files.list(directory)
    val entries =
      try {
        val iterator = stream.iterator()
        val builder = List.newBuilder[FilesHandler.ListingEntry]
        while iterator.hasNext do listingEntry(iterator.next()).foreach(builder += _)
        builder.result()
      } finally stream.close()
    val html = FilesHandler.renderListing(relativePath, entries)
    val headers = Seq(
      HttpString(HeaderNames.ContentType) -> Seq("text/html; charset=utf-8"),
      HttpString(HeaderNames.CacheControl) -> Seq("no-cache")
    )
    if withBody then Response.withBody(html).settingHeaders(headers)
    else
      Response.default.settingHeaders(
        headers.appended(HttpString(HeaderNames.ContentLength) -> Seq(html.getBytes(UTF_8).length.toString))
      )
  }

  /** None for hidden names (unless listed), unreadable entries, and symlinks that leave the root or are broken. */
  private def listingEntry(path: Path): Option[FilesHandler.ListingEntry] = {
    val name = path.getFileName.toString
    if !listHiddenFiles && name.startsWith(".") then None
    else
      try {
        val realPath = path.toRealPath()
        if !realPath.startsWith(realRoot) || !Files.isReadable(realPath) then None
        else {
          val lastModified = Files.getLastModifiedTime(realPath).toInstant
          if Files.isDirectory(realPath) then Some(FilesHandler.ListingEntry(name, None, lastModified))
          else if Files.isRegularFile(realPath) then
            Some(FilesHandler.ListingEntry(name, Some(Files.size(realPath)), lastModified))
          else None
        }
      } catch { case _: java.io.IOException => None }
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
      request.headers.get(HttpString(HeaderNames.IfNoneMatch)).exists(ETags.noneMatch(_, tag))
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
      "Last-Modified" -> HttpDates.format(lastModified)
    )
    if enableRangeRequests then headers = headers.appended("Accept-Ranges" -> "bytes")
    if enableCaching && etag.isDefined then
      headers = headers.appended("ETag" -> etag.get)
      headers = headers.appended("Cache-Control" -> s"public, max-age=$maxCacheAge")
    else headers = headers.appended("Cache-Control" -> "no-cache, no-store, must-revalidate")
    headers
  }

  /** A Range applies only when an `If-Range` validator, if present, still matches (RFC 9110, 13.1.5). An entity tag
    * must match strongly, so a weak ETag (such as one GzipHandler weakened) never satisfies it; a date must equal
    * `Last-Modified`.
    */
  private def ifRangeMatches(etag: Option[String], lastModified: Instant)(using request: Request): Boolean =
    request.headers.get(HttpString(HeaderNames.IfRange)).flatMap(_.headOption).map(_.trim) match {
      case None                                  => true
      case Some(value) if value.startsWith("W/") => false
      case Some(value) if value.startsWith("\"") => etag.contains(value)
      case Some(value)                           =>
        HttpDates.parse(value).exists(_.getEpochSecond == lastModified.getEpochSecond)
    }

  /** A strong tag from size and nanosecond mtime, like nginx, Apache and Caddy use for static files. It is strong so
    * that `If-Range` (which requires strong comparison) works; GzipHandler weakens it for encoded bodies.
    */
  private def generateETag(size: Long, lastModified: Instant): String =
    s""""$size-${lastModified.getEpochSecond}-${lastModified.getNano}""""

}

object FilesHandler {

  val DefaultMaxCacheAge: Long = 86400 // 24 hours

  val DefaultIndexFiles: Seq[String] = Seq("index.html")

  /** A listed file, or a directory when `size` is empty. */
  private[sharaf] final case class ListingEntry(name: String, size: Option[Long], lastModified: Instant) {
    def isDirectory: Boolean = size.isEmpty
  }

  /** Directories first, then files, each sorted by name. Links are relative to the directory URL, which ends in `/`. */
  private[sharaf] def renderListing(relativePath: String, entries: Seq[ListingEntry]): String = {
    val title = escapeHtml(if relativePath.isEmpty then "/" else s"/$relativePath/")
    val sorted = entries.sortBy(entry => (!entry.isDirectory, entry.name.toLowerCase, entry.name))
    val rows = new StringBuilder
    if relativePath.nonEmpty then
      rows.append("""<tr><td><a href="../">../</a></td><td></td><td></td></tr>""").append('\n')
    sorted.foreach { entry =>
      val suffix = if entry.isDirectory then "/" else ""
      val href = encodePathSegment(entry.name) + suffix
      val size = entry.size.fold("-")(_.toString)
      val modified = entry.lastModified.truncatedTo(ChronoUnit.SECONDS).toString
      rows
        .append(s"""<tr><td><a href="$href">${escapeHtml(entry.name)}$suffix</a></td>""")
        .append(s"""<td class="size">$size</td><td>$modified</td></tr>""")
        .append('\n')
    }
    s"""<!DOCTYPE html>
       |<html>
       |<head>
       |<meta charset="utf-8">
       |<title>Index of $title</title>
       |<style>
       |body { font-family: sans-serif; margin: 2em; }
       |table { border-collapse: collapse; }
       |th, td { text-align: left; padding: 0.2em 1.5em 0.2em 0; }
       |td.size { text-align: right; font-family: monospace; }
       |</style>
       |</head>
       |<body>
       |<h1>Index of $title</h1>
       |<table>
       |<thead><tr><th>Name</th><th>Size</th><th>Last modified</th></tr></thead>
       |<tbody>
       |$rows</tbody>
       |</table>
       |</body>
       |</html>
       |""".stripMargin
  }

  private def escapeHtml(value: String): String = {
    val out = new StringBuilder(value.length)
    value.foreach {
      case '&'  => out.append("&amp;")
      case '<'  => out.append("&lt;")
      case '>'  => out.append("&gt;")
      case '"'  => out.append("&quot;")
      case '\'' => out.append("&#39;")
      case c    => out.append(c)
    }
    out.toString
  }

  /** Percent-encodes all but RFC 3986 unreserved characters, so any file name is a safe relative path segment. */
  private def encodePathSegment(value: String): String = {
    val out = new StringBuilder
    value.getBytes(UTF_8).foreach { byte =>
      val c = (byte & 0xff).toChar
      if (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || "-._~".indexOf(c) >= 0 then
        out.append(c)
      else out.append(f"%%${byte & 0xff}%02X")
    }
    out.toString
  }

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
