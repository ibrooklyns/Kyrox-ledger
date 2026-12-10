package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A service with no timed window (window set to Off): a check-in keeps it RUNNING, counting up, until finished. */
class OpenRunTest {
    private val now = 1_000_000_000L
    private fun open(active: Boolean = true, undo: Long = 5L) =
        Account(id = 1, name = "G", email = "g@x.com", active = active, undoHistId = undo, openRun = true, lastCheckIn = now - 90 * 60_000L)

    @Test fun openRunIsRunningNotReady() {
        val a = open()
        assertTrue(a.isRunning(now)); assertFalse(a.isReady(now)); assertFalse(a.isCooling(now))
    }

    @Test fun openRunCanBeCancelledAndHandedOff() {
        val a = open()
        assertTrue(a.isCheckedIn(now))
        assertTrue(a.isWaiting(now))
    }

    @Test fun notInUseIsNeverRunning() {
        val a = open(active = false)
        assertFalse(a.isRunning(now)); assertFalse(a.isCheckedIn(now)); assertFalse(a.isWaiting(now))
        assertTrue(a.matchesStatus(StatusFilter.NOT_IN_USE, now))
    }

    @Test fun filterPutsOpenRunUnderRunningOnly() {
        val a = open()
        assertTrue(a.matchesStatus(StatusFilter.RUNNING, now))
        assertFalse(a.matchesStatus(StatusFilter.READY, now))
        assertFalse(a.matchesStatus(StatusFilter.COOLING, now))
    }

    @Test fun plainAccountIsUnchanged() {
        val a = Account(id = 2, name = "A", email = "a@x.com")
        assertTrue(a.isReady(now)); assertFalse(a.isWaiting(now)); assertFalse(a.isRunning(now))
    }

    @Test fun sortingKeepsOpenRunAfterReadyAndBeforeNothingLost() {
        val ready = Account(id = 2, name = "R", email = "r@x.com")
        val timed = Account(id = 3, name = "T", email = "t@x.com", resetAt = now + 60_000L)
        val run = open()
        val soon = applyFilter(listOf(run, timed, ready), ListFilter(), SortMode.SOONEST, now).map { it.id }
        assertEquals(listOf(2L, 3L, 1L), soon)
        assertEquals(3, applyFilter(listOf(run, timed, ready), ListFilter(), SortMode.DEFAULT, now).size)
    }

    @Test fun elapsedTextCountsUp() {
        assertEquals("0m", fmtElapsed(30_000L))
        assertEquals("45m", fmtElapsed(45 * 60_000L))
        assertEquals("2h 10m", fmtElapsed(130 * 60_000L))
        assertEquals("1d 3h", fmtElapsed((27 * 60) * 60_000L))
        assertEquals("0m", fmtElapsed(-5L))
    }

    @Test fun nowStatusTextShowsRunning() {
        assertEquals("Running · 1h 30m", nowStatusText(open(), now))
    }
}

/** Switching an account off and on must not lose a running cooldown. */
class NotInUseKeepsTimerTest {
    private val now = 1_000_000_000L
    private fun cooling() = Account(id = 1, name = "C", email = "c@x.com", resetAt = now + 90 * 60_000L, limited = true)

    @Test fun offHidesStatusButKeepsTimer() {
        val off = cooling().copy(active = false)
        assertFalse(off.isCooling(now)); assertFalse(off.isReady(now))
        assertEquals(now + 90 * 60_000L, off.resetAt)
        assertTrue(off.limited)
    }

    @Test fun backOnIsStillCoolingWhileTimerAhead() {
        val back = cooling().copy(active = false).copy(active = true)
        assertTrue(back.isCooling(now)); assertFalse(back.isReady(now))
    }

    @Test fun backOnAfterTimerEndedIsReady() {
        val later = now + 2 * 60 * 60_000L
        assertTrue(cooling().copy(active = false).copy(active = true).isReady(later))
    }
}

/** Editing the time of a window that was checked in on keeps "Undo check-in". */
class ManualTimerUndoTest {
    private val now = 1_000_000_000L
    private fun checkedIn() = Account(id = 1, name = "G", email = "g@x.com", resetAt = now + 60 * 60_000L, undoHistId = 9L, prevResetAt = 0L)

    @Test fun editingRunningWindowKeepsUndoAndRunning() {
        val u = checkedIn().withManualTimer(now + 70 * 60_000L, now)
        assertTrue(u.isRunning(now)); assertFalse(u.isCooling(now))
        assertTrue(u.isCheckedIn(now)); assertEquals(9L, u.undoHistId)
        assertEquals(now + 70 * 60_000L, u.resetAt)
    }

    @Test fun editingCoolingWindowKeepsUndoAndCooling() {
        val u = checkedIn().copy(limited = true).withManualTimer(now + 30 * 60_000L, now)
        assertTrue(u.isCooling(now)); assertEquals(9L, u.undoHistId)
    }

    @Test fun timerOnReadyAccountIsALimitWithNothingToUndo() {
        val ready = Account(id = 2, name = "R", email = "r@x.com", undoHistId = 4L)
        val u = ready.withManualTimer(now + 60_000L, now)
        assertTrue(u.isCooling(now)); assertEquals(0L, u.undoHistId)
    }
}
