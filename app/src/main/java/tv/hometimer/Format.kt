package tv.hometimer

import android.content.Context

/** "1 h 20 min". Rounds up, so "1 min" shows until the last minute, which counts in seconds. */
fun formatTime(context: Context, ms: Long): String {
    if (ms < MINUTE_MS) return context.getString(R.string.seconds, ((ms + 999) / 1000).toInt())
    val total = ((ms + MINUTE_MS - 1) / MINUTE_MS).toInt()
    val h = total / 60
    val m = total % 60
    return when {
        h == 0 -> context.getString(R.string.minutes, m)
        m == 0 -> context.getString(R.string.hours, h)
        else -> context.getString(R.string.hours_minutes, h, m)
    }
}

fun formatLimit(context: Context, minutes: Int): String = when (minutes) {
    NO_LIMIT -> context.getString(R.string.no_limit)
    0 -> context.getString(R.string.no_tv)
    else -> formatTime(context, minutes * MINUTE_MS)
}
