package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RunningStateTest {
    private val now = 1_000_000_000L
    private fun acct(active: Boolean = true, resetAt: Long = 0L, limited: Boolean = false) =
        Account(id = 1, name = "A", email = "a@x.com", active = active, resetAt = resetAt, limited = limited)

    @Test fun noTimerIsReady() {
        val a = acct()
        assertTrue(a.isReady(now)); assertFalse(a.isRunning(now)); assertFalse(a.isCooling(now))
    }

    @Test fun timerAheadWithoutLimitIsRunning() {
        val a = acct(resetAt = now + 60_000L)
        assertTrue(a.isRunning(now)); assertFalse(a.isCooling(now)); assertFalse(a.isReady(now))
    }

    @Test fun timerAheadWithLimitIsCooling() {
        val a = acct(resetAt = now + 60_000L, limited = true)
        assertTrue(a.isCooling(now)); assertFalse(a.isRunning(now))
    }

    @Test fun finishedTimerIsReadyEvenIfLimited() {
        val a = acct(resetAt = now - 1L, limited = true)
        assertTrue(a.isReady(now)); assertFalse(a.isCooling(now)); assertFalse(a.isRunning(now))
    }

    @Test fun notInUseIsNeitherRunningNorCooling() {
        val a = acct(active = false, resetAt = now + 60_000L)
        assertFalse(a.isRunning(now)); assertFalse(a.isCooling(now))
        assertTrue(a.matchesStatus(StatusFilter.NOT_IN_USE, now))
    }

    @Test fun filterMatchesExactlyOneStatus() {
        val list = listOf(acct(), acct(resetAt = now + 1L), acct(resetAt = now + 1L, limited = true), acct(active = false))
        val states = listOf(StatusFilter.READY, StatusFilter.RUNNING, StatusFilter.COOLING, StatusFilter.NOT_IN_USE)
        list.forEach { a -> assertEquals(1, states.count { a.matchesStatus(it, now) }) }
    }
}
