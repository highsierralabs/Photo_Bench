package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Trim
import com.highsierralabs.photobench.core.model.Vec2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JN-9 (v1.2), architecture.md §12.3: cut, then confirm. A drag on a trim handle changes no cell and nothing in the
 * history; the lift leaves a pending cut; the checkmark gives the same doc as a v1.1 trim of that amount, as one step; X,
 * Back and Undo leave the doc as it was; the controls that change the join are off meanwhile; a drag back to the edge
 * leaves nothing pending.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CutTest {
    @Before
    fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun reset() = Dispatchers.resetMain()

    private class NoPreviews : Imaging by GridImaging(emptyMap()) {
        override suspend fun loadPreview(source: SourceRef, maxLongSide: Int): Preview = throw IllegalStateException("none in a JVM test")
    }

    private val density = 2f

    /** A row of 1200x800 and 600x900, a 2x2 for the grid cases. */
    private val row: JoinDoc = TestDocs.doc(2, JoinGrid(1, 2))

    private fun vmOf(doc: JoinDoc = row) = JoinViewModel(testServices(NoPreviews()), History.of(doc))

    /** The handle the screen shows for (kind, cell, edge) at canvas scale 1 (the viewport's map as the identity). */
    private fun handle(vm: JoinViewModel, kind: HandleKind, cell: Int, edge: Edge): JoinHandle =
        HandlePlacement.place(vm.committed, vm.layoutOf(vm.committed), Affine.IDENTITY, density, vm.selectedIndex)
            .first { it.kind == kind && it.cell == cell && it.edge == edge }

    /** As GestureController.start: the handle's point on the edge (its centre less the inset), canvas px at scale 1. */
    private fun anchorOf(h: JoinHandle): Vec2 = h.centre - inward(h.edge) * (HandlePlacement.INSET_DP * density).toDouble()

    private fun begin(vm: JoinViewModel, h: JoinHandle) = assertTrue(vm.beginCut(h, anchorOf(h), 0.0, density))

    @Test
    fun aDragChangesNoCellAndNothingInTheHistory() {
        val vm = vmOf()
        val l0 = vm.layoutOf(vm.committed)
        val h0 = vm.history.value
        begin(vm, handle(vm, HandleKind.SEAM, 0, Edge.RIGHT))
        for (d in listOf(-10.0, -60.0, -140.0, -90.0)) {
            vm.dragCut(d)
            assertEquals("the frame is the committed layout at $d", l0, vm.display.frame)
            assertEquals("what is drawn is the committed layout at $d", l0, vm.display.drawn)
            assertEquals(l0, vm.layoutOf(vm.shown))
            assertSame("nothing in the history at $d", h0, vm.history.value)
            assertTrue(vm.locked)
        }
        val c = vm.cut
        assertNotNull(c)
        assertTrue("a cut of 90 canvas px: ${c!!.amount}", c.amount > 0)
        assertFalse("no buttons while the finger is down", vm.cutWaiting)
    }

    @Test
    fun theCheckmarkGivesTheV11TrimOfThatAmountAsOneStep() {
        for ((doc, edge, delta) in listOf(
            Triple(row, Edge.RIGHT, -90.0),
            // Fill grids cut their window, not the plain trim (v1.2 review, finding 1: CutReviewTest).
            Triple(TestDocs.doc(4, JoinGrid(2, 2), GridMode.TIGHT), Edge.BOTTOM, -70.0),
            Triple(TestDocs.doc(4, JoinGrid(2, 2), GridMode.FIT), Edge.LEFT, 55.0),
        )) {
            val vm = vmOf(doc)
            val l0 = vm.layoutOf(doc)
            val kind = if (edge == Edge.LEFT) HandleKind.END else HandleKind.SEAM
            begin(vm, handle(vm, kind, 0, edge))
            vm.dragCut(delta)
            vm.endCut()
            assertTrue("the lift leaves the cut pending", vm.cutWaiting)
            assertEquals("still nothing committed", doc, vm.committed)
            val steps = vm.historyState.past.size
            vm.applyCut()
            val v11 = TrimDrag(doc, 0, edge, l0).update(delta)
            assertEquals("$edge: the same doc as a v1.1 trim of $delta", v11, vm.committed)
            assertTrue("$edge: the trim went in", vm.committed.cells[0].trim.of(edge) > 0)
            assertEquals("one step", steps + 1, vm.historyState.past.size)
            assertNull(vm.cut)
            assertFalse(vm.locked)
            vm.undo()
            assertEquals("Undo gives the join before the cut", doc, vm.committed)
        }
    }

    @Test
    fun xBackAndUndoLeaveTheDocAsItWas() {
        val vm = vmOf()
        vm.setBackground(0xFF000000.toInt())
        val doc = vm.committed
        val steps = vm.historyState.past.size
        var left = 0
        for (how in listOf("X", "Back", "Undo")) {
            begin(vm, handle(vm, HandleKind.SEAM, 0, Edge.RIGHT))
            vm.dragCut(-80.0)
            vm.endCut()
            assertTrue(vm.cutWaiting)
            assertTrue("$how: Undo is offered with a cut pending", vm.canUndo)
            when (how) {
                "X" -> vm.dropCut()
                "Back" -> vm.back { left++ }
                else -> vm.undo()
            }
            assertNull("$how drops the cut", vm.cut)
            assertEquals("$how: the doc as it was (the colour step before stays)", doc, vm.committed)
            assertEquals("$how: no step added or undone", steps, vm.historyState.past.size)
        }
        assertEquals("Back with a cut pending stays on the screen", 0, left)
        vm.back { left++ }
        assertEquals("Back without one leaves", 1, left)
    }

    @Test
    fun theControlsThatChangeTheJoinAreOffWhileACutIsPending() {
        val vm = vmOf(TestDocs.doc(3, JoinGrid(1, 3)))
        vm.previewGap(20)
        vm.commitProposal()
        vm.undo()
        assertTrue(vm.canRedo)
        vm.select(1)
        begin(vm, handle(vm, HandleKind.CROP, 1, Edge.TOP))
        vm.dragCut(40.0)
        vm.endCut()
        val doc = vm.committed
        val h = vm.historyState
        assertTrue(vm.locked)
        assertFalse(vm.canRedo)
        assertFalse(vm.canReset)
        assertFalse(vm.canNext)
        assertFalse(vm.canPreview)
        assertTrue("Undo drops the cut", vm.canUndo)
        var handed = false
        vm.setLayout(JoinGrid(3, 1))
        vm.setMode(GridMode.FIT)
        vm.setBackground(0xFF000000.toInt())
        vm.setBorder(true)
        vm.previewGap(30)
        assertNull("no gap proposal", vm.proposal)
        vm.commitProposal()
        vm.select(2)
        assertEquals("the selection stays", 1, vm.selectedIndex)
        vm.startSwap()
        assertFalse(vm.swapMode)
        vm.swapWith(0)
        vm.move(0, 2)
        vm.removeSelected()
        vm.resetSelectedCrop()
        vm.openPanel()
        assertNull("no Trim empty space", vm.panel)
        vm.redo()
        vm.reset()
        vm.next { handed = true }
        assertFalse("Next hands nothing over", handed)
        assertFalse("no fill drag", vm.beginFill(0))
        assertFalse("no second cut on another handle", vm.beginCut(handle0(vm), Vec2.ZERO, 0.0, density))
        assertEquals("the join is unchanged", doc, vm.committed)
        assertEquals("the history is unchanged", h, vm.historyState)
        assertNotNull("the cut still waits", vm.cut)
        vm.dropCut()
        assertFalse(vm.locked)
        assertTrue(vm.canRedo)
        assertTrue(vm.canNext)
        assertTrue(vm.canPreview)
    }

    /** Some other handle than the pending one (cell 0's left end). */
    private fun handle0(vm: JoinViewModel) = JoinHandle(HandleKind.END, 0, Edge.LEFT, Vec2.ZERO, true, 20.0)

    @Test
    fun aDragBackToTheEdgeLeavesNothingPending() {
        val vm = vmOf()
        begin(vm, handle(vm, HandleKind.SEAM, 0, Edge.RIGHT))
        vm.dragCut(-120.0)
        assertTrue(vm.cut!!.amount > 0)
        vm.dragCut(0.0)
        assertEquals(0, vm.cut!!.amount)
        vm.dragCut(+50.0)
        assertEquals("outward of the edge as it stands: still nothing", 0, vm.cut!!.amount)
        vm.endCut()
        assertNull(vm.cut)
        assertFalse(vm.locked)
        assertEquals(row, vm.committed)
    }

    @Test
    fun aDragNeverGoesOutwardNorPastTheFloorAndAReversalAnswersAtOnce() {
        val trimmed = JoinReducer.applyTrims(row, mapOf(0 to Trim(right = 200)))
        val l = com.highsierralabs.photobench.core.join.layout(trimmed)
        val d = CutDrag(trimmed, 0, Edge.RIGHT, l)
        assertEquals(200, d.base)
        assertEquals("outward stays at the edge as it stands", 200, d.update(+500.0))
        val floor = TrimDrag.floorLimit(trimmed, 0, Edge.RIGHT, l, 0.0)
        assertEquals("the v1.1 floor", floor, d.floor)
        assertEquals(floor, d.update(-1e6))
        assertTrue("back 30 px from past the floor answers at once", d.update(-1e6 + 30.0) < floor)
        // And from outward: in by 30 px cuts at once.
        val e = CutDrag(trimmed, 0, Edge.RIGHT, l)
        e.update(+400.0)
        assertTrue(e.update(+370.0) > 200)
    }

    @Test
    fun aReDragStartsFromThePendingCutAndASecondFingerReturnsIt() {
        val vm = vmOf()
        // A first drag cut off by a second finger: nothing pending.
        begin(vm, handle(vm, HandleKind.SEAM, 0, Edge.RIGHT))
        vm.dragCut(-60.0)
        vm.cancelGesture()
        assertNull(vm.cut)
        // A cut, lifted; then its handle taken again.
        begin(vm, handle(vm, HandleKind.SEAM, 0, Edge.RIGHT))
        vm.dragCut(-60.0)
        vm.endCut()
        val first = vm.cut!!
        val again = shownHandles(vm, vm.display, Affine.IDENTITY, density)
        assertEquals("only the pending handle is shown", 1, again.size)
        assertEquals(0, again[0].cell)
        assertEquals(Edge.RIGHT, again[0].edge)
        assertTrue(vm.beginCut(again[0], Vec2.ZERO, 0.0, density))
        vm.dragCut(0.0)
        assertEquals("the re-drag starts where the cut was", first.trim, vm.cut!!.trim)
        vm.dragCut(-40.0)
        assertTrue("and cuts further", vm.cut!!.trim > first.trim)
        vm.cancelGesture()
        assertEquals("a second finger returns it to where it was", first, vm.cut)
        assertTrue(vm.cutWaiting)
        vm.applyCut()
        assertEquals(first.trim, vm.committed.cells[0].trim.right)
    }

    @Test
    fun theShadeAndThePendingHandleSitOnTheCutLine() {
        val vm = vmOf()
        val l = vm.layoutOf(row)
        val h = handle(vm, HandleKind.SEAM, 0, Edge.RIGHT)
        begin(vm, h)
        vm.dragCut(-90.0)
        val c = vm.cut!!
        val s = CutGeometry.scale(l, 0, Edge.RIGHT)
        val dst = l.cells.first { it.index == 0 }.dst
        val line = dst.right - c.amount * s
        assertEquals("90 canvas px, to the source px", 90.0, c.amount * s, s)
        val shade = CutGeometry.shade(l, c)!!
        assertEquals(RectD(line, dst.top.toDouble(), dst.right.toDouble(), dst.bottom.toDouble()), shade)
        // On a zoomed, panned screen: the pending handle centred on the line it cuts (v1.2 part 2: no inset, so the pill and
        // the shade's edge line up), at the anchor's height.
        val m = Affine(2.0, 0.0, 30.0, 0.0, 2.0, -12.0)
        val ph = CutGeometry.handle(l, c, m, density)!!
        assertEquals("the pill on the line", m.mapPoint(Vec2(line, 0.0)).x, ph.centre.x, 1e-9)
        assertEquals(m.mapRect(shade).left, ph.centre.x, 1e-9)
        assertEquals(m.mapPoint(anchorOf(h)).y, ph.centre.y, 1e-9)
        val f = CutGeometry.focus(l, c, m, Vec2(10.0, 345.0))!!
        assertEquals("the loupe's focus: the line, level with the finger", Vec2(m.mapPoint(Vec2(line, 0.0)).x, 345.0), f)
        // The same point in canvas px (what the loupe's sharper detail is asked for).
        val inv = m.inverse()!!
        assertEquals(inv.mapPoint(f).x, CutGeometry.focusInCanvas(l, c, inv.mapPoint(Vec2(10.0, 345.0)))!!.x, 1e-9)
        assertEquals(inv.mapPoint(f).y, CutGeometry.focusInCanvas(l, c, inv.mapPoint(Vec2(10.0, 345.0)))!!.y, 1e-9)
        assertTrue(CutGeometry.isVertical(Edge.RIGHT) && CutGeometry.isVertical(Edge.LEFT))
        assertFalse(CutGeometry.isVertical(Edge.TOP) || CutGeometry.isVertical(Edge.BOTTOM))
        // The screen's own copy: a 1200 px picture at a 1536 px preview is full resolution, so its px per canvas px is 1/scale.
        assertEquals(1.0 / s, CutGeometry.hostScale(l, c, 1200, 1536)!!, 1e-9)
        assertEquals(0.5 / s, CutGeometry.hostScale(l, c, 3072, 1536)!!, 1e-9)
        // Nothing cut: no shade.
        assertNull(CutGeometry.shade(l, c.copy(trim = c.base)))
        // A doc that changed under the cut is not cut.
        assertNull(c.applyTo(JoinReducer.applyTrims(row, mapOf(0 to Trim(right = 5)))))
    }

    @Test
    fun theButtonsSitAboveTheHandleAndInsideTheViewport() {
        val b = 96.0
        val g = 32.0
        val m = 8.0
        val pair = 2 * b + g
        fun at(x: Double, y: Double, w: Double = 1080.0, h: Double = 1500.0) = CutGeometry.buttons(Vec2(x, y), 40.0, w, h, b, g, m)
        // Default: centred over the handle, above it.
        val d = at(540.0, 700.0)
        assertEquals(540.0 - pair / 2, d.x, 1e-9)
        assertEquals(700.0 - 40.0 - b, d.y, 1e-9)
        // Near the left edge: moved right, still above.
        val l = at(20.0, 700.0)
        assertEquals(m, l.x, 1e-9)
        assertEquals(700.0 - 40.0 - b, l.y, 1e-9)
        // Near the right edge: moved left.
        assertEquals(1080.0 - m - pair, at(1070.0, 700.0).x, 1e-9)
        // Near the top: below the handle, clear of it.
        val t = at(540.0, 60.0)
        assertEquals(60.0 + 40.0, t.y, 1e-9)
        // A corner: inside on both axes.
        val c = at(1075.0, 10.0)
        assertTrue(c.x >= m && c.x + pair <= 1080.0 - m && c.y >= m && c.y + b <= 1500.0 - m)
        // Landscape, a short viewport, a handle low down: above, inside.
        val s = at(300.0, 290.0, w = 1400.0, h = 300.0)
        assertTrue(s.y >= m && s.y + b <= 300.0 - m && s.y + b <= 290.0 - 40.0 + 1e-9)
        // Narrower than the pair: centred.
        assertEquals((150.0 - pair) / 2, at(75.0, 700.0, w = 150.0).x, 1e-9)
    }
}
