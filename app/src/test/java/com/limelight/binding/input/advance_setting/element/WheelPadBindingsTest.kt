package com.limelight.binding.input.advance_setting.element

import org.junit.Assert.assertEquals
import org.junit.Test

class WheelPadBindingsTest {

    @Test fun loadsLegacyPipeNamesAndResizesBetweenTwoAndSixteen() {
        val loaded = WheelPadBindings.load("k51|Up,k32|Right,k47|Down,k29|Left", names = null, count = 4)
        assertEquals(listOf("k51", "k32", "k47", "k29"), loaded.values)
        assertEquals(listOf("Up", "Right", "Down", "Left"), loaded.names)

        WheelPadBindings.resize(loaded.values, loaded.names, 8)
        assertEquals(8, loaded.values.size)
        assertEquals(8, loaded.names.size)
        assertEquals("null", loaded.values[7])
        assertEquals("", loaded.names[7])

        WheelPadBindings.resize(loaded.values, loaded.names, 2)
        assertEquals(listOf("k51", "k32"), loaded.values)
        assertEquals(listOf("Up", "Right"), loaded.names)

        WheelPadBindings.resize(loaded.values, loaded.names, 16)
        assertEquals(16, loaded.values.size)
        assertEquals(16, loaded.names.size)
    }

    @Test fun extraNamesListOverridesLegacyInlineNames() {
        val loaded = WheelPadBindings.load("k51|Old,k32", names = listOf("New", "Two"), count = 2)
        assertEquals(listOf("k51", "k32"), loaded.values)
        assertEquals(listOf("New", "Two"), loaded.names)
    }
}
