package ba.sake.sharaf.handlers

import java.nio.file.Files
import java.nio.charset.StandardCharsets.UTF_8
import sttp.client4.quick.*
import sttp.model.{HeaderNames, StatusCode}
import ba.sake.sharaf.*

abstract class AbstractFilesHandlerTest extends munit.FunSuite with ServerFixture {

  private def withFiles(check: String => Unit): Unit = {
    val directory = Files.createTempDirectory("sharaf-static-")
    val file = directory.resolve("text_file.txt")
    try {
      Files.write(file, "a text file".getBytes(UTF_8))
      val routesHandler = SharafHandler.routes(
        Routes { case GET -> Path("hello") => Response.withBody("Hello World!") },
        SharafHandler.files(directory)
      )
      withHandler(SharafHandler.exceptions(routesHandler))(check)
    } finally {
      Files.deleteIfExists(file)
      Files.delete(directory)
    }
  }

  test("GET text_file.txt should work") {
    withFiles { baseUrl =>
      val res = request.get(uri"$baseUrl/text_file.txt").send(httpBackend)
      assertEquals(res.body, "a text file")
      assertEquals(res.headers(HeaderNames.ContentType), Seq("text/plain"))
    }
  }

  test("HEAD text_file.txt should return headers only") {
    withFiles { baseUrl =>
      val res = request.head(uri"$baseUrl/text_file.txt").send(httpBackend)
      assertEquals(res.body, "")
      assertEquals(res.headers(HeaderNames.ContentType), Seq("text/plain"))
    }
  }

  test("file ETag is strong and supports conditional GET with weak comparison") {
    withFiles { baseUrl =>
      val initial = request.get(uri"$baseUrl/text_file.txt").send(httpBackend)
      val etag = initial.header(HeaderNames.Etag).getOrElse(fail("Expected an ETag header"))
      assert(etag.startsWith("\""), etag)
      for ifNoneMatch <- Seq(etag, s"W/$etag", s"\"other\", $etag", "*") do {
        val cached =
          request.get(uri"$baseUrl/text_file.txt").header(HeaderNames.IfNoneMatch, ifNoneMatch).send(httpBackend)
        assertEquals(cached.code, StatusCode.NotModified, ifNoneMatch)
        assertEquals(cached.header(HeaderNames.Etag), Some(etag), ifNoneMatch)
      }
      val changed =
        request.get(uri"$baseUrl/text_file.txt").header(HeaderNames.IfNoneMatch, "\"other\"").send(httpBackend)
      assertEquals(changed.code, StatusCode.Ok)
    }
  }

  // "a text file" is 11 bytes: offsets 0..10
  private def rangeRequest(baseUrl: String, headers: (String, String)*): HttpConnection.Response = {
    val address = java.net.URI.create(baseUrl)
    val connection = new HttpConnection(new java.net.InetSocketAddress(address.getHost, address.getPort))
    try connection.request("GET", "/text_file.txt", headers = headers)
    finally connection.close()
  }

  test("Range returns 206 with the requested bytes") {
    withFiles { baseUrl =>
      for (range, expected, contentRange) <- Seq(
          ("bytes=2-5", "text", "bytes 2-5/11"),
          ("bytes=7-", "file", "bytes 7-10/11"),
          ("bytes=-4", "file", "bytes 7-10/11"),
          ("bytes=7-1000", "file", "bytes 7-10/11"),
          ("bytes=-1000", "a text file", "bytes 0-10/11"),
          ("BYTES = 0-0", "a", "bytes 0-0/11")
        )
      do {
        val res = rangeRequest(baseUrl, "Range" -> range)
        assertEquals(res.status, StatusCode.PartialContent.code, range)
        assertEquals(res.body, expected, range)
        assertEquals(res.headers.get("content-range"), Some(contentRange), range)
        assertEquals(res.headers.get("content-length"), Some(expected.length.toString), range)
        assertEquals(res.headers.get("content-type"), Some("text/plain"), range)
      }
    }
  }

