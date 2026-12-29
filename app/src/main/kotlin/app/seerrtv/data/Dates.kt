package app.seerrtv.data

import java.text.DateFormat
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val Utc = TimeZone.getTimeZone("UTC")

private fun dayOf(date: String?): Date? = try {
    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false; timeZone = Utc }.parse(date.orEmpty())
} catch (_: ParseException) {
    null
}

/** The number of days between two dates, or null when one of them is no date. */
fun daysApart(one: String?, other: String?): Long? {
    val a = dayOf(one) ?: return null
    val b = dayOf(other) ?: return null
    return kotlin.math.abs(a.time - b.time) / 86_400_000L
}

/** A length such as "1 h 52 min". */
fun lengthText(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

/** The day a [date] such as "2025-03-04" stands for, in the viewer's own way of writing dates, or null if it is no date. */
fun dayText(date: String?, locale: Locale = Locale.getDefault()): String? {
    val day = dayOf(date) ?: return null
    return DateFormat.getDateInstance(DateFormat.MEDIUM, locale).apply { timeZone = Utc }.format(day)
}

/** When an episode airs or aired. [today] is written the same way as [date], which makes them easy to compare. */
fun airText(date: String?, today: String, locale: Locale = Locale.getDefault()): String {
    val day = dayText(date, locale) ?: return "No date yet"
    return if (date!! > today) "Airs $day" else day
}
