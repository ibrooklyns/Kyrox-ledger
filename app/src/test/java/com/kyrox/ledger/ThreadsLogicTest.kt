package com.kyrox.ledger

import org.junit.Assert.*
import org.junit.Test

class ThreadsLogicTest {
    @Test fun matchingIgnoresCaseAndWhitespace() {
        val existing = WorkThread(1, "  Draft   proposal ", createdAt = 1, updatedAt = 1)
        assertEquals(existing, matchThreadTitle("draft proposal", listOf(existing)))
        assertNull(matchThreadTitle("   ", listOf(existing)))
        assertNull(matchThreadTitle("other", listOf(existing)))
    }

    @Test fun rankingPrefersActiveHigherPriorityAndDueSoon() {
        val now = 100L
        val planned = WorkThread(1, "Plan", ThreadStatus.PLANNED, 3, createdAt = 0, updatedAt = 0)
        val active = WorkThread(2, "Active", ThreadStatus.ACTIVE, 1, due = now + 1000, createdAt = 0, updatedAt = 0)
        assertTrue(threadRank(active, now) > threadRank(planned, now))
        val urgent = active.copy(priority = 3, due = now - 100)
        assertTrue(threadRank(urgent, now) > threadRank(active, now))
    }

    @Test fun plannedStatusAndNoLinkedAccountsAreDerived() {
        assertEquals(ThreadStatus.PLANNED, deriveThreadStatus(emptyList(), emptySet(), 100, planned = true))
        assertEquals(ThreadStatus.ACTIVE, deriveThreadStatus(emptyList(), emptySet(), 100))
    }
}
