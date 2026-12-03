package ba.sake.sharaf.handlers

import java.util.Locale

/** Content-coding negotiation from `Accept-Encoding` (RFC 9110, 12.5.3). */
private[sharaf] object AcceptEncoding {

  /** The index of the accepted coding in `codings` with the highest quality, or -1 when none is acceptable.
    *
    * Ties go to the coding listed first. A coding the request does not name gets the quality of `*`, or is not
    * acceptable when `*` is absent too. Codings are compared ignoring case.
    */
  def select(values: Option[Seq[String]], codings: IndexedSeq[String]): Int = {
    // -1 marks a coding the request does not name.
    val qualities = Array.fill(codings.length)(-1.0)
    var wildcardQuality = -1.0
    values.foreach { headerValues =>
      headerValues.foreach { value =>
        value.split(',').foreach { token =>
          val parts = token.split(';').map(_.trim)
          val coding = parts.headOption.getOrElse("")
          val qualityParameter = parts.iterator
            .drop(1)
            .find(_.toLowerCase(Locale.ROOT).startsWith("q="))
          val quality = qualityParameter match {
            case None => 1.0
            case Some(parameter) =>
              parameter
                .drop(2)
                .toDoubleOption
                .map(q => q.max(0.0).min(1.0))
                .getOrElse(0.0)
          }
          if coding == "*" then wildcardQuality = quality
          else {
            var i = 0
            while i < codings.length do {
              if codings(i).equalsIgnoreCase(coding) then qualities(i) = quality
              i += 1
            }
          }
        }
      }
    }
    var selected = -1
    var selectedQuality = 0.0
    var i = 0
    while i < codings.length do {
      val quality = if qualities(i) >= 0.0 then qualities(i) else wildcardQuality
      if quality > selectedQuality then {
        selected = i
        selectedQuality = quality
      }
      i += 1
    }
    selected
  }
}
