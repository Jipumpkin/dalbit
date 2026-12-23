package com.limelight.binding.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AimTriggerTest {
    private fun AimTrigger.after(vararg values: Float) = values.map { update(it); isOn }

    @Test
    fun onWhileHeld() {
        assertEquals(listOf(false, true, true, false), AimTrigger().after(0.1f, 0.2f, 1f, 0.15f))
    }

    @Test
    fun eachPullFlips() {
        val trigger = AimTrigger().apply { toggles = true }
        assertEquals(listOf(true, true, false, false), trigger.after(1f, 0f, 1f, 0f))
    }

    @Test
    fun restingAtTheEdgeFlipsOnce() {
        val trigger = AimTrigger().apply { toggles = true }
        assertEquals(listOf(true, true, true, true), trigger.after(0.21f, 0.19f, 0.21f, 0.18f))
    }

    @Test
    fun turnsOffWithTheSettingAndTheStream() {
        val trigger = AimTrigger().apply { toggles = true }
        trigger.after(1f, 0f)
        assertTrue(trigger.isOn)
        trigger.reset()
        assertFalse(trigger.isOn)
        trigger.after(1f, 0f)
        trigger.toggles = false
        assertFalse(trigger.isOn)
    }
}
