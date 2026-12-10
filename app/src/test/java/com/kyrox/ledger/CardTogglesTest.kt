package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardTogglesTest {
    @Test fun everyPartHasItsOwnBitAndAllCoversThem() {
        val bits = CardPart.entries.map { it.bit }
        assertEquals(bits.size, bits.toSet().size)
        assertEquals(bits.sum(), CardToggles.ALL)
    }

    @Test fun powerTabIsOnByDefaultAndSwitchesOffAlone() {
        val all = CardToggles()
        assertTrue(all.shows(CardPart.RATING))
        val off = all.with(CardPart.RATING, false)
        assertFalse(off.shows(CardPart.RATING))
        assertTrue(off.shows(CardPart.AVATAR))
    }

    @Test fun hidingTheAvatarKeepsThePowerTab() {
        val t = CardToggles().with(CardPart.AVATAR, false)
        assertTrue(t.shows(CardPart.RATING))
    }
}
