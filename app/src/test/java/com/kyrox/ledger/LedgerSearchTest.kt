package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerSearchTest {
    private val now = 1_800_000_000_000L

    private fun acct(id: Long, name: String, title: String = "", resetAt: Long = 0L) = Account(
        id = id, name = name, email = "$name@mail.com", active = true, taskTitle = title, lastTask = "", resetAt = resetAt
    )

    private fun entry(id: Long, accountId: Long, ts: Long, task: String) =
        HistoryEntry(id = id, accountId = accountId, ts = ts, task = task)

    // Dakota is still running "Draft chapter two"; Selam moved on from "Refactor parser" to another task.
    private val accounts = listOf(
        acct(1, "Dakota", "Draft chapter two", resetAt = now + HOUR_MS),
        acct(2, "Selam", "Something else")
    )
    private val log = listOf(
        entry(1, 1, now - HOUR_MS, "Draft chapter two"),
        entry(2, 2, now - 2 * HOUR_MS, "Refactor parser"),
        entry(3, 1, now - 3 * HOUR_MS, "")
    )

    private fun run(q: String) = searchTasks(q, accounts, emptyList(), GroupSort.MANUAL, log, emptyList(), now)

    @Test fun blankQueryGivesNothing() {
        assertTrue(run("").isEmpty())
        assertTrue(run("   ").isEmpty())
    }

    @Test fun everyWordMustMatchInAnyOrder() {
        assertEquals(1, run("chapter").size)
        assertEquals(1, run("parser refactor").size)
        assertTrue(run("chapter zzz").isEmpty())
    }

    @Test fun accountNamesAndEmailsAreNotSearched() {
        assertTrue(run("dakota").isEmpty())
        assertTrue(run("mail.com").isEmpty())
    }

    @Test fun checkInsWithoutATaskNameAreNotFound() {
        assertTrue(run("no task").isEmpty())
    }

    @Test fun oneRowPerLedgerTaskWithItsStatus() {
        val live = run("chapter").single()
        assertEquals("Draft chapter two", live.title)
        assertEquals(FlowCardKind.WORKING, live.status)
        assertEquals(FlowCardKind.DONE, run("parser").single().status)
    }
}
