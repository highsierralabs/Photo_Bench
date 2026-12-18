package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.Trim
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** JN-8 (v1.1): handles at the outer ends of the join, placed from the layout (unit). */
class EndHandlesTest {
    private val L = Edge.LEFT
    private val T = Edge.TOP
    private val R = Edge.RIGHT
    private val B = Edge.BOTTOM

    private fun screenOf(doc: JoinDoc, px: Double): Affine = Affine.scale(px / layout(doc).canvas.width)

    private fun ends(doc: JoinDoc, selected: Int? = null, px: Double = 20000.0): Set<Pair<Int, Edge>> =
        HandlePlacement.place(doc, layout(doc), screenOf(doc, px), 1f, selected).filter { it.kind == HandleKind.END }.map { it.cell to it.edge }.toSet()

    private fun set(vararg p: Pair<Int, Edge>) = p.toSet()

    /** Each end handle sits on its own picture's edge (its dst), INSET_DP inside, at the middle of that edge. */
    private fun assertOnTheirEdges(doc: JoinDoc, px: Double = 20000.0) {
        val l = layout(doc)
        val m = screenOf(doc, px)
        val inset = HandlePlacement.INSET_DP.toDouble()
        for (h in HandlePlacement.place(doc, l, m, 1f, null).filter { it.kind == HandleKind.END }) {
            val d = m.mapRect(l.cells.first { it.index == h.cell }.dst.toRectD())
            assertTrue("$h inside its picture $d", d.contains(h.centre.x, h.centre.y))
            val want = when (h.edge) {
                Edge.LEFT -> Vec2(d.left + inset, d.centerY)
                Edge.RIGHT -> Vec2(d.right - inset, d.centerY)
                Edge.TOP -> Vec2(d.centerX, d.top + inset)
                Edge.BOTTOM -> Vec2(d.centerX, d.bottom - inset)
            }
            assertEquals("$h x", want.x, h.centre.x, 1e-6)
            assertEquals("$h y", want.y, h.centre.y, 1e-6)
        }
    }

    @Test
    fun aRowHasHandlesAtItsLeftAndRightEnds() {
        val row = TestDocs.doc(3, JoinGrid(1, 3))
        assertEquals(set(0 to L, 2 to R), ends(row))
        assertOnTheirEdges(row)
        // With a gap and a border the handles stay on the pictures, not on the border.
        assertOnTheirEdges(row.copy(gap = 60, border = true))
        // The seam handles are still all there.
        assertEquals(4, HandlePlacement.place(row, layout(row), screenOf(row, 20000.0), 1f, null).count { it.kind == HandleKind.SEAM })
    }

    @Test
    fun aColumnHasHandlesAtItsTopAndBottomEnds() {
        val col = TestDocs.doc(3, JoinGrid(3, 1))
        assertEquals(set(0 to T, 2 to B), ends(col))
        assertOnTheirEdges(col)
    }

    @Test
    fun aTwoByTwoHasAHandleOnEveryOuterEdge() {
        for (mode in GridMode.values()) {
            val g = TestDocs.doc(4, JoinGrid(2, 2), mode)
            assertEquals("$mode", set(0 to L, 0 to T, 1 to T, 1 to R, 2 to L, 2 to B, 3 to R, 3 to B), ends(g))
            assertOnTheirEdges(g)
        }
    }

    @Test
    fun aThreeByThreeHasTwelveAndTheMiddleNone() {
        for (mode in GridMode.values()) {
            val g = TestDocs.doc(9, JoinGrid(3, 3), mode)
            val e = ends(g)
            assertEquals(
                "$mode",
                set(0 to L, 0 to T, 1 to T, 2 to T, 2 to R, 3 to L, 5 to R, 6 to L, 6 to B, 7 to B, 8 to B, 8 to R),
                e,
            )
            assertTrue(e.none { it.first == 4 })
            assertOnTheirEdges(g)
        }
    }

    @Test
    fun theSelectedCellsCropHandlesReplaceItsEndHandles() {
        val g = TestDocs.doc(9, JoinGrid(3, 3))
        val l = layout(g)
        val m = screenOf(g, 20000.0)
        // The middle cell has no end handle: the twelve stay; it gets its four crop handles.
        val mid = HandlePlacement.place(g, l, m, 1f, 4)
        assertEquals(12, mid.count { it.kind == HandleKind.END })
        assertEquals(Edge.values().toSet(), mid.filter { it.cell == 4 }.map { it.edge }.toSet())
        assertTrue(mid.filter { it.cell == 4 }.all { it.kind == HandleKind.CROP })
        // A corner cell: its two end handles give way to its crop handles; the other ten stay.
        val corner = HandlePlacement.place(g, l, m, 1f, 0)
        assertEquals(10, corner.count { it.kind == HandleKind.END })
        assertEquals(4, corner.count { it.cell == 0 })
        assertTrue(corner.filter { it.cell == 0 }.all { it.kind == HandleKind.CROP })
        // A row: selecting the first picture leaves only the last one's right end.
        val row = TestDocs.doc(3, JoinGrid(1, 3))
        assertEquals(set(2 to R), ends(row, selected = 0))
        val col = TestDocs.doc(3, JoinGrid(3, 1))
        assertEquals(set(0 to T), ends(col, selected = 2))
    }

