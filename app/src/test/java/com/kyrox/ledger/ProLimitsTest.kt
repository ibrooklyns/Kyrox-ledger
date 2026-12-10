package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProLimitsTest {
    private fun acc(id: Long, p: Provider) = Account(id, "a$id", "a$id@x.com", provider = p)

    @Test fun thirdAccountOnSameServiceNeedsPro() {
        val list = listOf(acc(1, Provider.CLAUDE), acc(2, Provider.CLAUDE))
        assertNotNull(ProLimits.blockReason(list, Provider.CLAUDE, pro = false))
        assertNull(ProLimits.blockReason(list, Provider.CLAUDE, pro = true))
        assertNull(ProLimits.blockReason(list, Provider.GEMINI, pro = false))
    }

    @Test fun sixthServiceNeedsPro() {
        val ps = listOf(Provider.CLAUDE, Provider.CHATGPT, Provider.GEMINI, Provider.DEEPSEEK, Provider.GROK)
        val list = ps.mapIndexed { i, p -> acc(i + 1L, p) }
        assertNotNull(ProLimits.blockReason(list, Provider.COPILOT, pro = false))
        assertNull(ProLimits.blockReason(list, Provider.CLAUDE, pro = false))
        assertNull(ProLimits.blockReason(list, Provider.COPILOT, pro = true))
    }

    @Test fun movingAnAccountDoesNotCountItself() {
        val list = listOf(acc(1, Provider.CLAUDE), acc(2, Provider.GEMINI), acc(3, Provider.GEMINI))
        assertNotNull(ProLimits.blockReason(list, Provider.GEMINI, pro = false, movingId = 1))
        assertNull(ProLimits.blockReason(list, Provider.CLAUDE, pro = false, movingId = 2))
    }

    @Test fun overLimitDataIsOnlyReported() {
        val list = listOf(acc(1, Provider.CLAUDE), acc(2, Provider.CLAUDE), acc(3, Provider.CLAUDE))
        assertTrue(ProLimits.overFree(list))
        assertEquals(3, list.size)
        assertFalse(ProLimits.overFree(list.take(2)))
    }

    @Test fun lockedAccentFallsBackToAuto() {
        assertEquals(0, ProLimits.effective(AccentPick(index = 4), pro = false).index)
        assertEquals(4, ProLimits.effective(AccentPick(index = 4), pro = true).index)
        assertEquals(1, ProLimits.effective(AccentPick(index = 1), pro = false).index)
        assertEquals(0, ProLimits.effective(AccentPick(index = ACCENT_CUSTOM), pro = false).index)
    }
}
