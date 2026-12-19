package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.ui.common.ViewportState
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The v1.2 review repairs on the join (findings 1, 2, 6 and 9 of review-7; plan M11). */
@OptIn(ExperimentalCoroutinesApi::class)
class CutReviewTest {
    @Before
    fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun reset() = Dispatchers.resetMain()

    private class NoPreviews : Imaging by GridImaging(emptyMap()) {
        override suspend fun loadPreview(source: SourceRef, maxLongSide: Int): Preview = throw IllegalStateException("none in a JVM test")
    }

    private val density = 2f

    private fun vmOf(doc: JoinDoc) = JoinViewModel(testServices(NoPreviews()), History.of(doc))

    private fun docOf(sizes: List<Pair<Int, Int>>, grid: JoinGrid, mode: GridMode): JoinDoc =
        JoinDoc(sizes.mapIndexed { i, (w, h) -> JoinCell("c${i + 1}", TestDocs.ref(i, w, h)) }, grid, mode)

    private fun cutOf(doc: JoinDoc, cell: Int, edge: Edge, amount: Int): PendingCut {
        val base = doc.cells[cell].trim.of(edge)
        return PendingCut(doc.cells[cell].id, cell, edge, HandleKind.SEAM, base, base + amount, Vec2.ZERO, 20.0)
    }

    private fun window(doc: JoinDoc, cell: Int): RectD = layout(doc).cells.first { it.index == cell }.src

    /** The unshaded part of the cell's window: the window less the cut. */
    private fun unshaded(w: RectD, edge: Edge, amount: Int): RectD = when (edge) {
        Edge.LEFT -> w.copy(left = w.left + amount)
        Edge.RIGHT -> w.copy(right = w.right - amount)
        Edge.TOP -> w.copy(top = w.top + amount)
        Edge.BOTTOM -> w.copy(bottom = w.bottom - amount)
    }

    /**
     * Finding 1 (JN-9, JN-6): after the checkmark the cut cell shows only its unshaded part (no shaded and no hidden pixel,
     * to a source px), flush with the cut line, and across the whole of it along the cut where the grid allows. The
     * reviewer's case first: a 2x2 Fill of 2000x1000 and three 1000x1000, 200 px off the first picture's right.
     */
    @Test
    fun aFillCutKeepsExactlyTheUnshadedPart() {
        val reviewer = docOf(listOf(2000 to 1000, 1000 to 1000, 1000 to 1000, 1000 to 1000), JoinGrid(2, 2), GridMode.FILL)
        val w0 = window(reviewer, 0)
        assertEquals("the reviewer's visible interval", 405.5, w0.left, 0.6)
        val u0 = unshaded(w0, Edge.RIGHT, 200)
        val after0 = window(cutOf(reviewer, 0, Edge.RIGHT, 200).applyTo(reviewer)!!, 0)
        assertEquals("the cut line stays the window's right edge: $after0 for $u0", u0.right, after0.right, 1.0)
        assertEquals("the window's left edge stays where it was: $after0 for $u0", u0.left, after0.left, 1.0)
        assertTrue("inside the unshaded part across the cut: $after0 for $u0", after0.top >= u0.top - 1.0 && after0.bottom <= u0.bottom + 1.0)
        // Every cell, edge and a range of amounts, in several Fill grids; and Fit and Tight, where the trim is exact.
        val docs = listOf(
            reviewer,
            docOf(listOf(1000 to 2000, 1000 to 1000, 1600 to 900, 800 to 1200), JoinGrid(2, 2), GridMode.FILL),
            TestDocs.doc(6, JoinGrid(2, 3)),
            TestDocs.doc(4, JoinGrid(2, 2), GridMode.FIT),
            TestDocs.doc(4, JoinGrid(2, 2), GridMode.TIGHT),
        )
        for (doc in docs) for (cell in doc.cells.indices) for (edge in Edge.values()) {
            val w = window(doc, cell)
            val extent = if (edge == Edge.LEFT || edge == Edge.RIGHT) w.width else w.height
            for (share in listOf(0.02, 0.1, 0.3, 0.6, 0.85)) {
                val amount = (extent * share).toInt().coerceAtLeast(1)
                val u = unshaded(w, edge, amount)
                val applied = cutOf(doc, cell, edge, amount).applyTo(doc)
                assertNotNull(applied)
                val a = window(applied!!, cell)
                val what = "${doc.mode} ${doc.grid} cell $cell $edge $amount: window $a, unshaded $u"
                assertTrue("no shaded or hidden px shows: $what", a.left >= u.left - 1.0 && a.right <= u.right + 1.0 && a.top >= u.top - 1.0 && a.bottom <= u.bottom + 1.0)
                val flush = when (edge) {
                    Edge.LEFT -> a.left - u.left
                    Edge.RIGHT -> a.right - u.right
                    Edge.TOP -> a.top - u.top
                    Edge.BOTTOM -> a.bottom - u.bottom
                }
                assertEquals("flush with the cut line: $what", 0.0, flush, 1.0)
                // The shaded part is gone from the picture, not only hidden: the trimmed source ends at the cut line.
                val t = EmptySpaceFinder.trimmedRect(applied.cells[cell])
                val cutEdge = when (edge) {
                    Edge.LEFT -> t.left - u.left
                    Edge.RIGHT -> u.right - t.right
                    Edge.TOP -> t.top - u.top
                    Edge.BOTTOM -> u.bottom - t.bottom
                }
                assertTrue("the shaded part is cut off the source: $what, trimmed $t", cutEdge >= -0.5 && cutEdge <= 1.0)
                if (doc.mode != GridMode.FILL) assertEquals("$what: Fit and Tight keep exactly U", u, a)
            }
        }
    }