    @Test
    fun anEdgeFacingAnEmptySlotIsNotAnEnd() {
        // 7 in 3x3 fill: rows of 3, 3 and 1, two empty slots after the seventh.
        val fill = TestDocs.doc(7, JoinGrid(3, 3), GridMode.FILL)
        assertEquals(2, layout(fill).emptySlots.size)
        assertEquals(set(0 to L, 0 to T, 1 to T, 2 to T, 2 to R, 3 to L, 5 to R, 6 to L, 6 to B), ends(fill))
        // Tight spreads them 3, 2, 2 over the full width: every row's ends are outer (read from the layout, not index / cols).
        val tight = TestDocs.doc(7, JoinGrid(3, 3), GridMode.TIGHT)
        assertEquals(set(0 to L, 0 to T, 1 to T, 2 to T, 2 to R, 3 to L, 4 to R, 5 to L, 5 to B, 6 to B, 6 to R), ends(tight))
        assertOnTheirEdges(tight)
    }

    @Test
    fun inFitModeTheHandleIsOnThePictureNotTheSlot() {
        val g = TestDocs.doc(4, JoinGrid(2, 2), GridMode.FIT)
        val l = layout(g)
        assertTrue("precondition: a letterboxed picture", l.cells.any { it.dst != it.slot })
        assertOnTheirEdges(g)
    }

    @Test
    fun endHandlesHideOnShortSides() {
        val g = TestDocs.doc(9, JoinGrid(3, 3))
        // Density 2: 24 dp is 48 px (v1.1 fixes, R1; it was 64 dp). A 3x3 shown 100 px wide has cells under 48 px: no end
        // handle at all.
        assertTrue(HandlePlacement.place(g, layout(g), screenOf(g, 100.0), 2f, null).none { it.kind == HandleKind.END })
        val shown = HandlePlacement.place(g, layout(g), screenOf(g, 3000.0), 2f, null).filter { it.kind == HandleKind.END }
        assertEquals("${layout(g).cells.map { it.dst }} ${shown.map { it.cell to it.edge }}", 12, shown.size)
    }

    @Test
    fun aDragOnAnEndHandleTrimsOnlyThatEdge() {
        val row = TestDocs.doc(3, JoinGrid(1, 3))
        val start = layout(row)
        val m = screenOf(row, 2000.0)
        val handles = HandlePlacement.place(row, start, m, 1f, null)
        val right = handles.first { it.kind == HandleKind.END && it.edge == R }
        // A finger on the handle finds it (the nearest target wins).
        assertEquals(right, HandlePlacement.nearest(handles, right.centre + Vec2(-5.0, 7.0), 24.0))
        for ((h, delta) in listOf(right to -80.0, handles.first { it.kind == HandleKind.END && it.edge == L } to 80.0)) {
            val next = TrimDrag(row, h.cell, h.edge, start).update(delta)
            for ((i, c) in next.cells.withIndex()) {
                if (i == h.cell) {
                    assertTrue("${h.edge} of $i trimmed: ${c.trim}", c.trim.of(h.edge) > 0)
                    assertEquals("only ${h.edge}", Trim().with(h.edge, c.trim.of(h.edge)), c.trim)
                } else {
                    assertEquals("cell $i untouched", Trim(), c.trim)
                }
            }
            // The layout closes up: the canvas shrinks and the pictures still touch.
            val l = layout(next)
            assertTrue(l.canvas.width < start.canvas.width)
            for (k in 0 until 2) assertEquals(l.cells[k].dst.right, l.cells[k + 1].dst.left)
        }
        // A column's bottom end.
        val col = TestDocs.doc(3, JoinGrid(3, 1))
        val cl = layout(col)
        val bottom = HandlePlacement.place(col, cl, screenOf(col, 2000.0), 1f, null).first { it.kind == HandleKind.END && it.edge == B }
        val t = TrimDrag(col, bottom.cell, B, cl).update(-60.0)
        assertEquals(2, bottom.cell)
        assertTrue(t.cells[2].trim.bottom > 0)
        assertEquals(Trim(bottom = t.cells[2].trim.bottom), t.cells[2].trim)
        assertTrue(t.cells.take(2).all { it.trim == Trim() })
        assertTrue(layout(t).canvas.height < cl.canvas.height)
    }

    @Test
    fun exclusionsCoverTheEdgeStripsWithinTheCap() {
        fun h(kind: HandleKind, x: Double, y: Double) = JoinHandle(kind, 0, L, Vec2(x, y), true)
        val half = 24.0
        val zone = 30.0
        // A viewport from window x 0 to 1000.
        val near = h(HandleKind.END, 20.0, 300.0)
        val mid = h(HandleKind.SEAM, 500.0, 300.0)
        val right = h(HandleKind.END, 990.0, 600.0)
        val rects = HandlePlacement.exclusions(listOf(near, mid, right), 0.0, 1000.0, zone, half, 180.0)
        assertEquals("none for the handle in the middle", 2, rects.size)
        val l = rects.first { it.left == 0.0 }
        assertEquals(near.centre.x + half, l.right, 1e-9)
        assertEquals(near.centre.y - half, l.top, 1e-9)
        assertEquals(2 * half, l.height, 1e-9)
        val r = rects.first { it.right == 1000.0 }
        assertEquals(right.centre.x - half, r.left, 1e-9)
        // A viewport offset in the window: the strip reaches the window's edge, in viewport px.
        val off = HandlePlacement.exclusions(listOf(h(HandleKind.END, 5.0, 100.0)), -16.0, 984.0, zone, half, 180.0)
        assertEquals(-16.0, off.single().left, 1e-9)
        // At most 180 a side; end handles kept before seam handles.
        val many = (0 until 6).map { h(HandleKind.SEAM, 30.0, 100.0 + 60 * it) } + h(HandleKind.END, 10.0, 800.0)
        val capped = HandlePlacement.exclusions(many, 0.0, 1000.0, zone, half, 180.0)
        assertEquals(3, capped.size)
        assertTrue(capped.sumOf { it.height } <= 180.0)
        assertTrue("the end handle kept", capped.any { it.top == 800.0 - half })
    }
}
