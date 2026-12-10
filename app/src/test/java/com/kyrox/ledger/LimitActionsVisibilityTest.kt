package com.kyrox.ledger

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Limit hit / Hand off row is shown only while a window is open; a Ready card has no such row. */
class LimitActionsVisibilityTest {
    private val now = 1_000_000_000L
    private fun acct(active: Boolean = true, resetAt: Long = 0L, limited: Boolean = false, openRun: Boolean = false) =
        Account(id = 1, name = "A", email = "a@x.com", active = active, resetAt = resetAt, limited = limited, openRun = openRun)

    @Test fun readyHidesTheRow() = assertFalse(acct().showsLimitActions(now))

    @Test fun expiredTimerHidesTheRow() {
        assertFalse(acct(resetAt = now - 1L).showsLimitActions(now))
        assertFalse(acct(resetAt = now - 1L, limited = true).showsLimitActions(now))
    }

    @Test fun runningShowsTheRow() = assertTrue(acct(resetAt = now + 60_000L).showsLimitActions(now))

    @Test fun coolingShowsTheRow() = assertTrue(acct(resetAt = now + 60_000L, limited = true).showsLimitActions(now))

    @Test fun runWithNoTimerShowsTheRow() = assertTrue(acct(openRun = true).showsLimitActions(now))

    @Test fun notInUseHidesTheRow() = assertFalse(acct(active = false, resetAt = now + 60_000L).showsLimitActions(now))
}
