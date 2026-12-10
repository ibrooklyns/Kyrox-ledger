package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerAccountFilterTest {
    private val now = 1_800_000_000_000L
    private val accounts = listOf(
        Account(id = 1, name = "A", email = "a@example.test", provider = Provider.CLAUDE),
        Account(id = 2, name = "B", email = "b@example.test", provider = Provider.CLAUDE)
    )
    private val entries = listOf(
        HistoryEntry(1, 1, now - 3 * HOUR_MS, "one"),
        HistoryEntry(2, 2, now - 2 * HOUR_MS, "two"),
        HistoryEntry(3, 1, now - 1 * HOUR_MS, "three")
    )

    @Test fun accountFilterKeepsOnlyThatAccountOldestFirst() {
        val out = filterLedger(entries, accounts, LedgerFilter(accountId = 1L), now)
        assertEquals(listOf(1L, 3L), out.map { it.id })
    }

    @Test fun noAccountFilterKeepsEverything() {
        assertEquals(3, filterLedger(entries, accounts, LedgerFilter(), now).size)
    }

    @Test fun accountFilterCountsAsActive() {
        assertTrue(LedgerFilter(accountId = 1L).isActive)
        assertFalse(LedgerFilter().isActive)
    }
}
