package ba.sake.sharaf

import java.time.{DateTimeException, Instant, LocalDateTime, ZoneOffset}

/** HTTP dates (RFC 9110, 5.6.7). Day and month names are spelled out rather than taken from a locale: on Scala Native,
  * scala-java-time's locale text lookup (used by `DateTimeFormatter.RFC_1123_DATE_TIME`) does not link.
  */
private[sharaf] object HttpDates {
  private val Days = Array("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
  private val Months = Array("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

  // IMF-fixdate, with the leading day name optional and single-digit days allowed, as RFC_1123_DATE_TIME accepts
  private val ImfFixdate =
    raw"(?:([A-Za-z]{3}), )?(\d{1,2}) ([A-Za-z]{3}) (\d{4}) (\d{2}):(\d{2}):(\d{2}) GMT".r

  /** Formats as IMF-fixdate, e.g. `Sun, 06 Nov 1994 08:49:37 GMT`. `DateTimeFormatter.RFC_1123_DATE_TIME` is not
    * enough: it writes single-digit days without the required leading zero.
    */
  def format(instant: Instant): String = {
    val t = instant.atZone(ZoneOffset.UTC)
    f"${Days(t.getDayOfWeek.getValue - 1)}, ${t.getDayOfMonth}%02d ${Months(t.getMonthValue - 1)} ${t.getYear}%04d " +
      f"${t.getHour}%02d:${t.getMinute}%02d:${t.getSecond}%02d GMT"
  }

  /** Parses IMF-fixdate, also accepting the single-digit days older Sharaf versions sent. A day name that does not
    * match the date is rejected.
    */
  def parse(value: String): Option[Instant] = value.trim match {
    case ImfFixdate(dayName, day, monthName, year, hour, minute, second) =>
      val month = Months.indexWhere(_.equalsIgnoreCase(monthName)) + 1
      if month == 0 then None
      else
        try {
          val dateTime = LocalDateTime.of(year.toInt, month, day.toInt, hour.toInt, minute.toInt, second.toInt)
          val dayMatches =
            dayName == null || Days(dateTime.getDayOfWeek.getValue - 1).equalsIgnoreCase(dayName)
          Option.when(dayMatches)(dateTime.toInstant(ZoneOffset.UTC))
        } catch { case _: DateTimeException => None }
    case _ => None
  }
}
