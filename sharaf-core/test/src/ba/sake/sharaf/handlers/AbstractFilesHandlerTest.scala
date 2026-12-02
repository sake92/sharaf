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

}
