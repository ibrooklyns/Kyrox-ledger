package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HandoffUndoGuardTest {
    private val from = Account(id = 1, name = "Claude-1", email = "a@x.com", resetAt = 5_000L, limited = true)
    private val to = Account(id = 2, name = "GPT-2", email = "b@x.com", resetAt = 9_000L, undoHistId = 3L)
    private fun check(fromNow: Account? = from, toNow: Account? = to) =
        handoffChangedAccount(fromNow, from, toNow, to, "Claude-1", "GPT-2")

    @Test fun untouchedAccountsMayBeUndone() = assertNull(check())

    @Test fun movingInTheListDoesNotBlockUndo() = assertNull(check(toNow = to.copy(position = 7)))

    @Test fun targetCheckedInAgainBlocksUndo() = assertEquals("GPT-2", check(toNow = to.copy(undoHistId = 4L, resetAt = 12_000L)))

    @Test fun targetSwitchedOffBlocksUndo() = assertEquals("GPT-2", check(toNow = to.copy(active = false)))

    @Test fun sourceEditedBlocksUndo() = assertEquals("Claude-1", check(fromNow = from.copy(taskTitle = "New")))

    @Test fun deletedAccountBlocksUndo() = assertEquals("GPT-2", check(toNow = null))
}
