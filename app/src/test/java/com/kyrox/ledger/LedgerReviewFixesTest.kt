package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerReviewFixesTest {
    private fun e(kind: String?, task: String = "T") = HistoryEntry(1, 1, 0L, task, kind = kind)

    @Test fun onlyRealCheckInsCount() {
        assertTrue(e(null).isCheckIn)
        assertTrue(e("CHECK_IN").isCheckIn)
        assertFalse(e("THREAD_CONTINUE").isCheckIn)
        assertFalse(e("THREAD_HANDOFF").isCheckIn)
    }

    @Test fun logTextDescribesChoices() {
        assertEquals("Checked in", ledgerEntryText(e(null, "")))
        assertEquals("Fix parser", ledgerEntryText(e("CHECK_IN", "Fix parser")))
        assertEquals("Continued: Fix parser", ledgerEntryText(e("THREAD_CONTINUE", "Fix parser")))
        assertEquals("Handoff chosen: Fix parser", ledgerEntryText(e("THREAD_HANDOFF", "Fix parser")))
    }

    @Test fun dueBoostNeverDropsAsDeadlineGetsCloser() {
        val now = 1_000_000_000L
        var last = -1
        for (hoursAhead in listOf(-5L, 0L, 23L, 24L, 48L, 71L, 72L, 73L, 200L).reversed()) {
            val b = dueBoost(now + hoursAhead * HOUR_MS, now)
            assertTrue("boost must not decrease as the deadline approaches", b >= last)
            last = b
        }
        assertEquals(10, dueBoost(now + 3 * DAY_MS, now))
    }

    @Test fun priorityLabels() {
        assertEquals("Low", priorityLabel(1))
        assertEquals("Normal", priorityLabel(2))
        assertEquals("High", priorityLabel(3))
    }
}
