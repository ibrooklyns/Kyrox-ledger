package com.kyrox.ledger

import org.junit.Assert.*
import org.junit.Test

class RelayTest {
    @Test fun skillCsvRoundTripAndUnknownNames() {
        assertEquals(setOf(Skill.CODE, Skill.MEDIA), skillsFromCsv("CODE,UNKNOWN,MEDIA"))
        assertEquals(emptySet<Skill>(), skillsFromCsv(""))
        assertEquals("CODE,MEDIA", skillsToCsv(setOf(Skill.MEDIA, Skill.CODE)))
    }

    @Test fun checkpointLimitKeepsNewestTwenty() {
        val rows = (1L..25L).map { Checkpoint(it, 1, null, Provider.CLAUDE, it, "checkpoint-$it") }
        val retained = newestCheckpointsPerThread(rows)
        assertEquals(20, retained.size)
        assertEquals(25L, retained.maxOf { it.id })
        assertEquals(6L, retained.minOf { it.id })
    }
}
