package app.seerrtv.data

import java.text.DateFormat
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val Utc = TimeZone.getTimeZone("UTC")

/** The day a [date] such as "2025-03-04" stands for, in the viewer's own way of writing dates, or null if it is no date. */
fun dayText(date: String?, locale: Locale = Locale.getDefault()): String? {
    val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false; timeZone = Utc }
    val day: Date = try {
        iso.parse(date.orEmpty())
    } catch (_: ParseException) {
        null
    } ?: return null
    return DateFormat.getDateInstance(DateFormat.MEDIUM, locale).apply { timeZone = Utc }.format(day)
}

/** When an episode airs or aired. [today] is written the same way as [date], which makes them easy to compare. */
fun airText(date: String?, today: String, locale: Locale = Locale.getDefault()): String {
    val day = dayText(date, locale) ?: return "No date yet"
    return if (date!! > today) "Airs $day" else day
}
