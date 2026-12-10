package com.kyrox.ledger

import org.junit.Assert.*
import org.junit.Test

class CoverageTest {
    private val now = 1_000_000L
    private fun account(id: Long, reset: Long, active: Boolean = true) =
        Account(id = id, name = "A$id", email = "a$id@example.com", active = active, resetAt = reset)

    @Test fun readyForecastCases() {
        assertNull(nextReadyAt(emptyList(), now))
        assertNull(waitUntilReady(emptyList(), now))
        val waiting = listOf(account(1, now + 30_000))
        assertNull(pickNext(waiting, now))
        assertEquals(now + 30_000, nextReadyAt(waiting, now))
        assertEquals(30_000L, waitUntilReady(waiting, now))
        assertEquals(0L, waitUntilReady(listOf(account(1, now)), now))
        assertNull(nextReadyAt(listOf(account(1, now + 1, active = false)), now))
        assertNull(waitUntilReady(listOf(account(1, now + 1, active = false)), now))
        assertNull(pickNext(listOf(account(1, now, active = false)), now))
    }
}
