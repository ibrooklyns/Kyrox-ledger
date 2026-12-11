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
}
