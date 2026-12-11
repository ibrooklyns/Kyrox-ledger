package com.kyrox.ledger

import org.junit.Assert.*
import org.junit.Test

class HandoffTest {
    @Test fun noteUsesOneLinePerField() { assertEquals("Task\nDetails\nClaude", buildHandoffNote(" Task ", " Details ", " Claude ")) }
    @Test fun passedInIsTheNewestCheckInViaHandoff() {
        fun row(id: Long, acc: Long, ts: Long, via: String?, kind: String? = null) = HistoryEntry(id, acc, ts, "t", kind = kind, via = via)
        val h = listOf(
            row(1, 1, 100, HistoryVia.PASSED), row(2, 2, 100, HistoryVia.PASSED), row(3, 2, 200, HistoryVia.CARD),
            row(4, 3, 100, HistoryVia.CARD), row(5, 3, 300, HistoryVia.PASSED, kind = "THREAD_HANDOFF")
        )
        assertEquals(setOf(1L), passedInAccountIds(h))
    }
    @Test fun limitedUntilKeepsFutureResetOrUsesWindow() {
        val a = Account(1, "A", "a@b.com", resetAt = 2_000L)
        assertEquals(2_000L, defaultLimitedUntil(a, 1_000L, 60))
        assertEquals(windowEnd(1_000L, 60), defaultLimitedUntil(a.copy(resetAt = 500L), 1_000L, 60))
    }

    @Test fun passedInSourcesKeepsThePasser() {
        fun row(id: Long, acc: Long, ts: Long, via: String?, from: Long? = null) = HistoryEntry(id, acc, ts, "t", via = via, fromAccountId = from)
        val h = listOf(row(1, 2, 100, HistoryVia.PASSED, from = 1), row(2, 3, 100, HistoryVia.PASSED), row(3, 4, 100, HistoryVia.PASSED, from = 1), row(4, 4, 200, HistoryVia.CARD))
        assertEquals(mapOf(2L to 1L, 3L to null), passedInSources(h))
    }

    private fun row(id: Long, acc: Long, ts: Long, via: String?, from: Long? = null, task: String = "T") =
        HistoryEntry(id, acc, ts, task, via = via, fromAccountId = from)
    private fun acc(id: Long, title: String = "T", resetAt: Long = 0L, limited: Boolean = false, active: Boolean = true) =
        Account(id, "A$id", "a$id@b.com", resetAt = resetAt, limited = limited, active = active, taskTitle = title)
    private val now = 1_000L
    // 1 was given "T" (t=10) and passed it to 2 (t=100).
    private val base = listOf(row(1, 1, 10, HistoryVia.CARD), row(2, 2, 100, HistoryVia.PASSED, from = 1))

    @Test fun passerAndReceiverKeepTheLinkWhileOnTheTask() {
        val paths = HandoffPaths(base, listOf(acc(1), acc(2)))
        assertTrue(paths.holds(1)); assertTrue(paths.holds(2))
        assertEquals(listOf(1L, 2L), paths.path(2))
    }

    @Test fun aNewTaskEndsTheLinkForThatAccountOnly() {
        // 1 is given a different task.
        val moved = HandoffPaths(base + row(3, 1, 200, HistoryVia.CARD, task = "Other"), listOf(acc(1, "Other"), acc(2)))
        assertFalse(moved.holds(1)); assertTrue(moved.holds(2))
        // Editing the title is a new task too.
        assertFalse(HandoffPaths(base, listOf(acc(1), acc(2, "Edited"))).holds(2))
    }

    @Test fun checkingInAgainOnTheSameTaskKeepsTheLink() {
        val h = base + row(3, 1, 200, HistoryVia.CARD) + row(4, 2, 300, HistoryVia.CARD, task = "")
        val paths = HandoffPaths(h, listOf(acc(1), acc(2)))
        assertTrue(paths.holds(1)); assertTrue(paths.holds(2))
    }

    @Test fun clearedHistoryEndsTheLink() {
        // Passer's history is gone: it loses its tag, the receiver keeps its own.
        val paths = HandoffPaths(base.filter { it.accountId != 1L }, listOf(acc(1), acc(2)))
        assertFalse(paths.holds(1)); assertTrue(paths.holds(2))
    }

    @Test fun chainShowsTheWholePathInOrder() {
        val h = base + row(3, 3, 200, HistoryVia.PASSED, from = 2)
        val paths = HandoffPaths(h, listOf(acc(1), acc(2), acc(3)))
        assertEquals(listOf(1L, 2L, 3L), paths.path(3))
        assertEquals(listOf(1L, 2L, 3L), paths.path(1))
    }

