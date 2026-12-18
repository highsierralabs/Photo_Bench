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

    /** How far a drag started on h, at the zoom of m, moves its edge inward (or outward, for an edge already trimmed). */
    private fun reach(doc: JoinDoc, l: JoinLayout, m: Affine, h: JoinHandle): Int {
        // As GestureController.start does: KEEP_DP on screen at this zoom.
        val t = TrimDrag(doc, h.cell, h.edge, l, keepCanvasPx = HandlePlacement.KEEP_DP * density / m.sx)
        val before = doc.cells[h.cell].trim.of(h.edge)
        val inward = if (h.edge == Edge.LEFT || h.edge == Edge.TOP) 1.0 else -1.0
        val inAfter = t.update(inward * 1e6).cells[h.cell].trim.of(h.edge)
        val outAfter = TrimDrag(doc, h.cell, h.edge, l, keepCanvasPx = HandlePlacement.KEEP_DP * density / m.sx)
            .update(-inward * 1e6).cells[h.cell].trim.of(h.edge)
        return maxOf(inAfter - before, before - outAfter)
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
    fun aTrimmedEdgeStaysShownSoItCanBeUntrimmed() {
        // The first picture trimmed on its left to about 21 dp at the fit: its left handle untrims; its right cannot trim.
        val trimmed = JoinReducer.applyTrims(row, mapOf(0 to Trim(left = 40)))
        val l = layout(trimmed)
        val m = Affine.scale(312.0 * density / l.canvas.width)
        val hs = HandlePlacement.place(trimmed, l, m, density, null).filter { it.cell == 0 }
        assertEquals(setOf(Edge.LEFT), hs.map { it.edge }.toSet())
        for (h in hs) assertTrue(reach(trimmed, l, m, h) > 0)
    }

    @Test
    fun aHandleWithNoRangeAtAnyZoomIsLeftOutAndNotCounted() {
        // Two 1000x1000 pictures; the first already trimmed to its 10% floor from the right: its left end cannot move.
        val two = JoinDoc((0 until 2).map { JoinCell("c${it + 1}", TestDocs.ref(it, 1000, 1000)) }, JoinGrid(1, 2))
        val doc = JoinReducer.applyTrims(two, mapOf(0 to Trim(right = 900)))
        val l = layout(doc)
        val m = Affine.scale(1.0)
        val hs = HandlePlacement.place(doc, l, m, 1f, null)
        assertTrue("left end with no range: $hs", hs.none { it.cell == 0 && it.edge == Edge.LEFT })
        assertTrue(hs.any { it.cell == 0 && it.edge == Edge.RIGHT })
        assertEquals("zooming would not help, so no hint", 0, HandlePlacement.dropped(doc, l, m, 1f, null))
    }
}
