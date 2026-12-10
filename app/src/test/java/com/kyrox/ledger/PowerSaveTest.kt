package com.kyrox.ledger

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerSaveTest {

    @After
    fun reset() {
        PowerSave.on = false
    }

    @Test
    fun tweenKeepsItsTimingWhenPowerSaveIsOff() {
        val spec = pTween<Float>(250, delayMillis = 40)
        assertEquals(250, spec.durationMillis)
        assertEquals(40, spec.delay)
    }

    @Test
    fun tweenJumpsWhenPowerSaveIsOn() {
        PowerSave.on = true
        val spec = pTween<Float>(250, delayMillis = 40)
        assertEquals(0, spec.durationMillis)
        assertEquals(0, spec.delay)
    }

    @Test
    fun springKeepsItsFeelWhenPowerSaveIsOff() {
        val spec = pSpring<Float>(dampingRatio = 0.7f, stiffness = 340f)
        assertEquals(0.7f, spec.dampingRatio, 0f)
        assertEquals(340f, spec.stiffness, 0f)
    }

    @Test
    fun springSettlesInstantlyWhenPowerSaveIsOn() {
        PowerSave.on = true
        val spec = pSpring<Float>(dampingRatio = 0.7f, stiffness = 340f)
        assertTrue(spec.stiffness >= 100_000f)
    }

    @Test
    fun pickFollowsTheSwitch() {
        assertEquals("normal", PowerSave.pick("normal", "saving"))
        PowerSave.on = true
        assertEquals("saving", PowerSave.pick("normal", "saving"))
    }
}