    /** Finding 1's sibling: in a Fill grid a drag cuts at most the window less the floor, so the shade never passes the cell. */
    @Test
    fun aFillDragStopsInsideTheWindow() {
        val doc = docOf(listOf(2000 to 1000, 1000 to 1000, 1000 to 1000, 1000 to 1000), JoinGrid(2, 2), GridMode.FILL)
        val l = layout(doc)
        val d = CutDrag(doc, 0, Edge.RIGHT, l)
        val most = d.update(-1e9)
        val w = window(doc, 0)
        assertTrue("at most 90% of the 1189 px window: $most", most <= w.width * 0.9 + 1)
        assertNotNull(cutOf(doc, 0, Edge.RIGHT, most).applyTo(doc))
    }

    /** Finding 2 (JN-9): no cut starts while a pick opens, and a pick that lands with a cut pending does not commit. */
    @Test
    fun aSlowPickNeverCommitsUnderACut() {
        val doc = TestDocs.doc(4, JoinGrid(2, 2))
        val vm = vmOf(doc)
        val gate = CompletableDeferred<OpenResult>()
        vm.pendingReplace = doc.cells[0].id
        vm.onPickedWith(listOf("slow"), true, { gate.await() }, { "slow.jpg" })
        val h = HandlePlacement.place(vm.committed, vm.layoutOf(vm.committed), Affine.IDENTITY, density, null)
            .first { it.kind == HandleKind.SEAM && it.cell == 0 && it.edge == Edge.RIGHT }
        assertFalse("no cut while Replace opens", vm.beginCut(h, h.centre, 0.0, density))
        gate.complete(OpenResult.Opened(TestDocs.ref(9, 700, 700), 1L))
        assertEquals("the replacement went in", "s-test/src-9.jpg", vm.committed.cells[0].source.key)
        // A cut pending, then a pick lands (not reachable on screen, refused all the same).
        val now = vm.committed
        val h2 = HandlePlacement.place(now, vm.layoutOf(now), Affine.IDENTITY, density, null)
            .first { it.kind == HandleKind.SEAM && it.cell == 0 && it.edge == Edge.RIGHT }
        assertTrue(vm.beginCut(h2, h2.centre, 0.0, density))
        vm.dragCut(-60.0)
        vm.endCut()
        assertTrue(vm.cutWaiting)
        vm.onPickedWith(listOf("fast"), false, { OpenResult.Opened(TestDocs.ref(8, 500, 500), 1L) }, { "fast.jpg" })
        assertEquals("no Add under the shade", now, vm.committed)
        assertTrue("the cut still waits", vm.cutWaiting)
    }

