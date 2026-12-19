package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.SourceRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * ED-10 on the join screen (v1.2 part 2): Preview shows the committed join as the picture it will be saved as, never a
 * pending cut; it is off while a cut is pending or the "Trim empty space" panel is open; opening and closing it change
 * nothing in the join or its history.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PreviewStateTest {
    @Before
    fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun reset() = Dispatchers.resetMain()

    private class NoPreviews : Imaging by GridImaging(emptyMap()) {
        override suspend fun loadPreview(source: SourceRef, maxLongSide: Int): Preview = throw IllegalStateException("none in a JVM test")
    }

    private val doc = TestDocs.doc(4, JoinGrid(2, 2))

    @Test
    fun previewShowsTheCommittedJoinAndChangesNothing() {
        val vm = JoinViewModel(testServices(NoPreviews()), History.of(doc))
        vm.setBackground(0xFF000000.toInt())
        val committed = vm.committed
        val h = vm.historyState
        assertTrue(vm.canPreview)
        vm.openPreview()
        assertTrue(vm.previewOpen)
        val e = vm.joinEditDoc()
        val src = e.source as SourceRef.Join
        assertEquals("the committed join", committed, src.doc)
        assertEquals("laid out as it is saved (the capped layout)", layout(committed), src.layout)
        assertEquals("identity geometry, as JN-5 hands it to the editor", Geometry.identity(src.size), e.geometry)
        assertEquals("output = the canvas", layout(committed).canvas, e.outputPixelSize())
        assertSame("one value per committed doc", e, vm.joinEditDoc())
        vm.closePreview()
        assertFalse(vm.previewOpen)
        assertEquals(committed, vm.committed)
        assertEquals("the history is unchanged", h, vm.historyState)
    }

    @Test
    fun previewIsOffWhileACutIsPendingOrThePanelIsOpenAndNeverShowsTheCut() {
        val vm = JoinViewModel(testServices(NoPreviews()), History.of(doc))
        val h = HandlePlacement.place(vm.committed, vm.layoutOf(vm.committed), Affine.IDENTITY, 2f, null)
            .first { it.kind == HandleKind.SEAM && it.cell == 0 && it.edge == Edge.RIGHT }
        assertTrue(vm.beginCut(h, h.centre, 0.0, 2f))
        vm.dragCut(-80.0)
        assertFalse("off during the drag", vm.canPreview)
        vm.openPreview()
        assertFalse("and does nothing", vm.previewOpen)
        vm.endCut()
        assertTrue(vm.cutWaiting)
        assertFalse("off while the cut waits", vm.canPreview)
        assertEquals("the join's picture has no part of the pending cut", doc, (vm.joinEditDoc().source as SourceRef.Join).doc)
        vm.dropCut()
        assertTrue(vm.canPreview)
        vm.panel = EmptyPanel()
        assertFalse("off with the panel open", vm.canPreview)
        vm.panel = null
        assertTrue(vm.canPreview)
    }
}
