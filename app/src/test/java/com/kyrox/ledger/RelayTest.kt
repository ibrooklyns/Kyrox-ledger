package com.kyrox.ledger

import org.junit.Assert.*
import org.junit.Test

class RelayTest {
    private fun thread() = WorkThread(
        id = 1, title = "Website refresh", nextStep = "Implement the checkout test",
        createdAt = 1, updatedAt = 2, briefGoal = "Ship a stable checkout",
        briefDecisions = "Keep the existing payment API", briefState = "The UI is complete"
    )

    @Test fun skillCsvRoundTripAndUnknownNames() {
        assertEquals(setOf(Skill.CODE, Skill.MEDIA), skillsFromCsv("CODE,UNKNOWN,MEDIA"))
        assertEquals(emptySet<Skill>(), skillsFromCsv(""))
        assertEquals("CODE,MEDIA", skillsToCsv(setOf(Skill.MEDIA, Skill.CODE)))
    }

    @Test fun emptyBriefSectionsAreOmitted() {
        val t = thread().copy(briefGoal = "", briefDecisions = "", briefState = "")
        val text = buildRelayPrompt(t, emptyList(), Provider.CHATGPT, null, RelayLength.FULL)
        assertFalse(text.contains("GOAL\n"))
        assertFalse(text.contains("DECISIONS MADE"))
        assertFalse(text.contains("CURRENT STATE"))
        assertFalse(text.contains("LAST CHECKPOINT"))
    }

    @Test fun promptDoesNotIncludeAccountIdentity() {
        val checkpoint = Checkpoint(1, 1, 9, Provider.CLAUDE, 1_700_000_000_000, "Resume the work")
        val prompt = buildRelayPrompt(thread(), listOf(checkpoint), Provider.CHATGPT, Provider.CLAUDE, RelayLength.FULL)
        assertFalse(prompt.contains("private@example.com"))
        assertFalse(prompt.contains("David's Claude account"))
    }

    @Test fun newestCheckpointSurvivesAndOlderOnesAreTrimmedFirst() {
        val cps = (1..5).map { Checkpoint(it.toLong(), 1, null, Provider.CLAUDE, it.toLong(), "old-$it " + "x".repeat(1700)) }
        val result = buildRelayPromptResult(thread(), cps, Provider.CHATGPT, null, RelayLength.SHORT)
        assertTrue(result.trimmed)
        assertTrue(result.text.contains("old-5"))
        assertFalse(result.text.contains("old-1"))
    }

    @Test fun normalPromptFitsBothBudgets() {
        for (length in RelayLength.values()) {
            val result = buildRelayPromptResult(thread(), listOf(
                Checkpoint(1, 1, null, Provider.CLAUDE, 1, "x".repeat(400))
            ), Provider.CHATGPT, null, length)
            assertTrue(result.text.length <= length.budget)
        }
    }

    @Test fun checkpointLimitKeepsNewestTwenty() {
        val rows = (1L..25L).map { Checkpoint(it, 1, null, Provider.CLAUDE, it, "checkpoint-$it") }
        val retained = newestCheckpointsPerThread(rows)
        assertEquals(20, retained.size)
        assertEquals(25L, retained.maxOf { it.id })
        assertEquals(6L, retained.minOf { it.id })
    }
}
