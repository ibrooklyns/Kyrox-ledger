package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class BackdateTest {
    private val zone = ZoneId.of("UTC")
    private val now = LocalDateTime.of(2026, 12, 1, 14, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun offsetsAndChipResetPreviews() {
        listOf(0, 5, 15, 30, 60).forEach { minutes ->
            val start = startFromOffset(now, minutes)
            assertEquals(now - minutes * MINUTE_MS, start)
            assertEquals(windowEnd(now, 300) - minutes * MINUTE_MS, windowEnd(start, 300))
        }
    }

    @Test fun clockUsesMostRecentOccurrenceAcrossMidnight() {
        val afterMidnight = LocalDateTime.of(2026, 12, 2, 0, 20).atZone(zone).toInstant().toEpochMilli()
        val expected = LocalDateTime.of(2026, 12, 1, 23, 50).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expected, startFromClock(afterMidnight, 23, 50, zone))
    }

    @Test fun rejectsInvalidOrMoreThanTwelveHoursBack() {
        assertNull(startFromClock(now, 1, 0, zone))
        assertNull(startFromClock(now, 14, 1, zone))
        assertNull(startFromClock(now, 24, 0, zone))
    }
}
