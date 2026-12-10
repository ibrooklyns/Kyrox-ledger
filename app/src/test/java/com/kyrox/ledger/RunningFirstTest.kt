package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RunningFirstTest {
    private val now = 1_000_000_000L
    private fun acct(
        id: Long, checkIn: Long = 0L, resetAt: Long = 0L, limited: Boolean = false,
        active: Boolean = true, openRun: Boolean = false, position: Int = 0
    ) = Account(
        id = id, name = "A$id", email = "a$id@x.com", active = active, resetAt = resetAt,
        limited = limited, lastCheckIn = checkIn, openRun = openRun, position = position
    )

    @Test fun newestStartComesFirst() {
        val list = listOf(
            acct(1, checkIn = now - 5 * 3_600_000L, resetAt = now + 1),
            acct(2, checkIn = now - 60_000L, resetAt = now + 1),
            acct(3, checkIn = now - 3_600_000L, resetAt = now + 1)
        )
        assertEquals(listOf(2L, 3L, 1L), runningByStart(list, now).map { it.id })
    }

    @Test fun onlyRunningAccountsAreKept() {
        val list = listOf(
            acct(1),                                              // ready
            acct(2, resetAt = now + 1, limited = true),           // cooling
            acct(3, active = false, resetAt = now + 1),           // not in use
            acct(4, checkIn = now - 1, resetAt = now + 1)         // running
        )
        assertEquals(listOf(4L), runningByStart(list, now).map { it.id })
    }

    @Test fun openRunCountsAsRunning() {
        val list = listOf(acct(1, checkIn = now - 10, openRun = true))
        assertTrue(runningByStart(list, now).isNotEmpty())
    }

    @Test fun sameStartKeepsMyOrderThenId() {
        val t = now - 1000L
        val list = listOf(
            acct(5, checkIn = t, resetAt = now + 1, position = 2),
            acct(7, checkIn = t, resetAt = now + 1, position = 1),
            acct(6, checkIn = t, resetAt = now + 1, position = 1)
        )
        assertEquals(listOf(6L, 7L, 5L), runningByStart(list, now).map { it.id })
    }

    @Test fun nothingRunningGivesEmptyList() {
        assertTrue(runningByStart(listOf(acct(1), acct(2, active = false)), now).isEmpty())
    }
}
