package ba.sake.sharaf.handlers

import ba.sake.sharaf.*

/** A [[CompressionHandler]] whose only encoder is gzip. */
final class GzipHandler(settings: GzipSettings, next: SharafHandler) extends SharafHandler {
  private val compression = CompressionHandler(settings.toCompressionSettings, next)

  override def handle(context: RequestContext): Response[?] = compression.handle(context)
}