  test("Unsatisfiable Range returns 416 with the file size") {
    withFiles { baseUrl =>
      for range <- Seq("bytes=11-", "bytes=100-200", "bytes=-0") do {
        val res = rangeRequest(baseUrl, "Range" -> range)
        assertEquals(res.status, StatusCode.RangeNotSatisfiable.code, range)
        assertEquals(res.headers.get("content-range"), Some("bytes */11"), range)
      }
    }
  }

  test("Malformed, multiple or non-byte ranges return the full file") {
    withFiles { baseUrl =>
      for range <- Seq("bytes=5-2", "bytes=abc", "bytes=-", "items=0-1", "bytes=0-1,4-5") do {
        val res = rangeRequest(baseUrl, "Range" -> range)
        assertEquals(res.status, StatusCode.Ok.code, range)
        assertEquals(res.body, "a text file", range)
        assertEquals(res.headers.get("accept-ranges"), Some("bytes"), range)
      }
    }
  }

  test("If-Range applies the Range only while the validator matches") {
    withFiles { baseUrl =>
      val full = rangeRequest(baseUrl)
      val lastModified = full.headers("last-modified")
      assert(lastModified.matches("""\w{3}, \d{2} \w{3} \d{4} \d{2}:\d{2}:\d{2} GMT"""), lastModified)
      val etag = full.headers("etag")
      for validator <- Seq(lastModified, etag) do {
        val partial = rangeRequest(baseUrl, "Range" -> "bytes=0-0", "If-Range" -> validator)
        assertEquals(partial.status, StatusCode.PartialContent.code, validator)
        assertEquals(partial.body, "a", validator)
      }
      // A weak tag never satisfies If-Range, even when its opaque value matches.
      for stale <- Seq("Thu, 01 Jan 1970 00:00:00 GMT", s"W/$etag", "\"other\"", "garbage") do {
        val res = rangeRequest(baseUrl, "Range" -> "bytes=0-0", "If-Range" -> stale)
        assertEquals(res.status, StatusCode.Ok.code, stale)
        assertEquals(res.body, "a text file", stale)
      }
    }
  }

  test("HEAD ignores Range") {
    withFiles { baseUrl =>
      val res = request.head(uri"$baseUrl/text_file.txt").header(HeaderNames.Range, "bytes=0-1").send(httpBackend)
      assertEquals(res.code, StatusCode.Ok)
      assertEquals(res.header(HeaderNames.ContentLength), Some("11"))
      assertEquals(res.header(HeaderNames.AcceptRanges), Some("bytes"))
    }
  }

  test("Range is ignored when range requests are disabled") {
    val directory = Files.createTempDirectory("sharaf-static-")
    val file = directory.resolve("text_file.txt")
    try {
      Files.write(file, "a text file".getBytes(UTF_8))
      val handler = FilesHandler(directory, SharafHandler.DefaultNotFoundHandler, enableRangeRequests = false)
      withHandler(SharafHandler.exceptions(handler)) { baseUrl =>
        val res = rangeRequest(baseUrl, "Range" -> "bytes=0-1")
        assertEquals(res.status, StatusCode.Ok.code)
        assertEquals(res.body, "a text file")
        assertEquals(res.headers.get("accept-ranges"), None)
      }
    } finally {
      Files.deleteIfExists(file)
      Files.delete(directory)
    }
  }

