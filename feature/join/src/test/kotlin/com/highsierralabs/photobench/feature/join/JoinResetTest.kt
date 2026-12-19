package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.SessionCodec
import com.highsierralabs.photobench.core.model.SourceRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** ED-9 on the join screen (v1.1): Reset gives the join as first laid out, as one step that Undo takes back. */
@OptIn(ExperimentalCoroutinesApi::class)
class JoinResetTest {
    @Before
    fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun reset() = Dispatchers.resetMain()

    /** An Imaging whose previews never load but whose requests are recorded (keys). */
    private class Recording : Imaging by GridImaging(emptyMap()) {
        val asked = ArrayList<String>()
        override suspend fun loadPreview(source: SourceRef, maxLongSide: Int): Preview {
            asked += (source as SourceRef.File).key
            throw IllegalStateException("no previews in a JVM test")
        }
    }

    private val first = TestDocs.doc(4, JoinGrid(2, 2))

    /** Every kind of change the screen commits, one after another. */
    private fun editEverything(vm: JoinViewModel) {
        vm.move(0, 2)
        val l = vm.layoutOf(vm.committed)
        vm.commit(TrimDrag(vm.committed, 1, Edge.RIGHT, l).update(-40.0))
        vm.previewGap(30)
        vm.commitProposal()
        vm.setBorder(true)
        vm.setBackground(0xFF000000.toInt())
        vm.commit(JoinReducer.add(vm.committed, listOf(TestDocs.ref(20, 500, 300))).doc)
        vm.setLayout(JoinGrid(3, 2))
        vm.select(3)
        vm.removeSelected()
        vm.commit(JoinReducer.replace(vm.committed, 0, TestDocs.ref(21, 300, 500)))
        vm.select(1)
        vm.startSwap()
        vm.swapWith(0)
    }

    @Test
    fun resetGivesTheFirstJoinAndUndoTakesItBack() {
        val imaging = Recording()
        val vm = JoinViewModel(testServices(imaging), History.of(first))
        assertFalse("nothing to reset at the start", vm.canReset)
        editEverything(vm)
        val edited = vm.committed
        assertNotEquals(first, edited)
        assertTrue(edited.cells.any { it.source.key == TestDocs.ref(21, 1, 1).key })
        assertTrue(vm.canReset)
        val steps = vm.historyState.past.size
        val askedBefore = imaging.asked.size
        vm.reset()
        assertEquals("Reset gives the join as first laid out", first, vm.committed)
        assertEquals("one step", steps + 1, vm.historyState.past.size)
        assertFalse("nothing to reset after a reset", vm.canReset)
        assertTrue(vm.historyState.canUndo)
        assertFalse("the future is cleared", vm.historyState.canRedo)
        assertEquals(first, vm.history.value.present)
        // The pictures removed or replaced since come back with their stored files: their previews are asked for again.
        val askedAfter = imaging.asked.drop(askedBefore)
        for (c in first.cells) assertTrue("preview of ${c.source.key} asked for after Reset: $askedAfter", c.source.key in askedAfter)
        vm.undo()
        assertEquals("Undo after Reset gives the edited join", edited, vm.committed)
        assertTrue(vm.canReset)
        vm.redo()
        assertEquals(first, vm.committed)
        // Reset again from there does nothing.
        val h = vm.historyState
        vm.reset()
        assertEquals(h, vm.historyState)
    }

    @Test
    fun resetDropsAGestureInProgressAndLeavesSelectionOfAPictureStillThere() {
        val vm = JoinViewModel(testServices(Recording()), History.of(first))
        vm.previewGap(20)
        vm.commitProposal()
        vm.select(1)
        // v1.2 (JN-9): a trim handle's drag is a pending cut, during which Reset is off and does nothing.
        val h = JoinHandle(HandleKind.CROP, 1, Edge.RIGHT, com.highsierralabs.photobench.core.model.Vec2.ZERO, true, 20.0)
        assertTrue(vm.beginCut(h, com.highsierralabs.photobench.core.model.Vec2.ZERO, 0.0, 1f))
        vm.dragCut(-30.0)
        assertFalse("Reset is off while a cut is made", vm.canReset)
        vm.reset()
        assertEquals("and does nothing then", 20, vm.committed.gap)
        vm.endCut()
        vm.dropCut()
        // A gesture in progress that Reset does drop: the gap slider held.
        vm.previewGap(45)
        vm.reset()
        assertEquals(first, vm.committed)
        assertEquals(null, vm.proposal)
        assertEquals(null, vm.cut)
        assertEquals(1, vm.selectedIndex)
    }

    @Test
    fun resetIsOffWhileThePanelIsOpen() {
        val vm = JoinViewModel(testServices(Recording()), History.of(first))
        vm.previewGap(20)
        vm.commitProposal()
        assertTrue(vm.canReset)
        vm.panel = EmptyPanel()
        assertFalse("off while Trim empty space is open", vm.canReset)
        vm.reset()
        assertEquals("and does nothing then", 20, vm.committed.gap)
        vm.panel = null
        assertTrue(vm.canReset)
    }

    @Test
    fun aRestoredHistoryStillResetsToTheJoinAsFirstLaidOut() {
        // What the app persists and restores after process death (SessionCodec, History.restore).
        val vm = JoinViewModel(testServices(Recording()), History.of(first))
        editEverything(vm)
        vm.undo()
        val restored = SessionCodec.decodeJoinHistory(SessionCodec.encodeJoinHistory(vm.history.value))
        assertEquals(vm.history.value, restored)
        assertEquals("the restored history's first value is the first join", first, restored.first)
        val again = JoinViewModel(testServices(Recording()), restored)
        assertTrue(again.canReset)
        again.reset()
        assertEquals(first, again.committed)
        assertEquals(layout(first), again.layoutOf(again.committed))
    }
}
