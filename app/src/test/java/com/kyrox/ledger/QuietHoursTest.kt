package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class QuietHoursTest {
    private val zone = ZoneId.of("UTC")
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        ZonedDateTime.of(2026, 6, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test fun outsideQuietHoursReturnsOriginalTime() {
        val reset = at(1, 15)
        assertEquals(reset, alertTime(reset, 22 * 60, 7 * 60, zone))
    }

    @Test fun insideQuietHoursDefersUntilEnd() {
        assertEquals(at(2, 7), alertTime(at(2, 3, 25), 22 * 60, 7 * 60, zone))
    }

    @Test fun quietRangeAcrossMidnightDefersToNextDayEnd() {
        assertEquals(at(2, 7), alertTime(at(1, 23, 10), 22 * 60, 7 * 60, zone))
    }

    @Test fun equalStartAndEndMeansNoQuietHours() {
        val reset = at(1, 23, 30)
        assertEquals(reset, alertTime(reset, 22 * 60, 22 * 60, zone))
    }

    @Test fun exactlyAtStartIsQuiet() {
        assertEquals(at(2, 7), alertTime(at(1, 22), 22 * 60, 7 * 60, zone))
    }

    @Test fun exactlyAtEndIsNotQuiet() {
        val reset = at(2, 7)
        assertEquals(reset, alertTime(reset, 22 * 60, 7 * 60, zone))
    }
}
