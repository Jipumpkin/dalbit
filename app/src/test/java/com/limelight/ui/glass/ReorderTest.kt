package com.limelight.ui.glass

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ReorderTest {
    private class FakeCoords(
        var y: Float,
        var x: Float = 0f,
        override val size: IntSize = IntSize(400, 100),
        override var isAttached: Boolean = true,
        private val parent: LayoutCoordinates? = null,
    ) : LayoutCoordinates {
        override val providedAlignmentLines: Set<AlignmentLine> = emptySet()
        override val parentLayoutCoordinates: LayoutCoordinates? get() = parent
        override val parentCoordinates: LayoutCoordinates? get() = parent
        override fun get(alignmentLine: AlignmentLine): Int = AlignmentLine.Unspecified
        override fun windowToLocal(relativeToWindow: Offset): Offset = relativeToWindow - Offset(x, y)
        override fun localToWindow(relativeToLocal: Offset): Offset = relativeToLocal + Offset(x, y)
        override fun localToRoot(relativeToLocal: Offset): Offset = relativeToLocal + Offset(x, y)
        override fun localPositionOf(sourceCoordinates: LayoutCoordinates, relativeToSource: Offset): Offset {
            val s = sourceCoordinates as FakeCoords
            return if (s.parent === this) {
                Offset(s.x, s.y) + relativeToSource
            } else {
                Offset(s.x - x, s.y - y) + relativeToSource
            }
        }
        override fun localBoundingBoxOf(sourceCoordinates: LayoutCoordinates, clipBounds: Boolean): Rect {
            val pos = localPositionOf(sourceCoordinates, Offset.Zero)
            return Rect(pos.x, pos.y, pos.x + sourceCoordinates.size.width, pos.y + sourceCoordinates.size.height)
        }
    }

    private val idleClock = object : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R = awaitCancellation()
    }

    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
        scopes.clear()
    }

    private fun testScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + idleClock).also { scopes += it }

    private fun makeReorder(
        count: Int = 4,
        itemHeight: Int = 100,
        viewportHeight: Int = 500,
        scrollInitial: Int = 0,
        edgeTopPx: Float = 0f,
        edgeBottomPx: Float = 0f,
        uptime: () -> Long = { 1000L },
        onDraggingChange: (Boolean) -> Unit = {},
        onMove: (Int, Int) -> Unit = { _, _ -> },
    ): Triple<Reorder, FakeCoords, List<FakeCoords>> {
        val scroll = ScrollState(scrollInitial)
        val view = FakeCoords(y = 0f, size = IntSize(400, viewportHeight))
        val items = List(count) { i ->
            FakeCoords(y = i * itemHeight.toFloat(), size = IntSize(400, itemHeight), parent = view)
        }
        val scope = testScope()
        val reorder = Reorder(
            count = count,
            scroll = scroll,
            viewport = { view },
            grid = false,
            scope = scope,
            onDraggingChange = onDraggingChange,
            uptimeMs = uptime,
            onMove = onMove,
        )
        reorder.updateEdges(edgeTopPx, edgeBottomPx)
        items.forEachIndexed { i, c -> reorder.placeForTest(i, c) }
        return Triple(reorder, view, items)
    }

    @Test
    fun `twenty rapid lift-drag-drop cycles complete cleanly`() {
        val moves = mutableListOf<Pair<Int, Int>>()
        val (reorder, _, _) = makeReorder(count = 4, onMove = { f, t -> moves += f to t })
        var lastToken = 0
        repeat(20) { cycle ->
            val target = cycle % 3
            val token = reorder.lift(target)
            assertTrue("Expected strictly increasing token", token > lastToken)
            lastToken = token
            assertTrue(reorder.isDragging)
            assertTrue(reorder.drag(token, Offset(0f, if (cycle % 2 == 0) 160f else -160f)))
            reorder.drop(token)
            assertFalse(reorder.isDragging)
        }
        assertTrue("Expected moves to happen across rapid cycles", moves.isNotEmpty())
        assertTrue(moves.all { (f, t) -> f in 0..3 && t in 0..3 && f != t })
        assertEquals(0 to 2, moves.first())
    }

    @Test
    fun `multi-touch second lift and zero token calls are ignored`() {
        val moves = mutableListOf<Pair<Int, Int>>()
        val (reorder, _, _) = makeReorder(count = 4, onMove = { f, t -> moves += f to t })
        val first = reorder.lift(0)
        assertNotEquals(0, first)
        assertEquals(0, reorder.lift(1))
        assertFalse(reorder.drag(0, Offset(0f, 200f)))
        assertFalse(reorder.drag(first + 1, Offset(0f, 200f)))
        reorder.drop(0)
        reorder.cancel(0)
        assertTrue(reorder.isDragging)
        reorder.drag(first, Offset(0f, 200f))
        reorder.drop(first)
        assertFalse(reorder.isDragging)
        assertEquals(listOf(0 to 2), moves)
    }

    @Test
    fun `null or detached coordinates never throw`() {
        val (reorder, _, items) = makeReorder(count = 3)
        reorder.placeForTest(1, null)
        assertEquals(0, reorder.lift(1))
        items[0].isAttached = false
        assertEquals(0, reorder.lift(0))
        items[0].isAttached = true
        reorder.placeForTest(1, items[1])

        val token = reorder.lift(0)
        assertNotEquals(0, token)
        items[0].isAttached = false
        reorder.drag(token, Offset(0f, 150f))
        reorder.drop(token)
        assertFalse(reorder.isDragging)
    }

    @Test
    fun `cancel and cancelActive restore idle without moving`() {
        val moves = mutableListOf<Pair<Int, Int>>()
        val dragEvents = mutableListOf<Boolean>()
        val (reorder, _, _) = makeReorder(
            count = 4,
            onDraggingChange = { dragEvents += it },
            onMove = { f, t -> moves += f to t },
        )
        val t1 = reorder.lift(0)
        reorder.drag(t1, Offset(0f, 250f))
        reorder.cancel(t1)
        assertFalse(reorder.isDragging)
        assertTrue(moves.isEmpty())

        val t2 = reorder.lift(1)
        reorder.drag(t2, Offset(0f, 150f))
        reorder.cancelActive()
        assertFalse(reorder.isDragging)
        assertTrue(moves.isEmpty())
        assertEquals(listOf(true, false, true, false), dragEvents)
    }

    @Test
    fun `dispose clears active drag and notifies listener`() {
        val dragEvents = mutableListOf<Boolean>()
        val (reorder, _, _) = makeReorder(count = 3, onDraggingChange = { dragEvents += it })
        assertNotEquals(0, reorder.lift(0))
        assertTrue(reorder.isDragging)
        reorder.dispose()
        assertFalse(reorder.isDragging)
        assertEquals(listOf(true, false), dragEvents)
    }

    @Test
    fun `bidirectional auto-scroll allows scrolling back up after dragging down`() {
        // Scrollable state with maxValue > 0 so canScrollBackward/Forward report true
        val scroll = ScrollState(100)
        val view = FakeCoords(y = 0f, size = IntSize(400, 300))
        val items = List(6) { i -> FakeCoords(y = i * 100f, size = IntSize(400, 100), parent = view) }
        val scope = testScope()
        val reorder = Reorder(
            count = 6,
            scroll = scroll,
            viewport = { view },
            grid = false,
            scope = scope,
            onMove = { _, _ -> },
        )
        reorder.updateEdges(100f, 80f)
        items.forEachIndexed { i, c -> reorder.placeForTest(i, c) }
        // Simulate item 0 being dragged down (at.y > 0) past the top edge zone so the trigger re-arms
        val token = reorder.lift(0)
        reorder.drag(token, Offset(0f, 250f))
        reorder.outsideForTest()
        // Now move back up into the top edge zone while at.y is STILL > 0 (+50)
        reorder.drag(token, Offset(0f, -200f))
        assertTrue("Expected positive at.y", reorder.activeAtForTest.y > 0f)
        // With edgeTop = 100 and start = 50, outside should be negative (scroll UP)
        val outside = reorder.outsideForTest()
        assertTrue("Expected negative outside to scroll back up, got $outside", outside < 0f)
        reorder.cancel(token)
    }

    @Test
    fun `lifting item already inside top edge zone does not jump-scroll until nudged up`() {
        val scroll = ScrollState(100)
        val view = FakeCoords(y = 0f, size = IntSize(400, 400))
        // Item 0 sits at y=40 inside edgeTop=100
        val items = List(4) { i -> FakeCoords(y = 40f + i * 100f, size = IntSize(400, 100), parent = view) }
        val scope = testScope()
        val reorder = Reorder(count = 4, scroll = scroll, viewport = { view }, grid = false, scope = scope, onMove = { _, _ -> })
        reorder.updateEdges(100f, 80f)
        items.forEachIndexed { i, c -> reorder.placeForTest(i, c) }
        val token = reorder.lift(0)
        assertEquals(0f, reorder.outsideForTest(), 0.001f)
        reorder.cancel(token)
    }

    @Test
    fun `finger offset clamps to bounds so no dead-zone accumulates`() {
        val (reorder, _, _) = makeReorder(count = 3, itemHeight = 100)
        val token = reorder.lift(0)
        // Drag far past bottom (maxY is 200)
        reorder.drag(token, Offset(0f, 1000f))
        assertEquals(200f, reorder.activeAtForTest.y, 0.001f)
        // Immediately dragging up by 50 should move card immediately (no dead-zone)
        reorder.drag(token, Offset(0f, -50f))
        assertEquals(150f, reorder.activeAtForTest.y, 0.001f)
        reorder.cancel(token)
    }

    @Test
    fun `wasJustDropped guards accidental taps briefly after drop`() {
        var now = 1000L
        val (reorder, _, _) = makeReorder(count = 3, uptime = { now })
        assertFalse(reorder.wasJustDropped())
        val token = reorder.lift(0)
        assertTrue(reorder.wasJustDropped())
        reorder.drop(token)
        assertTrue(reorder.wasJustDropped(180L))
        now += 179L
        assertTrue(reorder.wasJustDropped(180L))
        now += 2L
        assertFalse(reorder.wasJustDropped(180L))
    }
}
