package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset

class WheelDateTest {
    private val utc = ZoneOffset.UTC

    @Test fun monthLengths() {
        assertEquals(31, daysInMonth(2026, 1))
        assertEquals(30, daysInMonth(2026, 4))
        assertEquals(28, daysInMonth(2026, 2))
        assertEquals(31, daysInMonth(2026, 12))
    }

    @Test fun leapYears() {
        assertEquals(29, daysInMonth(2024, 2))
        assertEquals(29, daysInMonth(2000, 2))
        assertEquals(28, daysInMonth(2100, 2)) // divisible by 100, not by 400
        assertEquals(28, daysInMonth(2025, 2))
    }

    @Test fun clampsInvalidDays() {
        assertEquals(28, clampDay(2026, 2, 30))
        assertEquals(29, clampDay(2024, 2, 31))
        assertEquals(30, clampDay(2026, 4, 31))
        assertEquals(31, clampDay(2026, 12, 31))
        assertEquals(1, clampDay(2026, 5, 0))
        assertEquals(15, clampDay(2026, 5, 15))
    }

    @Test fun roundTripKeepsTheDate() {
        for (zone in listOf(utc, ZoneId.of("America/New_York"), ZoneId.of("Pacific/Kiritimati"), ZoneId.of("Pacific/Pago_Pago"))) {
            val ms = dateToMillis(2026, 12, 7, zone)
            assertEquals(WheelYmd(2026, 12, 7), millisToYmd(ms, zone))
            assertEquals(0L, ms % 60_000L) // seconds and millis zero
        }
    }

    @Test fun storedAtNoonLocal() {
        val ms = dateToMillis(2026, 12, 7, utc)
        assertEquals(java.time.Instant.parse("2026-12-07T12:00:00Z").toEpochMilli(), ms)
    }

    @Test fun dstEdgeDaysStayOnTheirDate() {
        val ny = ZoneId.of("America/New_York")
        assertEquals(WheelYmd(2026, 3, 8), millisToYmd(dateToMillis(2026, 3, 8, ny), ny))   // spring forward
        assertEquals(WheelYmd(2026, 11, 1), millisToYmd(dateToMillis(2026, 11, 1, ny), ny)) // fall back
    }

    @Test fun invalidInputIsClampedNotThrown() {
        assertEquals(WheelYmd(2026, 2, 28), millisToYmd(dateToMillis(2026, 2, 30, utc), utc))
    }
}
