package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ResetTimeParserTest {
    private val zone = ZoneId.of("UTC")
    private val now = LocalDateTime.of(2026, 12, 1, 14, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun clockAndDurationCases() {
        val cases = listOf(
            "3:40pm" to "2026-12-01T15:40",
            "3:40 PM" to "2026-12-01T15:40",
            "15:40" to "2026-12-01T15:40",
            "1pm" to "2026-12-02T13:00",
            "9am" to "2026-12-02T09:00",
            "tomorrow 9am" to "2026-12-02T09:00",
            "9am tomorrow" to "2026-12-02T09:00",
            "today 3pm" to "2026-12-01T15:00",
            "12am" to "2026-12-02T00:00",
            "12pm" to "2026-12-02T12:00",
            "4h" to "2026-12-01T18:00",
            "in 90 min" to "2026-12-01T15:30",
            "1h30m" to "2026-12-01T15:30",
            "2 hours 5 minutes" to "2026-12-01T16:05"
        )
        cases.forEach { (input, expected) ->
            val actual = parseResetTime(input, now, zone)
            assertEquals(input, LocalDateTime.parse(expected).atZone(zone).toInstant().toEpochMilli(), actual?.resetAt)
        }
    }

    @Test fun durationRoundsUpAndCrossesMidnight() {
        val withSeconds = LocalDateTime.of(2026, 12, 1, 14, 0, 30).atZone(zone).toInstant().toEpochMilli()
        assertEquals(LocalDateTime.of(2026, 12, 1, 18, 13, 0).atZone(zone).toInstant().toEpochMilli(),
            parseResetTime("4h 12m", withSeconds, zone)!!.resetAt)
        val late = LocalDateTime.of(2026, 12, 1, 22, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(LocalDateTime.of(2026, 12, 2, 2, 0).atZone(zone).toInstant().toEpochMilli(),
            parseResetTime("4h", late, zone)!!.resetAt)
        val midnight = LocalDateTime.of(2026, 12, 1, 23, 50).atZone(zone).toInstant().toEpochMilli()
        assertEquals(LocalDateTime.of(2026, 12, 2, 0, 10).atZone(zone).toInstant().toEpochMilli(),
            parseResetTime("12:10am", midnight, zone)!!.resetAt)
    }

    @Test fun durationLimitIsSevenDays() {
        assertEquals(now + 7L * 24L * 60L * 60L * 1000L, parseResetTime("168h", now, zone)?.resetAt)
        assertNull(parseResetTime("168h 1m", now, zone))
    }

    @Test fun invalidInputsAreRejected() {
        listOf("", "abc", "13pm", "25:00", "3:60pm", "15", "0h", "8d", "tomorrow in 2h", "today 1pm")
            .forEach { assertNull(it, parseResetTime(it, now, zone)) }
    }

    @Test fun describesLocalDayAndTime() {
        val parsed = parseResetTime("3:40pm", now, zone)!!
        assertEquals("Resets today at 15:40", describeReset(parsed, now, zone))
    }
}
