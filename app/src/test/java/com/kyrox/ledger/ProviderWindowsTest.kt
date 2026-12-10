package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderWindowsTest {
    private fun account(provider: Provider) = Account(id = 1, name = "a", email = "a@b.c", provider = provider)

    @Test fun roundTrip() {
        val m = mapOf(Provider.CHATGPT to 180, Provider.CLAUDE to 300)
        assertEquals(m, ProviderWindows.parse(ProviderWindows.serialize(m)))
    }

    @Test fun badEntriesAreDropped() {
        assertEquals(mapOf(Provider.GEMINI to 120), ProviderWindows.parse("NOPE:60,GEMINI:120,CLAUDE:x,,CURSOR"))
    }

    @Test fun overrideWinsOverDefault() {
        val o = mapOf(Provider.CHATGPT to 180)
        assertEquals(180, windowFor(account(Provider.CHATGPT), 300, o))
        assertEquals(300, windowFor(account(Provider.CLAUDE), 300, o))
    }

    @Test fun outOfRangeIsClamped() {
        assertEquals(MAX_WINDOW_MINUTES, windowFor(account(Provider.CHATGPT), 300, mapOf(Provider.CHATGPT to 5000)))
    }
}

class NoWindowTest {
    private fun account(provider: Provider) = Account(id = 1, name = "a", email = "a@b.c", provider = provider)
    private val off = mapOf(Provider.GROK to NO_WINDOW)

    @Test fun offSurvivesSaveAndLoad() {
        assertEquals(off, ProviderWindows.parse(ProviderWindows.serialize(off)))
    }

    @Test fun offServiceSchedulesNoReset() {
        assertEquals(NO_WINDOW, checkInMinutes(account(Provider.GROK), 300, off))
        assertEquals(300, checkInMinutes(account(Provider.CLAUDE), 300, off))
    }

    @Test fun offServiceStillHasALengthForCountdownMaths() {
        assertEquals(300, windowFor(account(Provider.GROK), 300, off))
    }
}
