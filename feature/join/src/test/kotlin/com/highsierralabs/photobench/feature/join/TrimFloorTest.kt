package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.Trim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.1 fixes, R2 (stranger report 2, item 1.8): an end handle dragged as far as it goes left one source px of the end
 * picture (a row 2,161 px wide from three 1080-wide pictures), and its handles floated off the canvas.
 */
class TrimFloorTest {
    private val row = JoinDoc((0 until 3).map { i -> JoinCell("c${i + 1}", TestDocs.ref(i, 1080, 2000)) }, JoinGrid(1, 3))
    private val col = JoinDoc((0 until 3).map { i -> JoinCell("c${i + 1}", TestDocs.ref(i, 1080, 2000)) }, JoinGrid(3, 1))

    @Test
    fun anEndHandleDraggedToTheEndLeavesThePicturePlainlyThere() {
        val start = layout(row)
        val t = TrimDrag(row, 0, Edge.LEFT, start)
        val far = t.update(1e6)
        val kept = 1080 - far.cells[0].trim.left
        assertTrue("kept $kept px of the 1080", kept >= 108)
        assertEquals("the other edges untouched", Trim(left = far.cells[0].trim.left), far.cells[0].trim)
        // Reversing answers at once from the floor.
        val back = t.update(1e6 - 50.0)
        assertTrue(back.cells[0].trim.left < far.cells[0].trim.left)
        // The saved join (its layout) is that wide: 2 x 1080 + what is kept, not 2,161.
        assertEquals(2160 + kept, layout(far).canvas.width)
        // The column's bottom end, the same.
        val c = TrimDrag(col, 2, Edge.BOTTOM, layout(col)).update(-1e6)
        assertTrue("kept ${2000 - c.cells[2].trim.bottom} of 2000", 2000 - c.cells[2].trim.bottom >= 200)
    }

    @Test
    fun theFloorAlsoKeepsWhatTheScreenShows() {
        // With the start layout shown 1000 px wide at density 2.625, KEEP_DP on screen is more than 10% of the picture.
        val start = layout(row)
        val screenPerCanvas = 1000.0 / start.canvas.width
        val keepCanvas = HandlePlacement.KEEP_DP * 2.625 / screenPerCanvas
        val far = TrimDrag(row, 0, Edge.LEFT, start, keepCanvasPx = keepCanvas).update(1e6)
        val l = layout(far)
        val shown = l.cells[0].dst.width * screenPerCanvas / 2.625
        assertTrue("shown $shown dp", shown >= HandlePlacement.KEEP_DP - 0.5)
        // Its handles stay on the picture, on the canvas. The left one (it untrims) is shown; the right one has no range at
        // this zoom (the picture is at the floor), so it is left out and counted for the zoom hint (review round 1, finding 5;
        // this asserted both shown before).
        val m = Affine.scale(screenPerCanvas)
        val d = m.mapRect(l.cells[0].dst.toRectD())
        val hs = HandlePlacement.place(far, l, m, 2.625f, null).filter { it.cell == 0 }
        assertEquals(setOf(Edge.LEFT), hs.map { it.edge }.toSet())
        for (h in hs) assertTrue("$h inside $d", d.contains(h.centre.x, h.centre.y))
        assertTrue(HandlePlacement.dropped(far, l, m, 2.625f, null) > 0)
        val z = Affine.scale(2 * screenPerCanvas)
        assertTrue("zoomed in, the right one is back", HandlePlacement.place(far, l, z, 2.625f, null).any { it.cell == 0 && it.edge == Edge.RIGHT })
    }

    @Test
    fun aTrimAlreadyPastTheFloorIsNotPushedBack() {
        val deep = JoinReducer.applyTrims(row, mapOf(0 to Trim(left = 1070)))
        val t = TrimDrag(deep, 0, Edge.LEFT, layout(deep))
        assertEquals(1070, t.update(0.0).cells[0].trim.left)
        assertEquals(1070, t.update(500.0).cells[0].trim.left)
        assertTrue(t.update(-50.0).cells[0].trim.left < 1070)
    }
}
