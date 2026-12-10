package com.kyrox.ledger

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UndoOnCoolingTest {
    private val now = 1_000_000_000L
    private fun acct(resetAt: Long, limited: Boolean) = Account(
        id = 1, name = "M", email = "m@x.com", resetAt = resetAt, limited = limited, undoHistId = 9L
    )

    @Test fun runningCheckInCanBeUndone() = assertTrue(acct(now + 60_000L, false).canUndoCheckIn(now))

    @Test fun coolingCheckInCannotBeUndone() = assertFalse(acct(now + 60_000L, true).canUndoCheckIn(now))

    @Test fun unmarkingTheLimitBringsUndoBack() {
        val unmarked = acct(now + 60_000L, true).copy(limited = false)
        assertTrue(unmarked.isRunning(now)); assertTrue(unmarked.canUndoCheckIn(now))
    }

    @Test fun handedOffSourceCannotBeUndone() {
        val u = acct(now + 60_000L, false).afterHandoffAway(now + 3_600_000L, now)
        assertTrue(u.isCooling(now)); assertFalse(u.canUndoCheckIn(now))
    }
}
