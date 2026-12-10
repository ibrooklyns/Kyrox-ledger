package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockTest {
    @Test fun neverLeftMeansNothingToLock() {
        assertFalse(lockDue(backgroundedAt = 0L, now = 10_000_000L, delayMs = 0L))
    }

    @Test fun instantLocksOnAnyReturn() {
        assertTrue(lockDue(backgroundedAt = 5_000L, now = 5_000L, delayMs = 0L))
        assertTrue(lockDue(backgroundedAt = 5_000L, now = 5_400L, delayMs = 0L))
    }

    @Test fun staysOpenInsideTheDelay() {
        assertFalse(lockDue(backgroundedAt = 1_000L, now = 1_000L + 59_999L, delayMs = 60_000L))
    }

    @Test fun locksOnceTheDelayHasPassed() {
        assertTrue(lockDue(backgroundedAt = 1_000L, now = 1_000L + 60_000L, delayMs = 60_000L))
        assertTrue(lockDue(backgroundedAt = 1_000L, now = 1_000L + 20 * 60_000L, delayMs = 15 * 60_000L))
    }

    @Test fun labelsCoverEveryChoice() {
        assertEquals(listOf("Instant", "1 min", "5 min", "15 min"), LOCK_DELAY_CHOICES.map { lockDelayChip(it) })
        assertEquals("Immediately", lockDelayLabel(0L))
        assertEquals("after 5 min", lockDelayLabel(5 * 60_000L))
    }
}