    @Test fun iconIsBlueOnlyWhileTheAccountIsRunning() {
        val running = acc(2, resetAt = 5_000L)
        val cooling = acc(2, resetAt = 5_000L, limited = true)
        assertTrue(HandoffPaths(base, listOf(acc(1), running)).badge(running, listOf(acc(1), running), now)!!.running)
        assertFalse(HandoffPaths(base, listOf(acc(1), cooling)).badge(cooling, listOf(acc(1), cooling), now)!!.running)
        val off = acc(2, active = false)
        assertFalse(HandoffPaths(base, listOf(acc(1), off)).badge(off, listOf(acc(1), off), now)!!.running)
    }

    @Test fun collabNeedsTwoHoldersRunningAtOnce() {
        val both = listOf(acc(1, resetAt = 5_000L), acc(2, resetAt = 5_000L))
        val paths = HandoffPaths(base, both)
        assertTrue(paths.badge(both[0], both, now)!!.collab)
        assertTrue(paths.badge(both[1], both, now)!!.collab)
        val oneCooling = listOf(acc(1, resetAt = 5_000L, limited = true), acc(2, resetAt = 5_000L))
        assertFalse(HandoffPaths(base, oneCooling).badge(oneCooling[1], oneCooling, now)!!.collab)
    }

    @Test fun olderHandoffWithoutPasserStillShowsOnTheReceiver() {
        val a = acc(2, resetAt = 5_000L)
        val paths = HandoffPaths(listOf(row(1, 2, 100, HistoryVia.PASSED)), listOf(a))
        val b = paths.badge(a, listOf(a), now)!!
        assertTrue(b.running); assertFalse(b.tappable); assertFalse(b.collab)
    }

    // ---- Task handed off with no name, named afterwards by its owner ----
    // 1 checked in with no task (t=10) and passed it to 2 (t=100); both rows carry no text.
    private val blank = listOf(row(1, 1, 10, HistoryVia.CARD, task = ""), row(2, 2, 100, HistoryVia.PASSED, from = 1, task = ""))

    @Test fun unnamedHandoffLinksOnceBothAccountsShareTheName() {
        val paths = HandoffPaths(blank, listOf(acc(1, "Plan"), acc(2, "Plan")))
        assertTrue(paths.holds(1)); assertTrue(paths.holds(2))
        assertEquals(listOf(1L, 2L), paths.path(2))
    }

    @Test fun unnamedHandoffDoesNotLinkWhileReceiverIsStillUnnamedOrNamedDifferently() {
        assertFalse(HandoffPaths(blank, listOf(acc(1, "Plan"), acc(2, ""))).holds(2))
        assertFalse(HandoffPaths(blank, listOf(acc(1, "Plan"), acc(2, "Own"))).holds(2))
        assertFalse(HandoffPaths(blank, listOf(acc(1, ""), acc(2, ""))).holds(1))
    }

    @Test fun anotherTitleInThePassersHistoryStillBreaksTheBlankOrigin() {
        val h = listOf(row(0, 1, 1, HistoryVia.CARD, task = "Old")) + blank
        // 1 has since been renamed to "Plan": its blank rows belong to "Old", so no link.
        assertFalse(HandoffPaths(h, listOf(acc(1, "Plan"), acc(2, "Plan"))).holds(1))
    }

    @Test fun blankReceiversAreOnlyThoseStillUnnamedOnThePassedRow() {
        val accounts = listOf(acc(1, "Plan"), acc(2, ""), acc(3, ""), acc(4, "Own"))
        val h = blank + row(3, 3, 100, HistoryVia.PASSED, from = 1, task = "") + row(4, 3, 200, HistoryVia.CARD, task = "") +
            row(5, 4, 100, HistoryVia.PASSED, from = 1, task = "")
        // 2: yes. 3: checked in again after the pass. 4: has its own title.
        assertEquals(listOf(BlankHandoffFill(2, 2)), blankHandoffReceivers(h, accounts, 1))
        // A passer with a named task never fills anyone: its passed row has text.
        assertTrue(blankHandoffReceivers(base, listOf(acc(1), acc(2, "")), 1).isEmpty())
        // Another passer's receivers are not touched.
        assertTrue(blankHandoffReceivers(blank, accounts, 9).isEmpty())
    }
}
