package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoTaskStripTest {
    private val now = 1_000_000L

    private fun acct(
        id: Long = 1L,
        title: String = "",
        resetAt: Long = now + 60_000,
        undo: Long = 5L
    ) = Account(
        id = id, name = "A$id", email = "a$id@example.com",
        resetAt = resetAt, taskTitle = title, lastCheckIn = now - 1_000, undoHistId = undo
    )

    @Test fun checkedInWithoutTaskNeedsOne() {
        assertTrue(needsTask(acct(), now))
    }

    @Test fun taskTitleClearsIt() {
        assertFalse(needsTask(acct(title = "Fix bug"), now))
    }

    @Test fun runningAndCoolingAreToldApart() {
        assertTrue(runningNeedsTask(acct(), now))
        assertFalse(coolingNeedsTask(acct(), now))
        assertTrue(coolingNeedsTask(acct().copy(limited = true), now))
        assertFalse(runningNeedsTask(acct().copy(limited = true), now))
    }

    @Test fun dotsAreOnePerStateEarliestCheckInAtTheBottom() {
        fun a(id: Long, at: Long, cooling: Boolean) = acct(id).copy(lastCheckIn = at, limited = cooling)
        // Cooling checked in first, then running: bottom = cooling, top = running, however many accounts.
        assertEquals(
            listOf(NoTaskState.COOLING, NoTaskState.RUNNING),
            noTaskDotStates(listOf(a(1, 100, true), a(2, 200, false), a(3, 300, true), a(4, 400, false)), now)
        )
        // Running first: the order flips.
        assertEquals(
            listOf(NoTaskState.RUNNING, NoTaskState.COOLING),
            noTaskDotStates(listOf(a(1, 300, true), a(2, 100, false)), now)
        )
        // Same state only: a single dot. Nothing waiting: none.
        assertEquals(listOf(NoTaskState.COOLING), noTaskDotStates(listOf(a(1, 1, true), a(2, 2, true), a(3, 3, true)), now))
        assertEquals(emptyList<NoTaskState>(), noTaskDotStates(listOf(acct(1, title = "x")), now))
    }

    @Test fun readyAndNotInUseNeverNeedOne() {
        assertFalse(needsTask(acct(resetAt = now - 1), now))
        assertFalse(needsTask(acct().copy(active = false), now))
    }

    @Test fun endedWindowOrNoCheckInDoesNotCount() {
        assertFalse(needsTask(acct(resetAt = now - 1), now))
        assertFalse(needsTask(acct(undo = 0L), now))
    }

    @Test fun countsOnlyAccountsNeedingATask() {
        val list = listOf(acct(1), acct(2, title = "x"), acct(3), acct(4, resetAt = now - 1))
        assertEquals(2, countNeedingTask(list, now))
    }
}
