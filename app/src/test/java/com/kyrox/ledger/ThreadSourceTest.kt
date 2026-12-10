package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Test

class ThreadSourceTest {
    @Test fun labelsAreShortAndOlderPlansHaveNone() {
        assertEquals("from check-in", threadSourceLabel(ThreadSource.CHECK_IN))
        assertEquals("made by you", threadSourceLabel(ThreadSource.MANUAL))
        assertEquals("", threadSourceLabel(""))
    }

    @Test fun newPlansDefaultToUnknownSource() {
        assertEquals("", WorkThread(1, "Plan", createdAt = 0, updatedAt = 0).source)
    }
}