  test("gzip leaves partial content alone; encoded bodies get a weak ETag and no Accept-Ranges") {
    val directory = Files.createTempDirectory("sharaf-static-")
    val file = directory.resolve("text_file.txt")
    try {
      Files.write(file, "a text file".getBytes(UTF_8))
      val handler = SharafHandler.gzip(SharafHandler.files(directory))
      withHandler(SharafHandler.exceptions(handler)) { baseUrl =>
        val partial = rangeRequest(baseUrl, "Range" -> "bytes=2-5", "Accept-Encoding" -> "gzip")
        assertEquals(partial.status, StatusCode.PartialContent.code)
        assertEquals(partial.headers.get("content-encoding"), None)
        assertEquals(partial.body, "text")
        val identity = rangeRequest(baseUrl)
        val strongETag = identity.headers("etag")
        val full = rangeRequest(baseUrl, "Accept-Encoding" -> "gzip")
        assertEquals(full.headers.get("content-encoding"), Some("gzip"))
        assertEquals(full.headers.get("accept-ranges"), None)
        assertEquals(full.headers.get("etag"), Some(s"W/$strongETag"))
        // The gzip variant's weak tag still revalidates, but cannot be used to resume a range.
        val revalidated = rangeRequest(baseUrl, "Accept-Encoding" -> "gzip", "If-None-Match" -> s"W/$strongETag")
        assertEquals(revalidated.status, StatusCode.NotModified.code)
        val resumed = rangeRequest(baseUrl, "Range" -> "bytes=0-0", "If-Range" -> s"W/$strongETag")
        assertEquals(resumed.status, StatusCode.Ok.code)
      }
    } finally {
      Files.deleteIfExists(file)
      Files.delete(directory)
    }
  }

  test("POST text_file.txt should be rejected") {
    withFiles { baseUrl =>
      val res = request.post(uri"$baseUrl/text_file.txt").send(httpBackend)
      assertEquals(res.code, StatusCode.MethodNotAllowed)
    }
  }

  test("Suspicious path should be rejected") {
    withFiles { baseUrl =>
      // Send the path unchanged; the Native HTTP client normalizes dot segments.
      val address = java.net.URI.create(baseUrl)
      val connection = new HttpConnection(new java.net.InetSocketAddress(address.getHost, address.getPort))
      try {
        val res = connection.request("GET", "/../text_file.txt")
        assertEquals(res.status, StatusCode.Forbidden.code)
      } finally connection.close()
    }
  }

  // site/index.html, docs/{guide/, a.txt, "b & <c>.txt", .secret}, empty/
  private def withSite(directoryListing: Boolean, listHiddenFiles: Boolean = false)(check: String => Unit): Unit = {
    val root = Files.createTempDirectory("sharaf-site-")
    def write(relative: String, content: String): Unit = {
      val file = root.resolve(relative)
      Files.createDirectories(file.getParent)
      Files.write(file, content.getBytes(UTF_8))
    }
    def deleteTree(path: java.nio.file.Path): Unit = {
      if Files.isDirectory(path) then {
        val children = Files.list(path)
        try children.toArray.foreach(child => deleteTree(child.asInstanceOf[java.nio.file.Path]))
        finally children.close()
      }
      Files.delete(path)
    }
    try {
      write("site/index.html", "<p>site home</p>")
      write("docs/a.txt", "aaa")
      write("docs/b & <c>.txt", "bc")
      write("docs/.secret", "hidden")
      write("docs/guide/intro.txt", "intro")
      Files.createDirectories(root.resolve("empty"))
      val handler = FilesHandler(
        root,
        SharafHandler.DefaultNotFoundHandler,
        directoryListing = directoryListing,
        listHiddenFiles = listHiddenFiles
      )
      withHandler(SharafHandler.exceptions(handler))(check)
    } finally deleteTree(root)
  }

  private def rawRequest(baseUrl: String, method: String, path: String): HttpConnection.Response = {
    val address = java.net.URI.create(baseUrl)
    val connection = new HttpConnection(new java.net.InetSocketAddress(address.getHost, address.getPort))
    try connection.request(method, path)
    finally connection.close()
  }

  test("a directory serves its index.html, and redirects to a trailing slash first") {
    withSite(directoryListing = false) { baseUrl =>
      val res = rawRequest(baseUrl, "GET", "/site/")
      assertEquals(res.status, StatusCode.Ok.code)
      assertEquals(res.body, "<p>site home</p>")
      assertEquals(res.headers.get("content-type"), Some("text/html"))
      val redirect = rawRequest(baseUrl, "GET", "/site?x=1&y=%20")
      assertEquals(redirect.status, StatusCode.MovedPermanently.code)
      assertEquals(redirect.headers.get("location"), Some("./site/?x=1&y=%20"))
    }
  }

