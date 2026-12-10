package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerActivityLogTest {
    private fun row(kind: String?) = HistoryEntry(1, 4, 1000, "event", kind = kind)

    @Test fun checkInFilterOnlyIncludesLegacyAndCheckInKinds() {
        assertTrue(row(null).matchesLedgerHistoryFilter(LedgerHistoryFilter.CHECK_INS))
        assertTrue(row("CHECK_IN").matchesLedgerHistoryFilter(LedgerHistoryFilter.CHECK_INS))
        listOf("LIMIT_HIT", "RESET_CHANGED", "WINDOW_CHANGED", "TASK_EDITED", "PLAN_CHANGED",
            "ACCOUNT_ADDED", "ACCOUNT_DELETED", "STATUS_CHANGED", "UNDO").forEach {
            assertFalse("$it must not be treated as a check-in", row(it).matchesLedgerHistoryFilter(LedgerHistoryFilter.CHECK_INS))
        }
    }

    @Test fun filtersSeparateLimitAndChanges() {
        assertTrue(row("LIMIT_HIT").matchesLedgerHistoryFilter(LedgerHistoryFilter.HIT_LIMIT))
        assertFalse(row("RESET_CHANGED").matchesLedgerHistoryFilter(LedgerHistoryFilter.HIT_LIMIT))
        assertTrue(row("RESET_CHANGED").matchesLedgerHistoryFilter(LedgerHistoryFilter.CHANGES))
        assertFalse(row("CHECK_IN").matchesLedgerHistoryFilter(LedgerHistoryFilter.CHANGES))
    }

    @Test fun allFilterKeepsEveryKind() {
        listOf(null, "CHECK_IN", "LIMIT_HIT", "RESET_CHANGED", "WINDOW_CHANGED", "TASK_EDITED",
            "PLAN_CHANGED", "ACCOUNT_ADDED", "ACCOUNT_DELETED", "STATUS_CHANGED", "UNDO").forEach {
            assertTrue(row(it).matchesLedgerHistoryFilter(LedgerHistoryFilter.ALL))
        }
    }

    @Test fun activityKindsRoundTripThroughBackupJson() {
        val kinds = listOf("LIMIT_HIT", "RESET_CHANGED", "WINDOW_CHANGED", "TASK_EDITED", "PLAN_CHANGED",
            "ACCOUNT_ADDED", "ACCOUNT_DELETED", "STATUS_CHANGED", "UNDO")
        val history = kinds.mapIndexed { index, kind ->
            HistoryEntry(index + 1L, 4L, 1000L + index, "before → after", kind = kind)
        }
        val snapshot = LedgerSnapshot(
            accounts = listOf(Account(4L, "Test", "test@example.com")),
            history = history, groups = emptyList(), models = emptyList(), lastExpanded = null
        )
        val password = "activity-log-test".toCharArray()
        val encrypted = LedgerBackup.build(snapshot, 1234L, password)
        val restored = LedgerBackup.open(encrypted, password)
        assertEquals(kinds, restored.history.mapNotNull { it.kind })
        assertEquals(history.map { it.task }, restored.history.map { it.task })
    }
}
