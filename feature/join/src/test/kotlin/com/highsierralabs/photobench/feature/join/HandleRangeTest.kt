package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.Trim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Review round 1, finding 5 (v1.1 review repairs, M8): a handle showed on a picture at least 16 dp deep, but a drag keeps
 * at least 24 dp of it, so a picture between the two got a visible, active handle that trimmed nothing.
 */
class HandleRangeTest {
    private val density = 2.625f

    /** The reviewer's row: one 400x1000 screenshot, then three 1800x1000 pictures, no gap. */
    private val row = JoinDoc(
        listOf(JoinCell("c1", TestDocs.ref(0, 400, 1000))) + (1..3).map { JoinCell("c${it + 1}", TestDocs.ref(it, 1800, 1000)) },
        JoinGrid(1, 4),
    )

    /**
     * How far a cut started on h, at the zoom of m, moves its edge inward. Since v1.2 (JN-9) a drag only cuts further in,
     * so inward is the only way a handle can move (v1.1 also counted an untrim outward).
     */
    private fun reach(doc: JoinDoc, l: JoinLayout, m: Affine, h: JoinHandle): Int {
        // As GestureController.start does: KEEP_DP on screen at this zoom.
        val d = CutDrag(doc, h.cell, h.edge, l, keepCanvasPx = HandlePlacement.KEEP_DP * density / m.sx)
        val inward = if (h.edge == Edge.LEFT || h.edge == Edge.TOP) 1.0 else -1.0
        assertEquals("a cut never goes outward", d.base, CutDrag(doc, h.cell, h.edge, l).update(-inward * 1e6))
        return d.update(inward * 1e6) - d.base
    }

    @Test
    fun everyShownHandleCanTrimAndTheOneThatCannotIsCountedForTheZoomHint() {
        val l = layout(row)
        // The row fitted 312 dp wide (a 360 dp phone less the viewport's margins).
        val m = Affine.scale(312.0 * density / l.canvas.width)
        val w0 = m.mapRect(l.cells.first { it.index == 0 }.dst.toRectD()).width / density
        assertTrue("the first picture is $w0 dp wide", w0 >= HandlePlacement.MIN_DEPTH_DP && w0 < HandlePlacement.KEEP_DP)
        for (sel in listOf(null, 0, 1)) {
            for (h in HandlePlacement.place(row, l, m, density, sel)) {
                assertTrue("selected $sel: $h is shown but cannot trim", reach(row, l, m, h) > 0)
            }
        }
        val hs = HandlePlacement.place(row, l, m, density, null)
        assertTrue("the first picture's left end handle is left out", hs.none { it.cell == 0 && it.edge == Edge.LEFT })
        assertTrue("and counted, so the zoom hint shows", HandlePlacement.dropped(row, l, m, density, null) > 0)
        // Zoomed in twice, it is there and trims.
        val z = Affine.scale(2 * m.sx)
        val left = HandlePlacement.place(row, l, z, density, null).first { it.cell == 0 && it.edge == Edge.LEFT }
        assertTrue(reach(row, l, z, left) > 0)
    }

    @Test
    fun aTrimmedEdgeShowsOnlyWhileItCanCutFurther() {
        // v1.2 (JN-9; in v1.1 a trimmed edge always showed, to untrim): the first picture trimmed on its left to about
        // 20 dp at the fit. Neither of its handles can cut at this zoom (the 24 dp floor), so neither shows, and both are
        // counted for the zoom hint; zoomed in twice, both show and cut further in.
        val trimmed = JoinReducer.applyTrims(row, mapOf(0 to Trim(left = 40)))
        val l = layout(trimmed)
        val m = Affine.scale(312.0 * density / l.canvas.width)
        assertTrue(HandlePlacement.place(trimmed, l, m, density, null).none { it.cell == 0 })
        assertTrue(HandlePlacement.dropped(trimmed, l, m, density, null) >= 2)
        val z = Affine.scale(2 * m.sx)
        val hs = HandlePlacement.place(trimmed, l, z, density, null).filter { it.cell == 0 }
        assertEquals(setOf(Edge.LEFT, Edge.RIGHT), hs.map { it.edge }.toSet())
        for (h in hs) assertTrue(reach(trimmed, l, z, h) > 0)
    }

    @Test
    fun aHandleWithNoRangeAtAnyZoomIsLeftOutAndNotCounted() {
        // Two 1000x1000 pictures; the first already trimmed to its 10% floor from the right: its left end cannot move, and
        // (v1.2, JN-9: no untrim by a drag) neither can its right, already at the floor.
        val two = JoinDoc((0 until 2).map { JoinCell("c${it + 1}", TestDocs.ref(it, 1000, 1000)) }, JoinGrid(1, 2))
        val doc = JoinReducer.applyTrims(two, mapOf(0 to Trim(right = 900)))
        val l = layout(doc)
        val m = Affine.scale(1.0)
        val hs = HandlePlacement.place(doc, l, m, 1f, null)
        assertTrue("left end with no range: $hs", hs.none { it.cell == 0 && it.edge == Edge.LEFT })
        assertTrue("right edge at its floor: $hs", hs.none { it.cell == 0 && it.edge == Edge.RIGHT })
        assertTrue("the other picture's handles stay", hs.any { it.cell == 1 && it.edge == Edge.LEFT })
        assertEquals("zooming would not help, so no hint", 0, HandlePlacement.dropped(doc, l, m, 1f, null))
    }
}
