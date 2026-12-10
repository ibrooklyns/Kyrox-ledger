package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerFlowTest {
    private val a1 = Account(id = 1, name = "Claude A", email = "a", group = "Project")
    private val a2 = Account(id = 2, name = "Claude B", email = "b", group = "Project")
    private val other = Account(id = 3, name = "Other", email = "c", group = "Elsewhere")

    @Test fun chainsThreadRowsAndCollapsesConsecutiveSameAccount() {
        val project = ledgerFlowProjects(listOf(a1, a2, other), listOf(GroupInfo("Project"), GroupInfo("Elsewhere")), GroupSort.MANUAL).first()
        val rows = listOf(
            HistoryEntry(1, 1, 1_000L, "Build feature", threadId = 7),
            HistoryEntry(2, 1, 2_000L, "Build feature", threadId = 7),
            HistoryEntry(3, 2, 3_000L, "Build feature", threadId = 7),
            HistoryEntry(4, 3, 4_000L, "Build feature", threadId = 7),
            HistoryEntry(5, 1, 5_000L, "Ignored relay", threadId = 7, kind = "THREAD_RELAY"),
            HistoryEntry(6, 1, 6_000L, "Ignored continue", threadId = 7, kind = "THREAD_CONTINUE")
        )
        val tasks = buildLedgerFlowTasks(project, listOf(a1, a2, other), rows, now = 10_000L)
        assertEquals(1, tasks.size)
        assertEquals("Build feature", tasks.single().title)
        assertEquals(listOf(1L, 2L), tasks.single().cards.map { it.accountId })
        assertEquals(1_000L, tasks.single().cards.first().firstTs)
        assertEquals(2_000L, tasks.single().cards.first().lastEntry.ts)
    }

    @Test fun legacyRowsMatchNormalizedTitleWithinProjectOnly() {
        val project = ledgerFlowProjects(listOf(a1, a2, other), listOf(GroupInfo("Project"), GroupInfo("Elsewhere")), GroupSort.MANUAL).first()
        val rows = listOf(
            HistoryEntry(1, 1, 1_000L, "  Write   tests "),
            HistoryEntry(2, 2, 2_000L, "write tests"),
            HistoryEntry(3, 3, 3_000L, "write tests"),
            HistoryEntry(4, 1, 4_000L, "write tests", kind = "THREAD_HANDOFF")
        )
        val tasks = buildLedgerFlowTasks(project, listOf(a1, a2, other), rows, now = 10_000L)
        assertEquals(1, tasks.size)
        assertEquals(listOf(1L, 2L), tasks.single().cards.map { it.accountId })
    }


    @Test fun threadRowsMergeWithLegacyRowsByNormalizedProjectTitleAndPreferThreadTitle() {
        val project = ledgerFlowProjects(listOf(a1, a2), listOf(GroupInfo("Project")), GroupSort.MANUAL).first()
        val thread = WorkThread(id = 7, title = "Write the tests", createdAt = 1L, updatedAt = 2L)
        val rows = listOf(
            HistoryEntry(1, 1, 1_000L, "Write   the tests", threadId = 7),
            HistoryEntry(2, 2, 2_000L, " write the TESTS ")
        )
        val tasks = buildLedgerFlowTasks(project, listOf(a1, a2), rows, listOf(thread), now = 10_000L)
        assertEquals(1, tasks.size)
        assertEquals("Write the tests", tasks.single().title)
        assertEquals(listOf(1L, 2L), tasks.single().cards.map { it.accountId })
    }

    @Test fun liveStatusOnlyAppliesWhenAccountLatestTaskMatchesFlowTask() {
        val account = a1.copy(taskTitle = "  Build   Feature ", lastTask = "details")
        assertTrue(accountMatchesLatestFlowTask(account, "build feature"))
        assertTrue(!accountMatchesLatestFlowTask(account.copy(taskTitle = "Different task"), "build feature"))
        assertTrue(accountMatchesLatestFlowTask(a1.copy(taskTitle = "", lastTask = "Write tests\nextra details"), "write tests"))
        assertTrue(!accountMatchesLatestFlowTask(a1.copy(taskTitle = "", lastTask = ""), "write tests"))
    }

    @Test fun projectsUseNoGroupAndAllAccountsFallback() {
        val noGroup = ledgerFlowProjects(listOf(a1.copy(group = ""), a2.copy(group = "")), emptyList(), GroupSort.MANUAL)
        assertEquals("__all__", noGroup.single().key)
        assertEquals("All accounts", noGroup.single().label)
        val withNamed = ledgerFlowProjects(listOf(a1, a2.copy(group = "")), listOf(GroupInfo("Project")), GroupSort.MANUAL)
        assertTrue(withNamed.any { it.key == "__none__" && it.label == "No group" })
    }


    @Test fun dayLabelsUseCalendarBoundariesAndRecentWeekdays() {
        val zone = java.util.TimeZone.getDefault()
        val locale = java.util.Locale.getDefault()
        val formatter = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", locale).apply { timeZone = zone }
        val now = formatter.parse("2026-12-04 00:05")!!.time
        assertEquals("Today", ledgerFlowDayLabel(formatter.parse("2026-12-04 00:00")!!.time, now))
        assertEquals("Yesterday", ledgerFlowDayLabel(formatter.parse("2026-12-03 23:59")!!.time, now))
        val weekdayTs = formatter.parse("2026-12-02 12:00")!!.time
        assertEquals(java.text.SimpleDateFormat("EEE", locale).format(java.util.Date(weekdayTs)), ledgerFlowDayLabel(weekdayTs, now))
        val olderTs = formatter.parse("2026-11-27 12:00")!!.time
        assertEquals(java.text.SimpleDateFormat("MMM d", locale).format(java.util.Date(olderTs)), ledgerFlowDayLabel(olderTs, now))
        // The instant just before local midnight is yesterday; just after is today.
        assertEquals("Yesterday", ledgerFlowDayLabel(formatter.parse("2026-12-03 23:59")!!.time, now))
        assertEquals("Today", ledgerFlowDayLabel(formatter.parse("2026-12-04 00:01")!!.time, now))
    }

    @Test fun tasksSortChronologicallyRegardlessOfLiveStatus() {
        val now = 100_000L
        val liveAccount = a1.copy(taskTitle = "Live task", resetAt = now + 60_000L, limited = false)
        val doneAccount = a2.copy(taskTitle = "A different task", resetAt = 0L)
        val project = ledgerFlowProjects(listOf(liveAccount, doneAccount), listOf(GroupInfo("Project")), GroupSort.MANUAL).single()
        val rows = listOf(
            HistoryEntry(1, liveAccount.id, 90_000L, "Live task"),
            HistoryEntry(2, doneAccount.id, 1_000L, "Old flow task")
        )
        val tasks = buildLedgerFlowTasks(project, listOf(liveAccount, doneAccount), rows, now = now)
        assertEquals(listOf("Live task", "Old flow task"), tasks.map { it.title })
    }

    @Test fun durationIsCompact() {
        assertEquals("1h 45m", ledgerFlowDurationLabel(0L, 105L * MINUTE_MS))
        assertEquals("35m", ledgerFlowDurationLabel(0L, 35L * MINUTE_MS))
        assertEquals("4h 50m", ledgerFlowWaitLabel(290))
    }

    @Test fun untitledCheckInIsLoggedAsItsOwnCardPerAccountInItsGroup() {
        val project = ledgerFlowProjects(listOf(a1, a2, other), listOf(GroupInfo("Project"), GroupInfo("Elsewhere")), GroupSort.MANUAL).first()
        val rows = listOf(
            HistoryEntry(1, 1, 1_000L, ""),
            HistoryEntry(2, 2, 2_000L, ""),
            HistoryEntry(3, 3, 3_000L, "")
        )
        val tasks = buildLedgerFlowTasks(project, listOf(a1, a2, other), rows, now = 10_000L)
        assertEquals(2, tasks.size)
        assertTrue(tasks.all { it.untitled && it.title == UNTITLED_FLOW_TITLE && it.cards.size == 1 })
        assertEquals(setOf(1L, 2L), tasks.map { it.cards.single().accountId }.toSet())
    }

    @Test fun nonCheckInRowsStayOutOfTheFlow() {
        val project = ledgerFlowProjects(listOf(a1), listOf(GroupInfo("Project")), GroupSort.MANUAL).first()
        val rows = listOf(HistoryEntry(1, 1, 1_000L, "", kind = "THREAD_RELAY"))
        assertTrue(buildLedgerFlowTasks(project, listOf(a1), rows, now = 10_000L).isEmpty())
    }

    @Test fun activityLookupFindsTheTappedRunAndItsNeighbours() {
        val accounts = listOf(a1, a2, other)
        val groups = listOf(GroupInfo("Project"), GroupInfo("Elsewhere"))
        val rows = listOf(
            HistoryEntry(1, 1, 1_000L, "Build feature", threadId = 7),
            HistoryEntry(2, 1, 2_000L, "Build feature", threadId = 7),
            HistoryEntry(3, 2, 3_000L, "Build feature", threadId = 7)
        )
        val first = findLedgerActivity(accounts, groups, GroupSort.MANUAL, rows, emptyList(), 1, 1_000L, 10_000L)!!
        assertEquals(0, first.index)
        assertEquals(2, first.card.entries.size)
        assertEquals(2L, first.next?.accountId)
        assertTrue(first.previous == null)
        assertEquals(FlowCardKind.HIT_LIMIT, ledgerFlowCardState(first.task, first.index, a1, 10_000L).kind)
        val second = findLedgerActivity(accounts, groups, GroupSort.MANUAL, rows, emptyList(), 2, 3_000L, 10_000L)!!
        assertEquals(1L, second.previous?.accountId)
        assertEquals(FlowCardKind.DONE, ledgerFlowCardState(second.task, second.index, a2, 10_000L).kind)
    }

    @Test fun activityLookupReturnsNullForUnknownRun() {
        val rows = listOf(HistoryEntry(1, 1, 1_000L, "Build feature"))
        assertTrue(findLedgerActivity(listOf(a1), listOf(GroupInfo("Project")), GroupSort.MANUAL, rows, emptyList(), 1, 999L, 10_000L) == null)
        assertTrue(findLedgerActivity(listOf(a1), listOf(GroupInfo("Project")), GroupSort.MANUAL, rows, emptyList(), 99, 1_000L, 10_000L) == null)
    }
}
