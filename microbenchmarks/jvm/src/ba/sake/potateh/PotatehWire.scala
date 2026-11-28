package ba.sake.potateh

import java.io.OutputStream

/** Benchmark access to Potateh's package-private response writer, so a benchmark can measure what a connection does
  * with a converted response: prepare the head, then write the body with the selected framing.
  */
object PotatehWire {
  def write(response: Response, method: String, output: OutputStream): Unit = {
    val prepared = internal.ResponseHeadWriter.prepare(method, "HTTP/1.1", response, close = false)
    output.write(prepared.bytes)
    internal.ResponseHeadWriter.writeBody(output, response.body, prepared.framing)
  }
}
