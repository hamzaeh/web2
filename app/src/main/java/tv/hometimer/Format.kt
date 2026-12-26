package tv.hometimer

import android.content.Context
import android.text.format.DateFormat
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle

// Numbers go into texts as strings: formatted as numbers, Arabic would turn 123 into ١٢٣.

/** "1 h 20 min". Rounds up, so "1 min" shows until the last minute, which counts in seconds. */
fun formatTime(context: Context, ms: Long): String {
    if (ms < MINUTE_MS) return context.getString(R.string.seconds, ((ms + 999) / 1000).toString())
    val total = ((ms + MINUTE_MS - 1) / MINUTE_MS).toInt()
    val h = total / 60
    val m = total % 60
    return when {
        h == 0 -> context.getString(R.string.minutes, "$m")
        m == 0 -> context.getString(R.string.hours, "$h")
        else -> context.getString(R.string.hours_minutes, "$h", "$m")
    }
}

/** The time of day in the TV's own 12- or 24-hour style. */
fun formatClock(context: Context, time: LocalTime = LocalTime.now()): String {
    val pattern = if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm a"
    return time.format(DateTimeFormatter.ofPattern(pattern, context.resources.configuration.locales[0])
        .withDecimalStyle(DecimalStyle.STANDARD))
}

fun formatBedtime(context: Context, minutes: Int): String =
    if (minutes == NO_LIMIT) context.getString(R.string.no_bedtime)
    else formatClock(context, LocalTime.of(DAY_STARTS_AT_HOUR.toInt(), 0).plusMinutes(minutes.toLong()))

fun formatLimit(context: Context, minutes: Int): String = when (minutes) {
    NO_LIMIT -> context.getString(R.string.no_limit)
    0 -> context.getString(R.string.no_tv)
    else -> formatTime(context, minutes * MINUTE_MS)
}
