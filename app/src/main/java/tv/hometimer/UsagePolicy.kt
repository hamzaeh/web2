package tv.hometimer

import java.time.Duration
import java.time.LocalDateTime

const val MINUTE_MS = 60_000L
const val DAY_MINUTES = 24 * 60

/** Watching after midnight still belongs to the evening before, so it does not use up the next day. */
const val DAY_STARTS_AT_HOUR = 6L

/** The epoch day that watching at [now] counts for. */
fun usageDay(now: LocalDateTime): Long = now.minusHours(DAY_STARTS_AT_HOUR).toLocalDate().toEpochDay()

/** Bedtimes are minutes after the start of the day, so that 1 at night comes after 10 in the evening. */
const val DEFAULT_BEDTIME = (22 - 6) * 60
private const val EARLIEST_BEDTIME = (18 - 6) * 60

/** Time until the TV closes for the night, 0 from then until the next day starts, or null without a bedtime. */
fun untilBedtime(now: LocalDateTime, bedtime: Int): Long? {
    if (bedtime == NO_LIMIT) return null
    val dayStart = now.minusHours(DAY_STARTS_AT_HOUR).toLocalDate().atStartOfDay().plusHours(DAY_STARTS_AT_HOUR)
    return (bedtime * MINUTE_MS - Duration.between(dayStart, now).toMillis()).coerceAtLeast(0)
}

/** Steps a bedtime from 18:00 through the night, then to no bedtime. */
fun stepBedtime(current: Int, up: Boolean): Int = stepLimit(current, up).let {
    if (it == NO_LIMIT) it else it.coerceAtLeast(EARLIEST_BEDTIME)
}

/** Limit value meaning the day is not limited. */
const val NO_LIMIT = -1

/**
 * What has been used on [day] (an epoch day). [allowanceMs], when set, replaces that
 * day's normal limit: it is the total usage at which the TV locks. [nightAllowanceMs] is the same
 * for the time after bedtime, when nothing but a parent's PIN keeps the TV open.
 */
data class UsageState(
    val day: Long, val usedMs: Long = 0, val allowanceMs: Long? = null, val nightAllowanceMs: Long? = null,
) {

    /**
     * Moves to [today] with a clean count. A clock that goes backwards is ignored: many TV
     * boxes boot with a 1970 date until the network sets it, and that must not reset usage.
     */
    fun rollTo(today: Long): UsageState = if (today > day) UsageState(today) else this

    fun use(ms: Long): UsageState = copy(usedMs = usedMs + ms.coerceAtLeast(0))

    /** Total allowed for the day, or null for no limit. [limits] is minutes, Monday first. */
    fun allowed(limits: List<Int>): Long? {
        if (allowanceMs != null) return allowanceMs.takeIf { it != UNLIMITED }
        val minutes = limits[Math.floorMod(day + 3, 7L).toInt()] // epoch day 0 was a Thursday
        return if (minutes == NO_LIMIT) null else minutes * MINUTE_MS
    }

    /** Time left, never negative, or null for no limit. [untilBed] is explained at [untilBedtime]. */
    fun remaining(limits: List<Int>, untilBed: Long? = null): Long? {
        if (untilBed == 0L) return leftOf(nightAllowanceMs ?: 0)
        val left = allowed(limits)?.let(::leftOf)
        return if (left == null || untilBed == null) left ?: untilBed else minOf(left, untilBed)
    }

    private fun leftOf(total: Long): Long? = if (total == UNLIMITED) null else (total - usedMs).coerceAtLeast(0)

    /** Leaves exactly [minutes] from now, or no limit until the next day when null. Before bedtime, bedtime still comes. */
    fun grant(minutes: Int?, atNight: Boolean = false): UsageState {
        val total = if (minutes == null) UNLIMITED else usedMs + minutes * MINUTE_MS
        return if (atNight) copy(nightAllowanceMs = total) else copy(allowanceMs = total)
    }

    companion object {
        const val UNLIMITED = Long.MAX_VALUE
    }
}

/** Steps a limit through No TV, 15 min, 30 min … 23 h 45, No limit, stopping at both ends. */
fun stepLimit(current: Int, up: Boolean): Int {
    val value = if (current == NO_LIMIT) DAY_MINUTES else current
    val next = (value + if (up) 15 else -15).coerceIn(0, DAY_MINUTES)
    return if (next == DAY_MINUTES) NO_LIMIT else next
}