    /** Finding 6 (ED-11): the loupe's focus stays on the cut's own picture, whatever the finger does along the edge. */
    @Test
    fun theLoupeFocusStaysInTheCutCell() {
        val doc = TestDocs.doc(4, JoinGrid(2, 2))
        val l = layout(doc)
        val dst = l.cells.first { it.index == 0 }.dst
        val c = cutOf(doc, 0, Edge.RIGHT, 50)
        val m = Affine(0.5, 0.0, 10.0, 0.0, 0.5, 20.0)
        val below = CutGeometry.focus(l, c, m, Vec2(0.0, 1e5))!!
        assertEquals("on screen: at the cell's bottom", m.mapPoint(Vec2(0.0, dst.bottom.toDouble())).y, below.y, 1e-9)
        val above = CutGeometry.focus(l, c, m, Vec2(0.0, -1e5))!!
        assertEquals("on screen: at the cell's top", m.mapPoint(Vec2(0.0, dst.top.toDouble())).y, above.y, 1e-9)
        assertEquals("in canvas px too", dst.bottom.toDouble(), CutGeometry.focusInCanvas(l, c, Vec2(0.0, 1e5))!!.y, 1e-9)
        val inside = (dst.top + dst.bottom) / 2.0
        assertEquals("inside, the finger's", inside, CutGeometry.focusInCanvas(l, c, Vec2(0.0, inside))!!.y, 1e-9)
        val b = cutOf(doc, 0, Edge.BOTTOM, 50)
        assertEquals("a horizontal edge clamps x", dst.right.toDouble(), CutGeometry.focusInCanvas(l, b, Vec2(1e5, 0.0))!!.x, 1e-9)
    }

    /** Finding 9 (JN-9): the release position updates the cut; a lift back at the edge with no move there leaves nothing. */
    @Test
    fun aLiftBackAtTheEdgeLeavesNothingPending() {
        val doc = TestDocs.doc(2, JoinGrid(1, 2))
        val vm = vmOf(doc)
        val controller = GestureController(vm, ViewportState())
        controller.density = density
        val h = HandlePlacement.place(vm.committed, vm.layoutOf(vm.committed), Affine.IDENTITY, density, null)
            .first { it.kind == HandleKind.SEAM && it.cell == 0 && it.edge == Edge.RIGHT }
        controller.dispatch(listOf(ArbiterEvent.Start(GestureKind.HANDLE, Hit.Handle(h), h.centre)))
        controller.dispatch(listOf(ArbiterEvent.Drag(h.centre + Vec2(-80.0, 0.0))))
        assertTrue(vm.cut!!.amount > 0)
        controller.dispatch(listOf(ArbiterEvent.End(h.centre)))
        assertNull("released at the edge: nothing pending", vm.cut)
        // And a release further in than the last move cuts to the release.
        controller.dispatch(listOf(ArbiterEvent.Start(GestureKind.HANDLE, Hit.Handle(h), h.centre)))
        controller.dispatch(listOf(ArbiterEvent.Drag(h.centre + Vec2(-40.0, 0.0))))
        val at40 = vm.cut!!.amount
        controller.dispatch(listOf(ArbiterEvent.End(h.centre + Vec2(-80.0, 0.0))))
        assertTrue("the release at 80 px cuts more than the move at 40: ${vm.cut?.amount} vs $at40", vm.cut!!.amount > at40)
    }
}
