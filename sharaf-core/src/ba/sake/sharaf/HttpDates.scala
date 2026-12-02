package ba.sake.sharaf

import java.time.{Instant, ZoneOffset, ZonedDateTime}
import java.time.format.{DateTimeFormatter, DateTimeParseException}

/** HTTP dates (RFC 9110, 5.6.7). */
private[sharaf] object HttpDates {
  private val Days = Array("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
  private val Months = Array("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

  /** Formats as IMF-fixdate, e.g. `Sun, 06 Nov 1994 08:49:37 GMT`. `DateTimeFormatter.RFC_1123_DATE_TIME` is not
    * enough: it writes single-digit days without the required leading zero. Names are spelled out rather than taken
    * from a locale, which Scala Native may not provide.
    */
  def format(instant: Instant): String = {
    val t = instant.atZone(ZoneOffset.UTC)
    f"${Days(t.getDayOfWeek.getValue - 1)}, ${t.getDayOfMonth}%02d ${Months(t.getMonthValue - 1)} ${t.getYear}%04d " +
      f"${t.getHour}%02d:${t.getMinute}%02d:${t.getSecond}%02d GMT"
  }

  /** Parses IMF-fixdate, also accepting the single-digit days older Sharaf versions sent. */
  def parse(value: String): Option[Instant] =
    try Some(ZonedDateTime.parse(value.trim, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant)
    catch { case _: DateTimeParseException => None }
}
