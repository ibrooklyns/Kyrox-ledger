package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StaleUndoTest {
    private val now = 1_000_000_000L
    private fun checkedIn(resetAt: Long, limited: Boolean = false) = Account(
        id = 1, name = "C", email = "c@x.com", resetAt = resetAt, limited = limited,
        undoHistId = 9L, prevResetAt = 123L, prevTask = "old", prevCheckIn = 55L, prevLimited = true
    )

    @Test fun handoffFromOpenWindowKeepsUndo() {
        val u = checkedIn(now + 60_000L).afterHandoffAway(now + 3_600_000L, now)
        assertTrue(u.isCooling(now)); assertTrue(u.isCheckedIn(now)); assertEquals(9L, u.undoHistId)
    }

    @Test fun handoffFromCoolingWindowKeepsUndo() {
        val u = checkedIn(now + 60_000L, limited = true).afterHandoffAway(now + 3_600_000L, now)
        assertEquals(9L, u.undoHistId)
    }

    @Test fun handoffAfterWindowEndedDropsOldUndo() {
        val u = checkedIn(now - 60_000L).afterHandoffAway(now + 3_600_000L, now)
        assertTrue(u.isCooling(now)); assertFalse(u.isCheckedIn(now))
        assertEquals(0L, u.undoHistId); assertEquals("", u.prevTask); assertEquals(0L, u.prevCheckIn)
    }

    @Test fun withoutUndoClearsTheWholeSnapshot() {
        val u = checkedIn(now + 60_000L).withoutUndo()
        assertEquals(0L, u.undoHistId); assertEquals(0L, u.prevResetAt)
        assertEquals("", u.prevTask); assertFalse(u.prevLimited)
        assertEquals(now + 60_000L, u.resetAt)
    }
}
