package com.limelight.ui.pcs

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.PairingManager.PairState
import com.limelight.ui.settings.PcChoice
import com.limelight.utils.DebugStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PcOrderTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("dalbit_pc_order", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun pc(uuid: String, name: String, state: ComputerDetails.State = ComputerDetails.State.ONLINE) =
        ComputerDetails().apply {
            this.uuid = uuid
            this.name = name
            this.state = state
            this.pairState = PairState.PAIRED
        }

    @Test
    fun `default order is alphabetical when no custom order is saved`() {
        val model = PcListModel(context)
        model.upsert(pc("u3", "Charlie"))
        model.upsert(pc("u1", "alpha"))
        model.upsert(pc("u2", "Bravo"))
        assertEquals(listOf("u1", "u2", "u3"), model.pcs.map { it.uuid })
    }

    @Test
    fun `saved custom order is restored regardless of discovery order`() {
        PcOrder.save(context, listOf("u3", "u1", "u2"))
        val model = PcListModel(context)
        model.upsert(pc("u1", "Alpha"))
        model.upsert(pc("u2", "Bravo"))
        model.upsert(pc("u3", "Charlie"))
        assertEquals(listOf("u3", "u1", "u2"), model.pcs.map { it.uuid })
    }

    @Test
    fun `newly discovered pcs are appended after saved order alphabetically`() {
        PcOrder.save(context, listOf("u2", "u1"))
        val model = PcListModel(context)
        model.upsert(pc("u4", "Zulu"))
        model.upsert(pc("u1", "Alpha"))
        model.upsert(pc("u3", "Delta"))
        model.upsert(pc("u2", "Bravo"))
        assertEquals(listOf("u2", "u1", "u3", "u4"), model.pcs.map { it.uuid })
    }

    @Test
    fun `rapid consecutive moves persist final order and ignore invalid indices`() {
        val model = PcListModel(context)
        model.upsert(pc("a", "A"))
        model.upsert(pc("b", "B"))
        model.upsert(pc("c", "C"))
        model.upsert(pc("d", "D"))

        model.move(-1, 2)
        model.move(0, 99)
        model.move(2, 2)
        model.moveBy("missing", 1)

        repeat(5) {
            model.move(0, 3)
            model.move(2, 0)
        }
        model.moveBy("d", -1)

        val expected = model.pcs.map { it.uuid }
        assertEquals(expected, PcOrder.read(context))

        val reloaded = PcListModel(context)
        listOf("c", "a", "d", "b").forEach { reloaded.upsert(pc(it, it.uppercase())) }
        assertEquals(expected, reloaded.pcs.map { it.uuid })
    }

    @Test
    fun `remove deletes uuid from saved order`() {
        PcOrder.save(context, listOf("a", "b", "c"))
        PcOrder.remove(context, "b")
        assertEquals(listOf("a", "c"), PcOrder.read(context))
        PcOrder.remove(context, "nonexistent")
        assertEquals(listOf("a", "c"), PcOrder.read(context))
    }

    @Test
    fun `dragging defers new pcs, updates existing live, and flushes cleanly`() {
        val model = PcListModel(context)
        model.upsert(pc("a", "Alpha", ComputerDetails.State.ONLINE))
        model.upsert(pc("b", "Bravo", ComputerDetails.State.ONLINE))

        model.setDragging(true)
        // New PCs discovered during drag wait until drop
        model.upsert(pc("c", "Charlie"))
        model.upsert(pc("d", "Delta"))
        assertEquals(listOf("a", "b"), model.pcs.map { it.uuid })

        // Existing PC state still updates immediately
        model.upsert(pc("a", "Alpha", ComputerDetails.State.OFFLINE))
        assertEquals(ComputerDetails.State.OFFLINE, model.find("a")?.details?.state)

        // Removing a deferred PC prevents it from appearing on flush
        model.remove("d")

        model.setDragging(false)
        assertEquals(listOf("a", "b", "c"), model.pcs.map { it.uuid })
    }

    @Test
    fun `debug pcs reorder in memory without overwriting saved user order`() {
        PcOrder.save(context, listOf("real-2", "real-1"))
        val model = PcListModel(context)
        model.upsert(pc(DebugStream.PC_UUID, "Debug 1"))
        model.upsert(pc("dalbit-debug-pc-2", "Debug 2"))
        model.move(0, 1)
        assertEquals(listOf("dalbit-debug-pc-2", DebugStream.PC_UUID), model.pcs.map { it.uuid })
        assertEquals(listOf("real-2", "real-1"), PcOrder.read(context))
    }

    @Test
    fun `corrupt json in shared preferences falls back safely`() {
        context.getSharedPreferences("dalbit_pc_order", Context.MODE_PRIVATE)
            .edit().putString("order", "{not valid json").commit()
        assertTrue(PcOrder.read(context).isEmpty())

        val model = PcListModel(context)
        model.upsert(pc("u2", "Bravo"))
        model.upsert(pc("u1", "Alpha"))
        assertEquals(listOf("u1", "u2"), model.pcs.map { it.uuid })
    }

    @Test
    fun `PcOrder sort matches settings PcChoice order`() {
        PcOrder.save(context, listOf("u3", "u1"))
        val items = listOf(
            PcChoice("u1", "Alpha", null, 0),
            PcChoice("u2", "Bravo", null, 0),
            PcChoice("u3", "Charlie", null, 0),
            PcChoice("u4", "Delta", null, 0),
        )
        val sorted = PcOrder.sort(context, items, { it.name }, { it.uuid })
        assertEquals(listOf("u3", "u1", "u2", "u4"), sorted.map { it.uuid })
    }
}
