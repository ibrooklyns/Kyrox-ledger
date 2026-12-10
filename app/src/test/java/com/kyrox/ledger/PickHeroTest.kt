package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Test

/** The Up next card's hero line: a short label and the idle headline, matching the reason text. */
class PickHeroTest {
    private val now = 100L * 24 * HOUR_MS
    private fun ago(hours: Long) = now - hours * HOUR_MS

    private fun account(id: Long, lastCheckIn: Long) = Account(
        id = id, name = "Account $id", email = "a$id@example.test",
        position = 0, active = true, resetAt = 0L, lastCheckIn = lastCheckIn
    )

    @Test fun neverUsedShowsNew() {
        val pick = pickNext(listOf(account(1, 0L)), now)!!
        assertEquals("Never used", pick.label)
        assertEquals("New", pick.idle)
        assertEquals("Never used", pick.reason)
    }

    @Test fun idleHeadlineMatchesReasonText() {
        val pick = pickNext(listOf(account(1, ago(22))), now)!!
        assertEquals("22 h", pick.idle)
        assertEquals("Ready", pick.label)
        assertEquals("Idle 22 h", pick.reason)
    }
}
