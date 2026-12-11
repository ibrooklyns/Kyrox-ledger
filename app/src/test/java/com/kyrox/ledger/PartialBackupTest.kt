package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PartialBackupTest {
    private val pw = "partial-backup-test".toCharArray()
    private val account = Account(4L, "Test", "test@example.com", resetAt = 5000L, limited = true, lastTask = "Fix bug", taskTitle = "Fix bug", lastCheckIn = 900L, currentCheckInId = 7L)
    private val history = listOf(HistoryEntry(7L, 4L, 900L, "Fix bug"), HistoryEntry(8L, 4L, 950L, "a → b", kind = "RESET_CHANGED"))
    private val ratings = listOf(WindowRating(4L, 7L, 920L, lasted = 2, outcome = 3, speed = 1))

    private fun snapshot(parts: BackupParts) = LedgerSnapshot(
        accounts = listOf(account), history = history, groups = emptyList(), models = emptyList(), lastExpanded = null,
        projectsJson = "[]", ratings = ratings, parts = parts
    )

    private fun roundTrip(parts: BackupParts) = LedgerBackup.open(LedgerBackup.build(snapshot(parts), 1L, pw), pw)

    @Test fun accountsOnlyKeepsRatingsAndCoolingButNoHistory() {
        val d = roundTrip(BackupParts(accounts = true, history = false, projects = false))
        assertEquals(BackupParts(true, false, false), d.parts)
        assertEquals(1, d.accounts.size)
        assertEquals(5000L, d.accounts[0].account.resetAt)
        assertEquals(1, d.ratings.size)
        assertEquals(3, d.ratings[0].outcome)
        assertTrue(d.history.isEmpty())
        assertEquals(null, d.projectsJson)
    }

    @Test fun historyOnlyKeepsLogAndLastTaskButNoAccounts() {
        val d = roundTrip(BackupParts(accounts = false, history = true, projects = false))
        assertEquals(BackupParts(false, true, false), d.parts)
        assertTrue(d.accounts.isEmpty())
        assertTrue(d.ratings.isEmpty())
        assertEquals(listOf(null, "RESET_CHANGED"), d.history.map { it.kind })
        assertEquals("Fix bug", d.lastTasks.single().lastTask)
        assertEquals(7L, d.lastTasks.single().currentCheckInId)
    }

    @Test fun projectsOnlyHoldsJustProjects() {
        val d = roundTrip(BackupParts(accounts = false, history = false, projects = true))
        assertEquals(BackupParts(false, false, true), d.parts)
        assertEquals("[]", d.projectsJson)
        assertTrue(d.accounts.isEmpty() && d.history.isEmpty())
    }

    @Test fun allPartsRoundTrip() {
        val d = roundTrip(BackupParts())
        assertTrue(d.parts.all)
        assertEquals(1, d.accounts.size)
        assertEquals(2, d.history.size)
        assertEquals(1, d.ratings.size)
    }
}
