package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HistoryViaTest {
    private fun e(via: String?, kind: String? = "CHECK_IN") = HistoryEntry(1, 1, 0L, "t", null, kind, false, via)

    @Test fun upNext() = assertEquals("Up next", e(HistoryVia.UP_NEXT).viaTag()?.label)

    @Test fun swipesArePluralised() {
        assertEquals("Up next \u00B7 after 2 swipes", e(HistoryVia.swiped(2)).viaTag()?.label)
        assertEquals("Up next \u00B7 after 1 swipe", e(HistoryVia.swiped(1)).viaTag()?.label)
    }

    @Test fun otherWays() {
        assertEquals("Expanded card", e(HistoryVia.CARD).viaTag()?.label)
        assertEquals("Passed on", e(HistoryVia.PASSED).viaTag()?.label)
        assertEquals(ViaTone.PASSED, e(HistoryVia.PASSED).viaTag()?.tone)
    }

    @Test fun unknownAndNonCheckInRowsHaveNoTag() {
        assertNull(e(null).viaTag())
        assertNull(e("SOMETHING_NEW").viaTag())
        assertNull(e(HistoryVia.UP_NEXT, kind = "THREAD_CONTINUE").viaTag())
    }
}
