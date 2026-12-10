package com.kyrox.ledger

import org.junit.Assert.* 
import org.junit.Test

class ThreadRankingTest {
    private val now = 100 * DAY_MS
    private fun thread(id: Long, title: String = "t$id", priority: Int = 2, due: Long? = null, provider: Provider? = null, created: Long = id * 100L, updated: Long = now) =
        WorkThread(id, title, ThreadStatus.ACTIVE, priority, due, preferredProvider = provider, createdAt = created, updatedAt = updated)
    private fun account(id: Long, reset: Long = 0L, provider: Provider = Provider.CLAUDE, checkin: Long = 0L) =
        Account(id, "A$id", "a$id@example.com", resetAt = reset, provider = provider, lastCheckIn = checkin, position = id.toInt())

    @Test fun tieBreaksByCreationThenId() {
        val sameCreated = listOf(thread(3, created = 50), thread(2, created = 50), thread(1, created = 20))
        val result = rankThreads(sameCreated, emptyList(), emptyList(), now)
        assertEquals(listOf(1L, 2L, 3L), result.map { it.thread.id })
    }

    @Test fun nothingReadyChoosesSoonestAmongTopThree() {
        val ts = listOf(thread(1, priority = 3, provider = Provider.CLAUDE), thread(2, priority = 2, provider = Provider.CHATGPT), thread(3, priority = 1, provider = Provider.GEMINI), thread(4, priority = 1, provider = Provider.GROK))
        val accts = listOf(account(1, now + 4 * HOUR_MS, Provider.CLAUDE), account(2, now + HOUR_MS, Provider.CHATGPT))
        val ranks = rankThreads(ts, accts, emptyList(), now)
        assertTrue(ranks.none { it.feasibleNow })
        assertEquals(2L, pinnedThread(ranks)?.thread?.id)
        assertEquals(now + HOUR_MS, pinnedThread(ranks)?.nextReadyAt)
    }

    @Test fun overdueBoostCanOutrankHigherPriority() {
        val lowOverdue = thread(1, priority = 1, due = now - HOUR_MS)
        val highNoDue = thread(2, priority = 3, due = null)
        assertEquals(1L, rankThreads(listOf(highNoDue, lowOverdue), emptyList(), emptyList(), now).first().thread.id)
    }

    @Test fun scoreMatchesPriorityDueAndCappedIdleFormula() {
        val t = thread(1, priority = 2, due = now + 2 * DAY_MS, updated = now - 20 * DAY_MS)
        val ranked = rankThreads(listOf(t), emptyList(), emptyList(), now).single()
        assertEquals(61, ranked.importance)
        assertEquals(7, ranked.idleDays)
        assertEquals(61, ranked.score)
    }

    @Test fun pinnedPrefersHighestRankedReadyThread() {
        val high = thread(1, priority = 3, provider = Provider.CLAUDE)
        val lower = thread(2, priority = 1, provider = Provider.CHATGPT)
        val accounts = listOf(account(1, 0L, Provider.CLAUDE), account(2, 0L, Provider.CHATGPT))
        val ranked = rankThreads(listOf(lower, high), accounts, emptyList(), now)
        assertEquals(1L, pinnedThread(ranked)?.thread?.id)
        assertTrue(pinnedThread(ranked)?.feasibleNow == true)
    }

    @Test fun preferredProviderWithoutAccountsIsNotRunnable() {
        val t = thread(1, provider = Provider.MISTRAL)
        val ranked = rankThreads(listOf(t), listOf(account(1, 0L)), emptyList(), now).single()
        assertFalse(ranked.feasibleNow)
        assertNull(ranked.nextReadyAt)
    }

    @Test fun determinismAcrossRepeatedCallsAndAccountAffinity() {
        val t = thread(1, priority = 2)
        val accounts = listOf(account(10, checkin = now - DAY_MS), account(11, checkin = now - 3 * DAY_MS))
        val history = listOf(HistoryEntry(1, 11, now - HOUR_MS, "task", threadId = 1))
        val first = rankThreads(listOf(t), accounts, history, now)
        repeat(10) { assertEquals(first, rankThreads(listOf(t), accounts, history, now)) }
        assertEquals(11L, first.single().readyAccount?.id)
    }

    @Test fun dueBoostBoundaryRules() {
        assertEquals(0, dueBoost(null, now))
        assertEquals(10, dueBoost(now + 4 * DAY_MS, now))
        assertEquals(10, dueBoost(now + 3 * DAY_MS, now))
        assertEquals(20, dueBoost(now + 2 * DAY_MS, now))
        assertEquals(40, dueBoost(now + DAY_MS - 1, now))
        assertEquals(40, dueBoost(now - 1, now))
    }
}
