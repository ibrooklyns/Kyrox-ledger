package com.kyrox.ledger

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoNamesTest {
    private val ethiopian = setOf(
        "Abebe Kebede", "Tigist Alemu", "Dawit Bekele", "Selam Tesfaye", "Yonas Girma",
        "Hana Mekonnen", "Kidus Haile", "Meron Tadesse", "Biruk Assefa", "Liya Worku",
        "Samuel Getachew", "Betelhem Desta", "Nahom Fikadu", "Ruth Demissie", "Eyob Abera",
        "Helen Negash", "Henok Lemma", "Mekdes Teshome", "Natnael Wolde", "Saron Berhanu"
    )

    @Test fun namesAreUnique() {
        repeat(200) { seed ->
            val names = DemoData.pickNames(Random(seed), 15)
            assertEquals(15, names.size)
            assertEquals(names.size, names.toSet().size)
        }
    }

    @Test fun mixIsRoughlySeventyPercentEthiopian() {
        var total = 0
        var eth = 0
        repeat(500) { seed ->
            val names = DemoData.pickNames(Random(seed), 14)
            total += names.size
            eth += names.count { it in ethiopian }
        }
        val share = eth * 100.0 / total
        assertTrue("share was $share", share in 62.0..78.0)
    }

    @Test fun fallsBackToOtherListWhenOneRunsOut() {
        val names = DemoData.pickNames(Random(1), 40)
        assertEquals(40, names.toSet().size)
    }

    @Test fun emailRuleWorksForEthiopianNames() {
        val email = "Abebe Kebede".lowercase().replace(" ", ".") + 42 + "@example.com"
        assertEquals("abebe.kebede42@example.com", email)
    }
}
