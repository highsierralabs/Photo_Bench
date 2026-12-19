package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.join.layoutsFor
import com.highsierralabs.photobench.core.join.seams
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandlePlacementTest {
    /** A map that shows the canvas `px` screen px wide. */
    private fun screenOf(doc: JoinDoc, px: Double): Affine = Affine.scale(px / layout(doc).canvas.width)

    @Test
    fun oneHandlePerCellPerSeamSide() {
        for (n in 2..9) for (grid in layoutsFor(n)) for (mode in GridMode.values()) {
            val doc = TestDocs.doc(n, grid, mode)
            val l = layout(doc)
            val handles = HandlePlacement.place(doc, l, screenOf(doc, 20000.0), 1f, selected = null)
            val s = seams(doc, l)
            assertEquals("$n in $grid $mode", 2 * s.size, handles.count { it.kind == HandleKind.SEAM })
            for (seam in s) for (side in listOf(seam.a, seam.b)) {
                assertTrue("$n $grid $mode: no handle for $side", handles.any { it.cell == side.cell && it.edge == side.edge && it.kind == HandleKind.SEAM })
            }
            // Each handle sits inside its own cell's picture, so the two of a seam are side by side.
            val m = screenOf(doc, 20000.0)
            for (h in handles) {
                val d = m.mapRect(l.cells.first { it.index == h.cell }.dst.toRectD())
                assertTrue("$h outside its picture $d", d.contains(h.centre.x, h.centre.y))
            }
        }
    }

    @Test
    fun tightModeGivesOneHandlePerSeamUnderAWidePicture() {
        // 5 in 3x2 tight: rows of 2, 2, 1. The picture of the last row faces both pictures above it: two seams, two handles on its top.
        val doc = TestDocs.doc(5, JoinGrid(3, 2), GridMode.TIGHT)
        val l = layout(doc)
        val handles = HandlePlacement.place(doc, l, screenOf(doc, 20000.0), 1f, null)
        assertEquals(2, handles.count { it.cell == 4 && it.edge == Edge.TOP })
        assertEquals(1, handles.count { it.cell == 2 && it.edge == Edge.BOTTOM })
    }

    @Test
    fun selectedCellGetsFourCropHandlesInsteadOfItsSeamHandles() {
        val doc = TestDocs.doc(4, JoinGrid(2, 2))
        val l = layout(doc)
        val handles = HandlePlacement.place(doc, l, screenOf(doc, 4000.0), 1f, selected = 0)
        val mine = handles.filter { it.cell == 0 }
        assertEquals(4, mine.size)
        assertTrue(mine.all { it.kind == HandleKind.CROP })
        assertEquals(Edge.values().toSet(), mine.map { it.edge }.toSet())
    }

    @Test
    fun handlesHiddenWithoutRoom() {
        val doc = TestDocs.doc(4, JoinGrid(2, 2))
        val l = layout(doc)
        // Density 2 (v1.1 fixes, R1: 24 dp of edge, 16 dp deep): cells about 300 px on screen show their handles; cells
        // about 100 px (50 dp) now do too; cells about 30 px (15 dp) do not, and are counted as dropped.
        assertTrue(HandlePlacement.place(doc, l, screenOf(doc, 600.0), 2f, 0).isNotEmpty())
        assertTrue(HandlePlacement.place(doc, l, screenOf(doc, 200.0), 2f, 0).isNotEmpty())
        assertTrue(HandlePlacement.place(doc, l, screenOf(doc, 60.0), 2f, 0).isEmpty())
        assertTrue(HandlePlacement.dropped(doc, l, screenOf(doc, 60.0), 2f, 0) > 0)
        assertEquals(0, HandlePlacement.dropped(doc, l, screenOf(doc, 600.0), 2f, 0))
        // A row with one picture trimmed to a sliver (about 7 dp wide): its top and bottom edges are too short and it is too
        // narrow for its left and right handles; none is drawn or active.
        val row = TestDocs.doc(2, JoinGrid(1, 2))
        val sliver = JoinReducer.applyTrims(row, mapOf(1 to com.highsierralabs.photobench.core.model.Trim(0, 0, 590, 0)))
        val ls = layout(sliver)
        val hs = HandlePlacement.place(sliver, ls, Affine.scale(1000.0 / ls.canvas.width), 1f, 1)
        assertTrue(hs.none { it.cell == 1 })
        // Top and bottom are counted for the zoom hint. Its left edge is untrimmed and the picture is already under its 10%
        // floor, so no drag can move it at any zoom: not shown, not counted (review round 1, finding 5; was ">= 4"). Its
        // right edge is past the floor and, since v1.2 (JN-9), a drag never untrims: no range either (was 3, right counted).
        assertEquals(2, HandlePlacement.dropped(sliver, ls, Affine.scale(1000.0 / ls.canvas.width), 1f, 1))
        // At 40 dp wide top and bottom show; right and left still have no range (v1.1 showed the right one, to untrim).
        val wide = HandlePlacement.place(sliver, ls, Affine.scale(6000.0 / ls.canvas.width), 1f, 1)
        assertTrue(wide.none { it.cell == 1 && it.edge == Edge.RIGHT })
        assertTrue(wide.none { it.cell == 1 && it.edge == Edge.LEFT })
        assertTrue(wide.any { it.cell == 1 && it.edge == Edge.TOP })
    }
}
