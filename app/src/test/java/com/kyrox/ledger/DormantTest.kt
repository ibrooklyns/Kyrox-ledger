package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class DormantTest {
    private val zone = ZoneId.of("UTC")
    private fun at(day: Int, hour: Int = 9) =
        ZonedDateTime.of(2026, 6, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()
    private fun account(active: Boolean = true, lastCheckIn: Long = at(1)) =
        Account(id = 1, name = "Test", email = "test@example.com", active = active, lastCheckIn = lastCheckIn)

    @Test fun exactThresholdDayCountsAsDormant() {
        assertEquals(14, idleDays(at(1), at(15)))
        assertTrue(isDormant(account(lastCheckIn = at(1)), at(15), 14))
    }

    @Test fun oneDayShortOfThresholdIsNotDormant() {
        assertEquals(13, idleDays(at(1), at(14)))
        assertFalse(isDormant(account(lastCheckIn = at(1)), at(14), 14))
    }

    @Test fun neverCheckedInIsNotDormant() {
        assertNull(idleDays(0L, at(30)))
        assertFalse(isDormant(account(lastCheckIn = 0L), at(30), 14))
    }

    @Test fun inactiveAccountIsNotDormant() {
        assertFalse(isDormant(account(active = false), at(30), 14))
    }

    @Test fun zeroThresholdMeansOff() {
        assertFalse(isDormant(account(), at(30), 0))
    }

    @Test fun partialDayDoesNotRoundUp() {
        assertEquals(12, idleDays(at(1), at(14, 8)))
    }

    @Test fun futureCheckInClampsToZeroIdleDays() {
        assertEquals(0, idleDays(at(2), at(1)))
    }

    @Test fun nextNineAmIsTodayIfBeforeNine() {
        assertEquals(at(1, 9), nextDormantAlertAt(at(1, 8), zone))
    }

    @Test fun nextNineAmIsTomorrowAtOrAfterNine() {
        assertEquals(at(2, 9), nextDormantAlertAt(at(1, 9), zone))
        assertEquals(at(2, 9), nextDormantAlertAt(at(1, 15), zone))
    }
}
