package com.kyrox.ledger

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoSlotsTest {
    @Test fun everyStateAppearsAndLowRatedAccountsExist() {
        repeat(200) { seed ->
            val slots = DemoData.demoSlots(Random(seed), 12 + seed % 4)
            assertTrue(slots.count { it.tier == DemoData.DemoTier.LOW } >= 4)
            assertEquals(1, slots.count { it.special == DemoData.DemoSpecial.NOT_IN_USE })
            assertEquals(2, slots.count { it.special == DemoData.DemoSpecial.COOLING })
            assertEquals(1, slots.count { it.special == DemoData.DemoSpecial.OPEN_RUN })
            assertEquals(1, slots.count { it.special == DemoData.DemoSpecial.IDLE })
        }
    }

    @Test fun lowAccountsRateLowAndHighAccountsRateHigh() {
        val r = Random(7)
        fun power(t: DemoData.DemoTier) = powerOf((1..5).map { DemoData.demoRating(r, t, 1L, it.toLong(), it * 1000L) })!!.value
        repeat(50) {
            assertTrue(power(DemoData.DemoTier.LOW) <= 2.0)
            assertTrue(power(DemoData.DemoTier.MID) in 3.0..4.0)
            assertTrue(power(DemoData.DemoTier.HIGH) >= 4.0)
        }
    }
}
