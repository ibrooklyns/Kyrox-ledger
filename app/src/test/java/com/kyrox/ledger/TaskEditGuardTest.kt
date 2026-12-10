package com.kyrox.ledger

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A card that moves (Ready -> Running) right after a check-in must not save its stale task text over the
 * new title picked in the Check in popup.
 */
class TaskEditGuardTest {
    @Test fun untouchedEditorNeverCommits() = assertFalse(shouldCommitTaskEdit(touched = false, discarded = false))
    @Test fun typedTextCommits() = assertTrue(shouldCommitTaskEdit(touched = true, discarded = false))
    @Test fun newTaskFromCheckInDiscardsEvenTypedText() = assertFalse(shouldCommitTaskEdit(touched = true, discarded = true))
    @Test fun guardStartsOpenAndCanBeReset() {
        val g = TaskEditGuard()
        assertFalse(g.discard)
        g.discard = true
        assertTrue(g.discard)
        g.discard = false
        assertFalse(g.discard)
    }
}