  test("directories are not listed by default") {
    withSite(directoryListing = false) { baseUrl =>
      assertEquals(rawRequest(baseUrl, "GET", "/docs/").status, StatusCode.NotFound.code)
      assertEquals(rawRequest(baseUrl, "GET", "/docs").status, StatusCode.NotFound.code)
      assertEquals(rawRequest(baseUrl, "GET", "/").status, StatusCode.NotFound.code)
    }
  }

  test("directory listing shows folders first, escapes names and hides dotfiles") {
    withSite(directoryListing = true) { baseUrl =>
      val res = rawRequest(baseUrl, "GET", "/docs/")
      assertEquals(res.status, StatusCode.Ok.code)
      assertEquals(res.headers.get("content-type"), Some("text/html; charset=utf-8"))
      assertEquals(res.headers.get("cache-control"), Some("no-cache"))
      val body = res.body
      assert(body.contains("<title>Index of /docs/</title>"), body)
      val parent = body.indexOf("""<a href="../">../</a>""")
      val guide = body.indexOf("""<a href="guide/">guide/</a>""")
      val a = body.indexOf("""<a href="a.txt">a.txt</a>""")
      val bc = body.indexOf("""<a href="b%20%26%20%3Cc%3E.txt">b &amp; &lt;c&gt;.txt</a>""")
      assert(parent >= 0 && parent < guide && guide < a && a < bc, body)
      assert(!body.contains(".secret"), body)
      assertEquals(rawRequest(baseUrl, "GET", "/docs/b%20%26%20%3Cc%3E.txt").body, "bc")
      assertEquals(rawRequest(baseUrl, "GET", "/docs").headers.get("location"), Some("./docs/"))
    }
  }

  test("directory listing at the root has no parent link, and an index.html still wins") {
    withSite(directoryListing = true) { baseUrl =>
      val root = rawRequest(baseUrl, "GET", "/")
      assertEquals(root.status, StatusCode.Ok.code)
      assert(!root.body.contains("../"), root.body)
      assert(root.body.contains("""<a href="empty/">empty/</a>"""), root.body)
      assertEquals(rawRequest(baseUrl, "GET", "/site/").body, "<p>site home</p>")
      val head = rawRequest(baseUrl, "HEAD", "/docs/")
      assertEquals(head.status, StatusCode.Ok.code)
      assertEquals(head.body, "")
    }
  }

  test("listHiddenFiles shows dotfiles in the listing") {
    withSite(directoryListing = true, listHiddenFiles = true) { baseUrl =>
      val body = rawRequest(baseUrl, "GET", "/docs/").body
      assert(body.contains("""<a href=".secret">.secret</a>"""), body)
    }
  }


  /** app.js with "BR" and "GZ" siblings (stand-ins for compressed bytes), and plain.txt without any. */
  private def withPrecompressed(check: (String, java.nio.file.Path) => Unit): Unit = {
    val root = Files.createTempDirectory("sharaf-precompressed-")
    val names = Seq("app.js", "app.js.br", "app.js.gz", "plain.txt")
    try {
      Files.write(root.resolve("app.js"), "console.log(1)".getBytes(UTF_8))
      Files.write(root.resolve("app.js.br"), "BR".getBytes(UTF_8))
      Files.write(root.resolve("app.js.gz"), "GZ".getBytes(UTF_8))
      Files.write(root.resolve("plain.txt"), "plain".getBytes(UTF_8))
      val handler = SharafHandler.files(root, precompressed = Seq("br", "gzip"))
      withHandler(SharafHandler.exceptions(handler))(base => check(base, root))
    } finally {
      names.foreach(name => Files.deleteIfExists(root.resolve(name)))
      Files.delete(root)
    }
  }

  private def get(baseUrl: String, path: String, headers: (String, String)*): HttpConnection.Response = {
    val address = java.net.URI.create(baseUrl)
    val connection = new HttpConnection(new java.net.InetSocketAddress(address.getHost, address.getPort))
    try connection.request("GET", path, headers = headers)
    finally connection.close()
  }

