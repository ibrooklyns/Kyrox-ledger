package com.kyrox.ledger

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeldAlertTest {
    private val zone = ZoneId.of("UTC")
    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, 4, h, m, 0, 0, zone).toInstant().toEpochMilli()
    private fun acct(resetAt: Long, notify: Boolean = true) =
        Account(id = 1, name = "L", email = "l@x.com", resetAt = resetAt, notifyOn = notify)

    // Quiet hours 22:00 to 07:00.
    private fun held(a: Account, now: Long, on: Boolean = true) = heldAlertAt(a, now, on, 22 * 60, 7 * 60, zone)

    @Test fun readyInsideQuietHoursIsHeldUntilMorning() {
        val a = acct(at(23))
        assertEquals(ZonedDateTime.of(2026, 12, 5, 7, 0, 0, 0, zone).toInstant().toEpochMilli(), held(a, at(23, 30)))
    }

    @Test fun outsideQuietHoursNothingHeld() = assertEquals(0L, held(acct(at(14)), at(14, 30)))
    @Test fun quietHoursOffNothingHeld() = assertEquals(0L, held(acct(at(23)), at(23, 30), on = false))
    @Test fun alertsOffNothingHeld() = assertEquals(0L, held(acct(at(23), notify = false), at(23, 30)))
    @Test fun notReadyNothingHeld() = assertEquals(0L, held(acct(at(23)), at(22, 30)))

    @Test fun reenabledAccountDropsOldUndo() {
        val a = Account(id = 1, name = "T", email = "t@x.com", resetAt = 0L, undoHistId = 9L, prevTask = "old")
        val u = a.copy(active = true, resetAt = 0L, limited = false, openRun = false).withoutUndo()
        assertEquals(0L, u.undoHistId); assertTrue(u.prevTask.isEmpty())
    }
}
