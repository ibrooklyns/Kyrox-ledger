package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Test

class NavAutoHideTest {
    private val travel = 100f

    @Test fun scrollingDownHidesInProportion() {
        // Content moves up by 25px: a quarter of the way hidden.
        assertEquals(0.25f, navHideStep(0f, -25f, travel), 0.0001f)
    }

    @Test fun scrollingUpShowsInProportion() {
        assertEquals(0.5f, navHideStep(0.75f, 25f, travel), 0.0001f)
    }

    @Test fun neverLeavesZeroToOne() {
        assertEquals(1f, navHideStep(0.9f, -500f, travel), 0f)
        assertEquals(0f, navHideStep(0.1f, 500f, travel), 0f)
    }

    @Test fun zeroTravelChangesNothing() {
        assertEquals(0.4f, navHideStep(0.4f, -50f, 0f), 0f)
    }

    @Test fun settlesToNearestEnd() {
        assertEquals(0f, navHideSettle(0.5f), 0f)
        assertEquals(0f, navHideSettle(0.2f), 0f)
        assertEquals(1f, navHideSettle(0.51f), 0f)
        assertEquals(1f, navHideSettle(1f), 0f)
    }
}