  test("precompressed siblings are served by Accept-Encoding quality") {
    withPrecompressed { (base, _) =>
      val br = get(base, "/app.js", "Accept-Encoding" -> "br;q=1, gzip;q=0.8")
      assertEquals(br.body, "BR")
      assertEquals(br.headers.get("content-encoding"), Some("br"))
      assertEquals(br.headers.get("content-type"), Some("text/javascript"))
      assertEquals(br.headers.get("content-length"), Some("2"))
      assertEquals(br.headers.get("vary"), Some("Accept-Encoding"))
      val gzip = get(base, "/app.js", "Accept-Encoding" -> "br;q=0.5, gzip")
      assertEquals((gzip.body, gzip.headers.get("content-encoding")), ("GZ", Some("gzip")))
      val identity = get(base, "/app.js")
      assertEquals((identity.body, identity.headers.get("content-encoding")), ("console.log(1)", None))
      assertEquals(identity.headers.get("vary"), Some("Accept-Encoding"))
      val refused = get(base, "/app.js", "Accept-Encoding" -> "br;q=0, gzip;q=0")
      assertEquals(refused.body, "console.log(1)")
    }
  }

  test("a missing sibling falls back to the next accepted coding, then to the file") {
    withPrecompressed { (base, root) =>
      Files.delete(root.resolve("app.js.br"))
      assertEquals(get(base, "/app.js", "Accept-Encoding" -> "br, gzip;q=0.5").body, "GZ")
      assertEquals(get(base, "/plain.txt", "Accept-Encoding" -> "br, gzip").body, "plain")
    }
  }

  test("a sibling older than the file is not served") {
    withPrecompressed { (base, root) =>
      val original = Files.getLastModifiedTime(root.resolve("app.js")).toMillis
      Files.setLastModifiedTime(root.resolve("app.js.br"), java.nio.file.attribute.FileTime.fromMillis(original - 60000))
      assertEquals(get(base, "/app.js", "Accept-Encoding" -> "br").body, "console.log(1)")
    }
  }

  test("a sibling that copied the file's mtime without its sub-second part is served") {
    withPrecompressed { (base, root) =>
      // gzip -k and brotli -k copy the mtime at a coarser precision than the file system keeps
      val original = Files.getLastModifiedTime(root.resolve("app.js")).toInstant
      val withNanos = original.truncatedTo(java.time.temporal.ChronoUnit.SECONDS).plusNanos(999_999_999)
      Files.setLastModifiedTime(root.resolve("app.js"), java.nio.file.attribute.FileTime.from(withNanos))
      val truncated = withNanos.truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
      Files.setLastModifiedTime(root.resolve("app.js.br"), java.nio.file.attribute.FileTime.from(truncated))
      assertEquals(get(base, "/app.js", "Accept-Encoding" -> "br").body, "BR")
    }
  }

  test("each representation has its own ETag, and ranges apply to the encoded bytes") {
    withPrecompressed { (base, _) =>
      val identityTag = get(base, "/app.js").headers("etag")
      val brTag = get(base, "/app.js", "Accept-Encoding" -> "br").headers("etag")
      assertNotEquals(brTag, identityTag)
      assert(!brTag.startsWith("W/"), brTag)
      val revalidated = get(base, "/app.js", "Accept-Encoding" -> "br", "If-None-Match" -> brTag)
      assertEquals(revalidated.status, StatusCode.NotModified.code)
      val partial = get(base, "/app.js", "Accept-Encoding" -> "br", "Range" -> "bytes=1-1")
      assertEquals((partial.status, partial.body), (StatusCode.PartialContent.code, "R"))
      assertEquals(partial.headers.get("content-range"), Some("bytes 1-1/2"))
    }
  }

  test("served files are shown inline, not downloaded as attachments") {
    withFiles { baseUrl =>
      val res = request.get(uri"$baseUrl/text_file.txt").send(httpBackend)
      assertEquals(res.header(HeaderNames.ContentDisposition), None)
    }
  }

  test("unknown precompressed codings are rejected") {
    intercept[IllegalArgumentException](
      FilesHandler(Files.createTempDirectory("sharaf-x-"), SharafHandler.DefaultNotFoundHandler, precompressed = Seq("x"))
    )
  }
}
