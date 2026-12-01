package ba.sake.potateh

import java.io.OutputStream

/** Benchmark access to Potateh's package-private response writer, so a benchmark can measure what a keep-alive
  * connection does with a converted response: serialize the head into the connection's reused buffer, then write the
  * body with the selected framing. Each benchmark thread needs its own instance.
  */
final class PotatehWire {
  private val head = new internal.ResponseHeadWriter.HeadBuffer()

  def write(response: Response, method: String, output: OutputStream): Unit = {
    val plan = internal.ResponseHeadWriter.prepareInto(method, HttpVersion.Http11, response, false, head)
    head.writeTo(output)
    internal.ResponseHeadWriter.writeBody(output, response.body, plan.framing, deferFixedLengthFlush = !plan.closes)
  }
}
