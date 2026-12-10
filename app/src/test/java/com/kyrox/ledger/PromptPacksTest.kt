package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptPacksTest {
    private val own = PromptCard(1, "Mine", "my own prompt", createdAt = 1L)

    @Test fun everyPackPromptIsWellFormed() {
        val ids = PROMPT_PACKS.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        PROMPT_PACKS.forEach { pack ->
            assertTrue(pack.prompts.size in 1..10)
            pack.prompts.forEach { (title, body) ->
                assertTrue(title.isNotBlank() && title.length <= PROMPT_TITLE_MAX)
                assertTrue(body.isNotBlank() && body.length <= PROMPT_BODY_MAX)
                // every {{...}} in a pack prompt is a variable name the fill sheet can read
                assertEquals(body.count { it == '{' }, body.count { it == '}' })
                assertTrue(promptVariables(body).size <= 6)
            }
        }
    }

    @Test fun installAddsThePackAtTheEndWithFreshIds() {
        val pack = promptPackById("coding")!!
        val out = installPack(listOf(own), pack, 1000L)
        assertEquals(1 + pack.prompts.size, out.size)
        assertEquals(out.map { it.id }.toSet().size, out.size)
        assertTrue(out.drop(1).all { it.pack == "coding" && it.title.isNotBlank() })
        assertEquals(own, out.first())
    }

    @Test fun installingTwiceDoesNothing() {
        val pack = promptPackById("image")!!
        val once = installPack(emptyList(), pack, 1L)
        assertTrue(installPack(once, pack, 2L) === once)
    }

    @Test fun removeKeepsEditedAndOwnPrompts() {
        val pack = promptPackById("video")!!
        val installed = installPack(listOf(own), pack, 1L)
        val edited = installed.map { if (it.pack == "video" && it.id == installed[1].id) it.copy(pack = "") else it }
        val out = removePack(edited, "video")
        assertEquals(listOf(own.id, installed[1].id), out.map { it.id })
        assertTrue(installedPackIds(out).isEmpty())
    }

    @Test fun allShowsOwnPromptsAndPackPillShowsThePack() {
        val list = installPack(listOf(own), promptPackById("study")!!, 1L)
        assertEquals(listOf("Mine"), organizePrompts(list).map { it.title })
        val inPack = organizePrompts(list, filter = PROMPT_FILTER_PACK + "study")
        assertEquals(promptPackById("study")!!.prompts.size, inPack.size)
        assertFalse(inPack.any { it.pack.isEmpty() })
        // a search looks in the packs too
        assertTrue(organizePrompts(list, query = "flashcards").isNotEmpty())
    }

    @Test fun packSurvivesJsonRoundTrip() {
        val list = installPack(listOf(own), promptPackById("work")!!, 1L)
        assertEquals(list.map { it.pack }, promptsFromJson(promptsToJson(list)).map { it.pack })
    }
}
