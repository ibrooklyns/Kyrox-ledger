package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptWriterTest {
    // ---- counter ----
    @Test fun wordCountIgnoresExtraWhitespace() {
        assertEquals(0, PromptWriter.wordCount(""))
        assertEquals(0, PromptWriter.wordCount("  \n "))
        assertEquals(4, PromptWriter.wordCount("  write   a\nshort  prompt "))
    }

    @Test fun nearLimitStartsAtNinetyPercent() {
        assertFalse(PromptWriter.isNearLimit(PROMPT_BODY_MAX / 10 * 9 - 1))
        assertTrue(PromptWriter.isNearLimit(PROMPT_BODY_MAX / 10 * 9))
        assertTrue(PromptWriter.isNearLimit(PROMPT_BODY_MAX))
    }

    // ---- section insertion ----
    @Test fun sectionAtTheStartHasNoBlankLineBefore() {
        val r = PromptWriter.insertSection(WriterText("", 0, 0), "Role")
        assertEquals("Role:\n", r.text)
        assertEquals(6, r.start); assertEquals(6, r.end)
    }

    @Test fun sectionAfterTextGetsABlankLineAndKeepsTheRest() {
        val r = PromptWriter.insertSection(WriterText("You are a coach.", 16, 16), "Task")
        assertEquals("You are a coach.\n\nTask:\n", r.text)
        assertEquals(r.text.length, r.start)
    }

    @Test fun sectionInTheMiddleKeepsTextAfterTheCaret() {
        val r = PromptWriter.insertSection(WriterText("AB", 1, 1), "Format")
        assertEquals("A\n\nFormat:\nB", r.text)
        assertEquals("A\n\nFormat:\n".length, r.start)
    }

    @Test fun sectionAfterOneNewlineOnlyAddsOneMore() {
        val r = PromptWriter.insertSection(WriterText("Hi\n", 3, 3), "Context")
        assertEquals("Hi\n\nContext:\n", r.text)
        val r2 = PromptWriter.insertSection(WriterText("Hi\n\n", 4, 4), "Context")
        assertEquals("Hi\n\nContext:\n", r2.text)
    }

    @Test fun sectionDoesNotDeleteASelection() {
        val r = PromptWriter.insertSection(WriterText("keep me", 0, 7), "Examples")
        assertEquals("Examples:\nkeep me", r.text)
    }

    @Test fun sectionThatDoesNotFitLeavesTheTextAlone() {
        val full = WriterText("x".repeat(PROMPT_BODY_MAX), 5, 5)
        assertEquals(full, PromptWriter.insertSection(full, "Role"))
    }

    // ---- variable insertion ----
    @Test fun variableWithoutSelectionSelectsThePlaceholder() {
        val r = PromptWriter.insertVariable(WriterText("Hi ", 3, 3))
        assertEquals("Hi {{variable}}", r.text)
        assertEquals("variable", r.text.substring(r.start, r.end))
    }

    @Test fun variableWrapsTheSelectedWord() {
        val r = PromptWriter.insertVariable(WriterText("Explain topic now", 8, 13))
        assertEquals("Explain {{topic}} now", r.text)
        assertEquals(listOf("topic"), promptVariables(r.text))
    }

    @Test fun variableFromAPhraseUsesUnderscores() {
        val r = PromptWriter.insertVariable(WriterText("target audience", 0, 15))
        assertEquals("{{target_audience}}", r.text)
        assertEquals(listOf("target_audience"), promptVariables(r.text))
    }

    // ---- undo / redo ----
    @Test fun undoAndRedoStepThroughSnapshots() {
        val h = DraftHistory()
        h.record("a")        // text was "a", became "ab"
        h.record("ab")       // then became "abc"
        assertEquals("ab", h.undo("abc"))
        assertEquals("a", h.undo("ab"))
        assertNull(h.undo("a"))
        assertEquals("ab", h.redo("a"))
        assertEquals("abc", h.redo("ab"))
        assertNull(h.redo("abc"))
    }

    @Test fun aNewEditDropsTheRedoList() {
        val h = DraftHistory()
        h.record("a")
        h.undo("ab")
        assertTrue(h.canRedo)
        h.record("a")
        assertFalse(h.canRedo)
    }

    @Test fun historyIsCapped() {
        val h = DraftHistory(limit = 3)
        listOf("1", "2", "3", "4", "5").forEach { h.record(it) }
        assertEquals("5", h.undo("6")); assertEquals("4", h.undo("5")); assertEquals("3", h.undo("4"))
        assertNull(h.undo("3"))
    }

    // ---- draft storage ----
    @Test fun draftSurvivesSaveAndRestore() {
        val d = PromptDraft("Line one\nLine \"two\"", "My title", "work, ideas")
        assertEquals(d, promptDraftFromJson(promptDraftToJson(d)))
    }

    @Test fun emptyDraftIsStoredAsNothingAndBadDataGivesAnEmptyDraft() {
        assertEquals("", promptDraftToJson(PromptDraft()))
        assertEquals(PromptDraft(), promptDraftFromJson(""))
        assertEquals(PromptDraft(), promptDraftFromJson("not json"))
    }

    @Test fun restoredDraftIsKeptWithinTheLimits() {
        val long = PromptDraft("x".repeat(PROMPT_BODY_MAX + 50), "t".repeat(200), "g".repeat(200))
        val back = promptDraftFromJson(promptDraftToJson(long))
        assertEquals(PROMPT_BODY_MAX, back.text.length)
        assertEquals(PROMPT_TITLE_MAX, back.title.length)
        assertEquals(80, back.tags.length)
    }

    // ---- save to board (the same rules the editor uses) ----
    @Test fun savedDraftBecomesABoardCardWithTitleAndTags() {
        val d = PromptDraft("Role:\nCoach\n\nTask:\nPlan my week", "  Weekly plan ", "Work, Planning ideas")
        val card = PromptCard(1, promptTitleFrom(d.title), d.text, tags = parseTags(d.tags), name = promptNameFrom(d.text))
        assertEquals("Weekly plan", card.title)
        assertEquals(listOf("work", "planning-ideas"), card.tags)
        assertEquals("Role: Coach Task: Plan my", card.name)
        assertTrue(d.hasContent)
    }
}
