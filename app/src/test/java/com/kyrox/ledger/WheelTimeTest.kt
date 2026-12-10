package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

class WheelTimeTest {
    private val utc = ZoneOffset.UTC

    private fun ms(h: Int, m: Int, s: Int = 0): Long =
        ZonedDateTime.of(2026, 12, 1, h, m, s, 0, utc).toInstant().toEpochMilli()

    private fun check(hour: Int, minute: Int, now: Long, minutes: Int, tomorrow: Boolean) {
        val t = wheelTarget(hour, minute, now, utc)
        assertEquals("minutesAway for $hour:$minute", minutes, t.minutesAway)
        assertEquals("isTomorrow for $hour:$minute", tomorrow, t.isTomorrow)
        assertTrue(t.targetMs > now)
    }

    @Test fun targetsAtFourteenHundred() {
        val now = ms(14, 0)
        check(15, 40, now, 100, false)
        check(13, 0, now, 1380, true)
        check(14, 1, now, 1, false)
        check(14, 0, now, 1440, true) // exactly now counts as passed
    }

    @Test fun targetsWithSecondsPastTheMinute() {
        val now = ms(14, 0, 30)
        check(14, 1, now, 1, false)
        check(14, 0, now, 1440, true)
    }

    @Test fun targetsAcrossMidnight() {
        val now = ms(23, 50)
        check(0, 0, now, 10, true)
        check(23, 55, now, 5, false)
    }

    @Test fun targetMomentIsWholeMinute() {
        val t = wheelTarget(15, 40, ms(14, 0, 30), utc)
        assertEquals(ms(15, 40), t.targetMs)
        assertFalse(t.isTomorrow)
    }

    @Test fun fmtInHmFormats() {
        assertEquals("45m", fmtInHm(45))
        assertEquals("1h 40m", fmtInHm(100))
        assertEquals("1h 0m", fmtInHm(60))
        assertEquals("24h 0m", fmtInHm(1440))
    }

    @Test fun nearestIndexWrapsBothWays() {
        // hours loop of 24: current value 23 at index 2423, value 0 is one step forward
        assertEquals(2424, nearestIndex(2423, 0, 24))
        // current value 0 at index 2400, value 23 is one step back
        assertEquals(2399, nearestIndex(2400, 23, 24))
        // minutes loop of 60
        assertEquals(6000, nearestIndex(5999, 0, 60))
        assertEquals(5999, nearestIndex(6000, 59, 60))
    }

    @Test fun nearestIndexKeepsCurrentValue() {
        assertEquals(2405, nearestIndex(2405, 5, 24))
        assertEquals(6030, nearestIndex(6030, 30, 60))
    }

    @Test fun nearestIndexWithinBlock() {
        assertEquals(2410, nearestIndex(2405, 10, 24))
        assertEquals(2400, nearestIndex(2405, 0, 24))
    }
}
