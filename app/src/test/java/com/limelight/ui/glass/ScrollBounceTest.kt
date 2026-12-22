package com.limelight.ui.glass

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource.Companion.SideEffect
import androidx.compose.ui.input.nestedscroll.NestedScrollSource.Companion.UserInput
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollBounceTest {
    private val bounce = ScrollBounce().apply { size = IntSize(1000, 1000) }
    private val atEnd: (Offset) -> Offset = { Offset.Zero }
    private val free: (Offset) -> Offset = { it }

    @Test fun scrollingInTheMiddleDoesNotMoveTheContent() {
        assertEquals(Offset(0f, -40f), bounce.applyToScroll(Offset(0f, -40f), UserInput, free))
        assertEquals(0f, bounce.offset)
    }

    @Test fun pullingFurtherMovesTheContentLessAndLess() {
        // 0.55 x d / (d + 0.55 x), for a list 1000 high
        for (expected in listOf(-99.1f, -180.3f, -248.1f)) {
            bounce.applyToScroll(Offset(0f, -200f), UserInput, atEnd)
            assertEquals(expected, bounce.offset, 0.1f)
        }
        repeat(200) { bounce.applyToScroll(Offset(0f, -500f), UserInput, atEnd) }
        assertTrue(bounce.offset in -1000f..-950f)
    }

    @Test fun goingBackClosesTheGapBeforeScrolling() {
        bounce.applyToScroll(Offset(-20f, 0f), UserInput, atEnd)
        var scrolled = 0f
        val used = bounce.applyToScroll(Offset(100f, 0f), UserInput) { scrolled = it.x; it }
        assertEquals(0f, bounce.offset)
        assertTrue(scrolled in 1f..99f)
        assertEquals(100f, used.x, 0.01f)
    }

    @Test fun stepSizeDoesNotMatter() {
        val fine = ScrollBounce().apply { size = IntSize(1000, 1000) }
        bounce.applyToScroll(Offset(0f, 200f), UserInput, atEnd)
        bounce.applyToScroll(Offset(0f, -100f), UserInput, atEnd)
        repeat(20) { fine.applyToScroll(Offset(0f, 10f), UserInput, atEnd) }
        repeat(10) { fine.applyToScroll(Offset(0f, -10f), UserInput, atEnd) }
        assertEquals(fine.offset, bounce.offset, 0.1f)
        assertEquals(52.1f, bounce.offset, 0.1f)
    }

    @Test fun aFlingIsNotAPull() {
        bounce.applyToScroll(Offset(0f, -40f), SideEffect, atEnd)
        assertEquals(0f, bounce.offset)
    }
}
