package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptBoardTest {
    private fun card(id: Long, at: Long, pinned: Boolean = false) =
        PromptCard(id, "P$id", "body $id", pinned, at)

    @Test fun typedTitleIsKeptAndTrimmed() {
        assertEquals("My title", promptTitleFrom("  My title  "))
    }

    @Test fun emptyTitleStaysEmptyBecauseEmptyMeansUntitled() {
        assertEquals("", promptTitleFrom(""))
        assertEquals("", promptTitleFrom("   "))
    }

    @Test fun longTypedTitleIsCappedAt60() {
        assertEquals(PROMPT_TITLE_MAX, promptTitleFrom("t".repeat(200)).length)
    }

    @Test fun nameIsTheFirstFewWholeWords() {
        assertEquals("Review this function for bugs", promptNameFrom("\n\n  Review this function for bugs and style\nmore"))
        assertEquals("one two", promptNameFrom("one two"))
        assertEquals("", promptNameFrom("   \n  "))
    }

    @Test fun nameNeverCutsAWordAndHandlesOneHugeWord() {
        val name = promptNameFrom("aaaaaaaaaaaaaaa bbbbbbbbbbbbbbb ccccccccccccccc")
        assertEquals("aaaaaaaaaaaaaaa bbbbbbbbbbbbbbb", name)
        assertEquals(40, promptNameFrom("x".repeat(100)).length)
    }

    @Test fun labelUsesTypedTitleElseName() {
        assertEquals("Mine", PromptCard(1, "Mine", "body text here", name = "body text here").label())
        assertEquals("body text here", PromptCard(2, "", "body text here", name = "body text here").label())
    }

    @Test fun titleTypedSameAsPromptStartIsStillATitle() {
        val c = PromptCard(1, promptTitleFrom("Review this"), "Review this function", name = promptNameFrom("Review this function"))
        assertTrue(c.title.isNotBlank())
    }

    @Test fun pinnedFirstThenOrderAdded() {
        val sorted = sortedPrompts(listOf(card(1, 10), card(2, 20, pinned = true), card(3, 30), card(4, 5, pinned = true)))
        assertEquals(listOf(4L, 2L, 1L, 3L), sorted.map { it.id })
    }

    @Test fun sameTimestampFallsBackToId() {
        assertEquals(listOf(1L, 2L, 3L), sortedPrompts(listOf(card(3, 7), card(1, 7), card(2, 7))).map { it.id })
    }

    @Test fun nextIdIsAlwaysFresh() {
        assertEquals(1L, nextPromptId(emptyList()))
        assertEquals(8L, nextPromptId(listOf(card(3, 0), card(7, 0))))
    }

    private fun full(
        id: Long, title: String = "P$id", body: String = "body $id", pinned: Boolean = false,
        tags: List<String> = emptyList(), archived: Boolean = false, uses: Int = 0, last: Long = 0L, at: Long = id
    ) = PromptCard(id, title, body, pinned, at, tags, archived, uses, last, promptNameFrom(body))

    @Test fun tagsAreCleanedAndCapped() {
        assertEquals("work-stuff", normalizeTag("  #Work Stuff "))
        assertEquals(PROMPT_TAG_MAX, normalizeTag("x".repeat(80)).length)
        assertEquals(listOf("a", "b"), parseTags("A, #b, a,, "))
        assertEquals(PROMPT_TAGS_PER_CARD, parseTags((1..20).joinToString(",")).size)
    }

    @Test fun jsonRoundTripKeepsNewFieldsAndOldDataLoads() {
        val list = listOf(full(1, tags = listOf("code"), archived = true, uses = 4, last = 99L))
        assertEquals(list, promptsFromJson(promptsToJson(list)))
        val old = promptsFromJson("""[{"id":5,"title":"T","body":"B","pinned":true,"at":7}]""")
        assertEquals(PromptCard(5, "T", "B", true, 7, emptyList(), false, 0, 0L, "B"), old.single())
    }

    @Test fun searchMatchesTitleBodyAndTags() {
        val l = listOf(full(1, title = "Alpha"), full(2, body = "needle here"), full(3, tags = listOf("needle-tag")))
        assertEquals(listOf(2L, 3L), organizePrompts(l, query = "NEEDLE").map { it.id })
        assertEquals(listOf(1L), organizePrompts(l, query = "alp").map { it.id })
    }

    @Test fun tagAndPinnedFiltersAndArchiveSeparation() {
        val l = listOf(full(1, tags = listOf("a")), full(2, pinned = true), full(3, tags = listOf("a"), archived = true))
        assertEquals(listOf(1L), organizePrompts(l, filter = "a").map { it.id })
        assertEquals(listOf(2L), organizePrompts(l, filter = PROMPT_FILTER_PINNED).map { it.id })
        assertEquals(listOf(3L), organizePrompts(l, archived = true).map { it.id })
        assertEquals(listOf("a"), allPromptTags(l))
    }

    @Test fun sortModesKeepPinnedOnTop() {
        val l = listOf(
            full(1, title = "b", uses = 1, last = 10, at = 1), full(2, title = "a", uses = 9, last = 5, at = 2),
            full(3, title = "c", pinned = true, uses = 0, last = 1, at = 3)
        )
        assertEquals(listOf(3L, 1L, 2L), organizePrompts(l, sort = PromptSort.CUSTOM).map { it.id })
        assertEquals(listOf(3L, 2L, 1L), organizePrompts(l, sort = PromptSort.MOST).map { it.id })
        assertEquals(listOf(3L, 1L, 2L), organizePrompts(l, sort = PromptSort.RECENT).map { it.id })
        assertEquals(listOf(3L, 2L, 1L), organizePrompts(l, sort = PromptSort.AZ).map { it.id })
        assertEquals(listOf(3L, 2L, 1L), organizePrompts(l, sort = PromptSort.NEWEST).map { it.id })
    }

    @Test fun movingSwapsWithinTheSamePinnedGroupOnly() {
        val l = listOf(full(1), full(2, pinned = true), full(3), full(4))
        assertEquals(listOf(3L, 2L, 1L, 4L), movePromptInList(l, 1, 1).map { it.id })
        assertEquals(l, movePromptInList(l, 1, -1))
        assertEquals(l, movePromptInList(l, 2, 1))
    }

    @Test fun quickCopyIsNewestUsedFirstAndSkipsArchivedAndUnused() {
        val l = listOf(full(1, last = 5), full(2, last = 9), full(3), full(4, last = 20, archived = true), full(5, last = 7), full(6, last = 1))
        assertEquals(listOf(2L, 5L, 1L), quickCopyPrompts(l).map { it.id })
    }

    @Test fun variablesAreFoundAndFilled() {
        val body = "Review {{language}} code: {{ code }} then {{language}}"
        assertEquals(listOf("language", "code"), promptVariables(body))
        assertEquals("Review Kotlin code: {{ code }} then Kotlin", fillPrompt(body, mapOf("language" to "Kotlin", "code" to "  ")))
        assertEquals(emptyList<String>(), promptVariables("no variables {here}"))
    }

    @Test fun duplicateIgnoresSpacingCapsAndTheEditedCard() {
        val l = listOf(full(1, body = "Hello   World"), full(2, body = "other"))
        assertEquals(1L, findDuplicatePrompt(l, " hello world ")?.id)
        assertNull(findDuplicatePrompt(l, "hello world", excludeId = 1))
        assertNull(findDuplicatePrompt(l, "   "))
        assertNotNull(findDuplicatePrompt(l, "OTHER"))
    }

    @Test fun lastUsedLabelAndTokenEstimate() {
        assertEquals("Never copied", promptLastUsedLabel(0, 1_000))
        assertEquals("Copied 5m ago", promptLastUsedLabel(1_000_000 - 5 * 60_000L, 1_000_000))
        assertEquals("Copied 2d ago", promptLastUsedLabel(1L, 2 * 86_400_000L + 1L))
        assertEquals(0, estimatePromptTokens(""))
        assertTrue(estimatePromptTokens("x".repeat(400)) == 100)
    }

    @Test fun sortMenuOrderAndDefault() {
        assertEquals(
            listOf("Newest", "Recently used", "Most used", "A\u2013Z", "Custom"),
            PromptSort.values().map { it.label }
        )
        assertEquals(PromptSort.NEWEST, DEFAULT_PROMPT_SORT)
    }

    @Test fun savedSortIsReadByName() {
        assertEquals(PromptSort.NEWEST, promptSortFromName(null))       // fresh install
        assertEquals(PromptSort.NEWEST, promptSortFromName("garbage"))
        assertEquals(PromptSort.CUSTOM, promptSortFromName("MANUAL"))   // the old name of Custom
        for (s in PromptSort.values()) assertEquals(s, promptSortFromName(s.name))
    }

    @Test fun newestPutsTheLatestPastedPromptFirst() {
        val l = listOf(full(1, at = 1), full(2, at = 2), full(3, at = 3))
        assertEquals(listOf(3L, 2L, 1L), organizePrompts(l, sort = DEFAULT_PROMPT_SORT).map { it.id })
    }

    @Test fun customKeepsTheSavedListOrderWithNewPromptsOnTop() {
        val saved = listOf(full(3, at = 3)) + listOf(full(1, at = 1), full(2, at = 2)) // a new prompt added on top
        assertEquals(listOf(3L, 1L, 2L), organizePrompts(saved, sort = PromptSort.CUSTOM).map { it.id })
    }
}
