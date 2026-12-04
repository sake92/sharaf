package ba.sake.sharaf.handlers

import java.nio.file.{Files, LinkOption, Path}
import java.nio.file.attribute.BasicFileAttributes
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit
import java.io.{OutputStream, RandomAccessFile}
import java.nio.charset.StandardCharsets.UTF_8
import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.*
import sttp.model.*

/** Serves GET and HEAD from a filesystem directory.
  *
  * A request for a directory serves its first existing `indexFiles` entry. Without one, `directoryListing = true`
  * renders an HTML listing of the directory; otherwise the request goes to `notFoundHandler`. A directory URL without a
  * trailing `/` is redirected to one, so relative links in the index page and the listing resolve inside it. The
  * listing leaves out names starting with `.` unless `listHiddenFiles = true`; this only hides them from the listing,
  * it does not block requests for them.
  *
  * With `precompressed` codings (`br`, `gzip`, `zstd`), a file such as `app.js` is served as its `app.js.br`,
  * `app.js.gz` or `app.js.zst` sibling when the request accepts that coding (best `Accept-Encoding` quality first) and
  * the sibling is a regular file at least as new as the original.
  */
final class FilesHandler(
    rootPath: Path,
    notFoundHandler: SharafHandler,
    enableCaching: Boolean = true,
    maxCacheAge: Long = FilesHandler.DefaultMaxCacheAge,
    enableRangeRequests: Boolean = true,
    indexFiles: Seq[String] = FilesHandler.DefaultIndexFiles,
    directoryListing: Boolean = false,
    listHiddenFiles: Boolean = false,
    precompressed: Seq[String] = Seq.empty
) extends SharafHandler {

  precompressed.foreach { coding =>
    require(
      FilesHandler.PrecompressedExtensions.contains(coding),
      s"Unsupported precompressed coding '$coding', use one of ${FilesHandler.PrecompressedExtensions.keys.mkString(", ")}"
    )
  }
  private val precompressedCodings: IndexedSeq[String] = precompressed.distinct.toIndexedSeq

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
    val realPath =
      try filePath.toRealPath()
      catch { case _: java.io.IOException => throw NotFoundException("File") }
    if !realPath.startsWith(realRoot) then throw RejectedException("Invalid path", "Path traversal attempt")
    // One stat for type, size and modification time.
    val attributes = Files.readAttributes(realPath, classOf[BasicFileAttributes])
    if attributes.isDirectory then serveDirectory(realPath, relativePath, withBody)
    else if !attributes.isRegularFile then throw RejectedException("Invalid path", "Not a regular file")
    else if !Files.isReadable(realPath) then throw RejectedException("Invalid path", "File not readable")
    else serveFile(realPath, attributes, FileMimeTypes.forPath(filePath), withBody)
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
      Response.redirectPermanent(s"./$lastSegment/$query")
    } else
      indexFile match {
        case Some(index) =>
          serveFile(
            index,
            Files.readAttributes(index, classOf[BasicFileAttributes]),
            FileMimeTypes.forPath(index),
            withBody
          )
        case None => serveListing(directory, relativePath, withBody)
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
      originalPath: Path,
      originalAttributes: BasicFileAttributes,
      mimeType: String,
      withBody: Boolean
  )(using request: Request): Response[?] = {
    val representation = selectRepresentation(originalPath, originalAttributes)
    val filePath = representation.path
    val fileSize = representation.attributes.size
    val lastModified = representation.attributes.lastModifiedTime.toInstant
    val encoding = representation.encoding

    val etag = Option.when(enableCaching) {
      generateETag(fileSize, lastModified, encoding)
    }
    val matchingETag = etag.filter { tag =>
      request.headers.get(HttpString(HeaderNames.IfNoneMatch)).exists(ETags.noneMatch(_, tag))
    }

    matchingETag match {
      case Some(tag) => Response.withStatus(StatusCode.NotModified).settingHeader("ETag", tag)
      case None      =>
        // RFC 9110 defines range handling only for GET, so HEAD gets the full representation's headers.
        val range =
          if enableRangeRequests && withBody && ifRangeMatches(etag, lastModified) then
            request.headers.get(HttpString(HeaderNames.Range)).flatMap(_.headOption).map { header =>
              FilesHandler.parseRange(header, fileSize)
            }
          else None
        range match {
          case Some(FilesHandler.ByteRange.Satisfiable(start, end)) =>
            servePartialFile(filePath, fileSize, start, end, mimeType, etag, lastModified, encoding)
          case Some(FilesHandler.ByteRange.Unsatisfiable) =>
            Response
              .withStatus(StatusCode.RangeNotSatisfiable)
              .settingHeader("Content-Range", s"bytes */$fileSize")
          case Some(FilesHandler.ByteRange.Ignored) | None =>
            serveFullFile(filePath, fileSize, mimeType, etag, lastModified, encoding, withBody)
        }
    }
  }

  private def serveFullFile(
      filePath: Path,
      fileSize: Long,
      mimeType: String,
      etag: Option[String],
      lastModified: Instant,
      encoding: Option[String],
      withBody: Boolean
  ): Response[?] = {
    val headers =
      representationHeaders(mimeType, etag, lastModified, encoding) :+ ("Content-Length" -> fileSize.toString)
    val finalHeaders = headers.map((k, v) => (HttpString(k), Seq(v)))
    // A Path body would add `Content-Disposition: attachment`, making browsers download pages and images.
    if withBody then
      Response.withBody(filePath).settingHeaders(finalHeaders).removingHeader(FilesHandler.ContentDispositionHeader)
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
      lastModified: Instant,
      encoding: Option[String]
  ): Response[?] = {
    val length = end - start + 1
    val headers = representationHeaders(mimeType, etag, lastModified, encoding) ++ Seq(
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
      lastModified: Instant,
      encoding: Option[String]
  ): Seq[(String, String)] = {
    var headers = Seq(
      "Content-Type" -> mimeType,
      "Last-Modified" -> HttpDates.format(lastModified)
    )
    encoding.foreach(coding => headers = headers.appended("Content-Encoding" -> coding))
    // The response depends on Accept-Encoding whenever siblings may be served, identity responses included.
    if precompressedCodings.nonEmpty then headers = headers.appended("Vary" -> "Accept-Encoding")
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
      case Some(value) =>
        HttpDates.parse(value).exists(_.getEpochSecond == lastModified.getEpochSecond)
    }

  /** A strong tag from size and nanosecond mtime, like nginx, Apache and Caddy use for static files. It is strong so
    * that `If-Range` (which requires strong comparison) works; GzipHandler weakens it for encoded bodies. A
    * precompressed sibling is a different representation, so its coding is part of the tag.
    */
  private def generateETag(size: Long, lastModified: Instant, encoding: Option[String]): String =
    s""""$size-${lastModified.getEpochSecond}-${lastModified.getNano}${encoding.fold("")("-" + _)}""""

  /** The original file, or the best accepted precompressed sibling: a regular file (not a symlink) that is readable and
    * not older than the original, to the second. Siblings that do not exist cost one failed stat each, in quality
    * order.
    */
  private def selectRepresentation(originalPath: Path, originalAttributes: BasicFileAttributes)(using
      request: Request
  ): FilesHandler.Representation = {
    val original = FilesHandler.Representation(originalPath, originalAttributes, None)
    if precompressedCodings.isEmpty then original
    else {
      val acceptEncoding = request.headerValues(FilesHandler.AcceptEncodingHeader)
      if acceptEncoding.isEmpty then original
      else {
        var remaining = precompressedCodings
        var selected = Option.empty[FilesHandler.Representation]
        while selected.isEmpty && remaining.nonEmpty do {
          val index = AcceptEncoding.select(acceptEncoding, remaining)
          if index < 0 then remaining = IndexedSeq.empty
          else {
            val coding = remaining(index)
            selected = sibling(originalPath, originalAttributes, coding)
            remaining = remaining.patch(index, Nil, 1)
          }
        }
        selected.getOrElse(original)
      }
    }
  }

  private def sibling(
      originalPath: Path,
      originalAttributes: BasicFileAttributes,
      coding: String
  ): Option[FilesHandler.Representation] = {
    val path =
      originalPath.resolveSibling(originalPath.getFileName.toString + FilesHandler.PrecompressedExtensions(coding))
    try {
      val attributes = Files.readAttributes(path, classOf[BasicFileAttributes], LinkOption.NOFOLLOW_LINKS)
      val usable = attributes.isRegularFile &&
        // Whole seconds: gzip -k and brotli -k copy the original's mtime without its nanoseconds.
        attributes.lastModifiedTime.to(TimeUnit.SECONDS) >= originalAttributes.lastModifiedTime.to(TimeUnit.SECONDS) &&
        Files.isReadable(path)
      Option.when(usable)(FilesHandler.Representation(path, attributes, Some(coding)))
    } catch { case _: java.io.IOException => None }
  }

}

object FilesHandler {

  val DefaultMaxCacheAge: Long = 86400 // 24 hours

  val DefaultIndexFiles: Seq[String] = Seq("index.html")

  /** File extensions of the precompressed siblings, by content coding. */
  val PrecompressedExtensions: Map[String, String] = Map("br" -> ".br", "gzip" -> ".gz", "zstd" -> ".zst")

  private val AcceptEncodingHeader = HttpString(HeaderNames.AcceptEncoding)
  private val ContentDispositionHeader = HttpString(HeaderNames.ContentDisposition)

  /** The file a response serves, with its coding when it is a precompressed sibling. */
  private final case class Representation(path: Path, attributes: BasicFileAttributes, encoding: Option[String])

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
          case SingleByteRange("", "") => ByteRange.Ignored
          case SingleByteRange("", suffix) =>
            val suffixLength = parseLength(suffix)
            if suffixLength == 0 || fileSize == 0 then ByteRange.Unsatisfiable
            else ByteRange.Satisfiable((fileSize - suffixLength).max(0), fileSize - 1)
          case SingleByteRange(first, last) =>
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
  private[sharaf] final class FileSlice(path: Path, start: Long, length: Long, mimeType: String) extends geny.Writable {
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
