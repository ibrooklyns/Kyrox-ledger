package com.kyrox.ledger

import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId
import java.time.LocalDate

class RunwayInsightsTest {
    private val zone = ZoneId.of("UTC")
    private val now = 1_800_000_000_000L
    private fun account(id: Long, reset: Long = now, active: Boolean = true, best: Set<Skill> = emptySet()) =
        Account(id, "A$id", "a$id@example.com", active = active, resetAt = reset, bestFor = best)
    private fun thread(id: Long, due: Long?, needs: Skill? = null) =
        WorkThread(id, "Plan $id", due = due, createdAt = 1, updatedAt = 1, needs = needs)

    @Test fun matchDefaultsToOneWhenNoNeedOrNoTags() {
        val noTags = account(1)
        assertEquals(1.0, matchFactor(noTags, Skill.CODE), 0.0)
        assertEquals(1.0, matchFactor(account(2, best = setOf(Skill.CODE)), null), 0.0)
        assertEquals(PickTuning.MATCH_BOOST, matchFactor(account(3, best = setOf(Skill.CODE)), Skill.CODE), 0.0)
        assertEquals(PickTuning.MATCH_MISMATCH, matchFactor(account(4, best = setOf(Skill.WRITE)), Skill.CODE), 0.0)
    }

    @Test fun matchingTagChangesOrderButMissingTagsKeepOldTieBreak() {
        val plain = account(1)
        val matching = account(2, best = setOf(Skill.CODE))
        assertEquals(2L, pickNext(listOf(plain, matching), now, needs = Skill.CODE)?.account?.id)
        val mismatched = account(2, best = setOf(Skill.WRITE))
        assertEquals(1L, pickNext(listOf(plain, mismatched), now, needs = Skill.CODE)?.account?.id)
        assertEquals(1L, pickNext(listOf(account(2), account(1)), now, needs = Skill.CODE)?.account?.id)
    }

    @Test fun runwayVerdictsAreStable() {
        val date = LocalDate.ofInstant(java.time.Instant.ofEpochMilli(now), zone)
        val todayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val due1 = thread(1, now + 1000)
        val due2 = thread(2, now + 2000)
        assertEquals(RunwayVerdict.COVERED, runway(listOf(account(1), account(2)), listOf(due1, due2), emptyList(), now, zone).today.verdict)
        assertEquals(RunwayVerdict.TIGHT, runway(listOf(account(1)), listOf(due1, due2), emptyList(), now, zone).today.verdict)
        assertEquals(RunwayVerdict.SHORT, runway(emptyList(), listOf(due1, due2), emptyList(), now, zone).today.verdict)
        assertEquals(RunwayVerdict.NONE, runway(listOf(account(1, reset = todayEnd + 1000)), emptyList(), emptyList(), now, zone).today.verdict)
    }

    @Test fun runwayMarksBookings() {
        val booking = SlotBooking(1, 8, 1, now, now, false)
        val result = runway(listOf(account(1)), listOf(thread(8, now)), listOf(booking), now, zone)
        assertEquals(8L, result.today.slots.first().bookedThreadId)
    }

    @Test fun insightsEstimatesWasteAndPaidUse() {
        val account = account(1).copy(plan = Plan.PAID, budget = 20.0)
        val history = listOf(
            HistoryEntry(1, 1, now - DAY_MS, "one", kind = "CHECK_IN"),
            HistoryEntry(2, 1, now - DAY_MS + 60_000, "two", kind = "CHECK_IN")
        )
        val result = insights(listOf(account, account(2)), history, now, 7, 300, emptyMap())
        val cost = result.costs.first { it.accountId == 1L }
        assertEquals(2, cost.checkIns)
        assertEquals(10.0, cost.costPerCheckIn!!, 0.0)
        assertTrue(cost.lowUse)
        assertTrue(result.unusedWindows >= 0)
        assertEquals(20.0, result.lowUseMonthlyBudget, 0.0)
    }

    @Test fun noCheckInsHasNullCostAndWasteEstimate() {
        val account = account(1).copy(plan = Plan.PAID, budget = 12.0)
        val result = insights(listOf(account), emptyList(), now, 7, 300, emptyMap())
        assertNull(result.costs.single().costPerCheckIn)
        assertEquals(0, result.costs.single().checkIns)
        assertTrue(result.waste.single().unusedWindows >= 0)
    }
}
