package com.kyrox.ledger

import org.junit.Assert.*
import org.junit.Test

class SkillTest {
    @Test fun skillCsvRoundTripAndUnknownNames() {
        assertEquals(setOf(Skill.CODE, Skill.MEDIA), skillsFromCsv("CODE,UNKNOWN,MEDIA"))
        assertEquals(emptySet<Skill>(), skillsFromCsv(""))
        assertEquals("CODE,MEDIA", skillsToCsv(setOf(Skill.MEDIA, Skill.CODE)))
    }
}
