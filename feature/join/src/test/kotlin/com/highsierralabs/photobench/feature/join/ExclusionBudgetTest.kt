package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.RectD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Review round 1, finding 6 (v1.1 review repairs, M8): the back-gesture exclusion spent its 180 dp on handles in cell order,
 * off-screen ones included, and ran out before a visible handle at the edge.
 */
class ExclusionBudgetTest {
    /** The reviewer's case at density 1: a gapless tight 3x3, each row a 400x1000 and two 1000x1000 pictures. */
    private val grid = JoinDoc(
        (0 until 9).map { i -> JoinCell("c${i + 1}", if (i % 3 == 0) TestDocs.ref(i, 400, 1000) else TestDocs.ref(i, 1000, 1000)) },
        JoinGrid(3, 3),
        GridMode.TIGHT,
    )
    private val zone = 24.0
    private val half = 24.0
    private val cap = 180.0
    private val view = RectD(0.0, 0.0, 360.0, 400.0)

    @Test
    fun aVisibleHandleAtTheEdgeIsExcludedBeforeOffScreenOnes() {
        val l = layout(grid)
        // Zoomed to a canvas of 408 x 510 in a 360 x 400 viewport, its origin panned to (0, -120).
        val s = 408.0 / l.canvas.width
        assertEquals(510.0, l.canvas.height * s, 1.0)
        val m = Affine(s, 0.0, 0.0, 0.0, s, -120.0)
        val hs = HandlePlacement.place(grid, l, m, 1f, null)
        val bottomLeft = hs.filter { it.kind == HandleKind.END && it.edge == Edge.LEFT }.maxByOrNull { it.centre.y }!!
        assertTrue("on screen: $bottomLeft", bottomLeft.centre.y in 0.0..view.bottom)
        val offScreen = hs.filter { it.centre.y + half < view.top }
        assertTrue("the first cell's left and top handles are off screen: $offScreen", offScreen.size >= 2)
        val rects = HandlePlacement.exclusions(hs, 0.0, 360.0, zone, half, cap, view)
        assertTrue(
            "the visible bottom-left handle at ${bottomLeft.centre} has a strip: $rects",
            rects.any { it.left <= 0.0 && it.right >= bottomLeft.centre.x && it.top <= bottomLeft.centre.y && it.bottom >= bottomLeft.centre.y },
        )
        // Every visible end handle near the left edge has one.
        for (h in hs.filter { it.kind == HandleKind.END && it.centre.x - half < zone && it.centre.y in 0.0..view.bottom }) {
            assertTrue("$h", rects.any { it.left <= 0.0 && it.top <= h.centre.y && it.bottom >= h.centre.y })
        }
        // No strip lies off screen, and a side's strips stay within the cap.
        for (r in rects) assertTrue("$r inside the viewport's height", r.top >= view.top - 1e-9 && r.bottom <= view.bottom + 1e-9)
        assertTrue(rects.filter { it.left <= 0.0 }.sumOf { it.height } <= cap + 1e-6)
    }

    @Test
    fun nearestTheEdgeFirst() {
        fun h(kind: HandleKind, x: Double, y: Double) = JoinHandle(kind, 0, Edge.LEFT, Vec(x, y), true)
        // Four end handles 20 px in, then one 4 px in, listed last: the nearest is served first.
        val hs = (0 until 4).map { h(HandleKind.END, 20.0, 40.0 + 60 * it) } + h(HandleKind.END, 4.0, 330.0)
        val rects = HandlePlacement.exclusions(hs, 0.0, 360.0, zone, half, cap, view)
        assertTrue(rects.any { it.top == 330.0 - half })
        assertTrue(rects.sumOf { it.height } <= cap + 1e-6)
    }

    private fun Vec(x: Double, y: Double) = com.highsierralabs.photobench.core.model.Vec2(x, y)
}
