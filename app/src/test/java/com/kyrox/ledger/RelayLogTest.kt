package com.kyrox.ledger

import org.junit.Assert.*
import org.junit.Test

class RelayLogTest {
    @Test fun relayPromptCopyCreatesQuietRelayedLogRow() {
        val entry = HistoryEntry(1, 2, 3, "Project", threadId = 4, kind = "THREAD_RELAY")
        assertEquals("Relay prompt copied", ledgerEntryText(entry))
        assertEquals("Relayed", entry.viaTag()?.label)
        assertFalse(entry.isCheckIn)
    }
}
