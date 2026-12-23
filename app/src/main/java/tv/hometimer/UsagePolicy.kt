package tv.hometimer

import java.time.LocalDateTime

const val MINUTE_MS = 60_000L
const val DAY_MINUTES = 24 * 60

/** Watching after midnight still belongs to the evening before, so it does not use up the next day. */
const val DAY_STARTS_AT_HOUR = 6L

/** The epoch day that watching at [now] counts for. */
fun usageDay(now: LocalDateTime): Long = now.minusHours(DAY_STARTS_AT_HOUR).toLocalDate().toEpochDay()

/** Limit value meaning the day is not limited. */
const val NO_LIMIT = -1

/**
 * What has been used on [day] (an epoch day). [allowanceMs], when set, replaces that
 * day's normal limit: it is the total usage at which the TV locks.
 */
data class UsageState(val day: Long, val usedMs: Long = 0, val allowanceMs: Long? = null) {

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

    /** Time left, never negative, or null for no limit. */
    fun remaining(limits: List<Int>): Long? = allowed(limits)?.let { (it - usedMs).coerceAtLeast(0) }

    /** Leaves exactly [minutes] from now, or no limit today when null. */
    fun grant(minutes: Int?): UsageState =
        copy(allowanceMs = if (minutes == null) UNLIMITED else usedMs + minutes * MINUTE_MS)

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
