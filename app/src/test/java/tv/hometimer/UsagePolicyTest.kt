package tv.hometimer

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsagePolicyTest {
    private val monday = LocalDate.of(2026, 12, 21).toEpochDay()
    private val limits = listOf(60, 0, NO_LIMIT, 60, 60, 60, 180)

    @Test fun `each weekday uses its own limit`() {
        assertEquals(60 * MINUTE_MS, UsageState(monday).remaining(limits))
        assertEquals(0L, UsageState(monday + 1).remaining(limits))
        assertNull(UsageState(monday + 2).remaining(limits))
        assertEquals(180 * MINUTE_MS, UsageState(monday + 6).remaining(limits))
    }

    @Test fun `usage counts down and stops at zero`() {
        val used = UsageState(monday).use(50 * MINUTE_MS)
        assertEquals(10 * MINUTE_MS, used.remaining(limits))
        assertEquals(0L, used.use(20 * MINUTE_MS).remaining(limits))
    }

    @Test fun `granted time starts from now`() {
        val over = UsageState(monday).use(75 * MINUTE_MS)
        assertEquals(15 * MINUTE_MS, over.grant(15).remaining(limits))
        assertNull(over.grant(null).remaining(limits))
        assertEquals(0L, UsageState(monday).grant(0).remaining(limits))
    }

    @Test fun `the day starts at 6 in the morning`() {
        fun at(day: Int, hour: Int, minute: Int) = usageDay(LocalDateTime.of(2026, 12, day, hour, minute))
        assertEquals(monday, at(21, 6, 0))
        assertEquals(monday, at(21, 23, 59))
        assertEquals(monday, at(22, 1, 17))
        assertEquals(monday, at(22, 5, 59))
        assertEquals(monday + 1, at(22, 6, 0))
    }

    @Test fun `a new day resets usage and grants, a clock set back does not`() {
        val state = UsageState(monday).use(60 * MINUTE_MS).grant(5)
        assertEquals(state, state.rollTo(monday))
        assertEquals(state, state.rollTo(0))
        assertEquals(UsageState(monday + 1), state.rollTo(monday + 1))
    }

    @Test fun `bedtime closes the TV until 6 in the morning`() {
        fun until(day: Int, hour: Int, minute: Int) = untilBedtime(LocalDateTime.of(2026, 12, day, hour, minute), DEFAULT_BEDTIME)
        assertEquals(16 * 60 * MINUTE_MS, until(21, 6, 0))
        assertEquals(MINUTE_MS, until(21, 21, 59))
        for (closed in listOf(until(21, 22, 0), until(22, 0, 30), until(22, 5, 59))) assertEquals(0L, closed)
        assertNull(untilBedtime(LocalDateTime.of(2026, 12, 21, 23, 0), NO_LIMIT))
        assertEquals(30 * MINUTE_MS, untilBedtime(LocalDateTime.of(2026, 12, 22, 0, 30), 19 * 60))
    }

    @Test fun `bedtime comes even with time left or no limit`() {
        val free = UsageState(monday).use(5 * MINUTE_MS).grant(null)
        assertEquals(20 * MINUTE_MS, free.remaining(limits, 20 * MINUTE_MS))
        assertEquals(0L, free.remaining(limits, 0))
        assertEquals(0L, UsageState(monday).remaining(limits, 0))
        assertEquals(10 * MINUTE_MS, UsageState(monday).use(50 * MINUTE_MS).remaining(limits, 20 * MINUTE_MS))
        val night = UsageState(monday).use(70 * MINUTE_MS).grant(30, atNight = true)
        assertEquals(30 * MINUTE_MS, night.remaining(limits, 0))
        assertNull(night.grant(null, atNight = true).remaining(limits, 0))
        assertEquals(UsageState(monday + 1), night.rollTo(monday + 1))
    }

    @Test fun `bedtime steps from 18 00 to off`() {
        assertEquals(DEFAULT_BEDTIME + 15, stepBedtime(DEFAULT_BEDTIME, up = true))
        assertEquals(12 * 60, stepBedtime(12 * 60, up = false))
        assertEquals(NO_LIMIT, stepBedtime(DAY_MINUTES - 15, up = true))
    }

    @Test fun `limit steps stop at both ends`() {
        assertEquals(75, stepLimit(60, up = true))
        assertEquals(0, stepLimit(0, up = false))
        assertEquals(NO_LIMIT, stepLimit(DAY_MINUTES - 15, up = true))
        assertEquals(NO_LIMIT, stepLimit(NO_LIMIT, up = true))
        assertEquals(DAY_MINUTES - 15, stepLimit(NO_LIMIT, up = false))
    }
}
