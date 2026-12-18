package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.Trim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

/** JN-6's handle drags, the user's cases first: short, slow, reversed, past the limit and back, rebased, from either side. */
class SeamDragTest {
    private class Case(val name: String, val doc: JoinDoc, val seam: Int)

    private val cases = listOf(
        Case("row", J.doc(J.sizes(400, 300, 300, 400), 1, 2, gap = 4), 0),
        Case("column", J.doc(J.sizes(300, 200, 200, 300), 2, 1), 0),
        Case("tight", J.doc(J.sizes(400, 300, 300, 400, 500, 200, 200, 500), 2, 2, GridMode.TIGHT, gap = 2), 2),
    )

    private fun trimOf(d: JoinDoc, e: CellEdge): Int = d.cells[e.cell].trim.let {
        when (e.edge) {
            Edge.LEFT -> it.left
            Edge.TOP -> it.top
            Edge.RIGHT -> it.right
            Edge.BOTTOM -> it.bottom
        }
    }

    /** The canvas delta that moves edge e into its picture by d canvas px. */
    private fun inward(e: Edge, d: Double): Double = if (e == Edge.LEFT || e == Edge.TOP) d else -d

    private fun scaleOf(d: JoinDoc, e: CellEdge): Double {
        val p = layout(d).cells[e.cell]
        return if (e.edge == Edge.LEFT || e.edge == Edge.RIGHT) p.dst.width / p.src.width else p.dst.height / p.src.height
    }

    @Test
    fun aShortDragTrimsByTheScale() {
        for (c in cases) {
            val s = seams(c.doc, layout(c.doc))[c.seam]
            for (side in listOf(s.a, s.b)) {
                val r = trimForDrag(c.doc, side.cell, side.edge, inward(side.edge, 3.0))
                assertEquals(c.name, (3.0 / scaleOf(c.doc, side)).roundToInt(), trimOf(r, side))
            }
        }
    }

    @Test
    fun aSlowDragEqualsOneStep() {
        for (c in cases) {
            val e = seams(c.doc, layout(c.doc))[c.seam].a
            val start = layout(c.doc)
            var last = c.doc
            for (k in 1..100) last = trimForDrag(c.doc, e.cell, e.edge, inward(e.edge, 2.0 * k), start)
            assertEquals(c.name, trimForDrag(c.doc, e.cell, e.edge, inward(e.edge, 200.0), start), last)
        }
    }

    @Test
    fun aReversalReturnsTheStart() {
        for (c in cases) {
            val e = seams(c.doc, layout(c.doc))[c.seam].b
            val start = layout(c.doc)
            var d = c.doc
            for (k in 1..150) d = trimForDrag(c.doc, e.cell, e.edge, inward(e.edge, k.toDouble()), start)
            assertTrue(trimOf(d, e) > 0)
            for (k in 150 downTo 0) d = trimForDrag(c.doc, e.cell, e.edge, inward(e.edge, k.toDouble()), start)
            assertEquals(c.name, c.doc, d)
        }
    }

    @Test
    fun outwardFromAnUntrimmedEdgeStaysAtZero() {
        for (c in cases) {
            val e = seams(c.doc, layout(c.doc))[c.seam].a
            val r = trimForDrag(c.doc, e.cell, e.edge, inward(e.edge, -80.0))
            assertEquals(c.name, 0, trimOf(r, e))
            assertEquals(c.doc, r)
        }
    }

    @Test
    fun pastTheLimitAndBack() {
        for (c in cases) {
            val e = seams(c.doc, layout(c.doc))[c.seam].a
            val start = layout(c.doc)
            val side = c.doc.cells[e.cell].source.size.let { if (e.edge == Edge.LEFT || e.edge == Edge.RIGHT) it.width else it.height }
            val far = trimForDrag(c.doc, e.cell, e.edge, inward(e.edge, 1e7), start)
            assertEquals(c.name, side - 1, trimOf(far, e))
            // Coming back within range follows the finger again (from the same start).
            val back = trimForDrag(c.doc, e.cell, e.edge, inward(e.edge, 40.0), start)
            assertEquals((40.0 / scaleOf(c.doc, e)).roundToInt(), trimOf(back, e))
            // T07's rebase: the clamped doc as the new start, delta reset; reversing answers at once.
            // (The clamped doc's own layout shows the 1-px remainder large: 3 source px are 3 * its scale canvas px.)
            val rebased = trimForDrag(far, e.cell, e.edge, inward(e.edge, -3.0 * scaleOf(far, e)))
            assertEquals(c.name, side - 4, trimOf(rebased, e))
            // The opposite trim stops it 1 px short.
            val opp = when (e.edge) {
                Edge.RIGHT -> Trim(left = 100)
                Edge.BOTTOM -> Trim(top = 100)
                Edge.LEFT -> Trim(right = 100)
                Edge.TOP -> Trim(bottom = 100)
            }
            val withOpp = c.doc.copy(cells = c.doc.cells.mapIndexed { i, x -> if (i == e.cell) x.copy(trim = opp) else x })
            assertEquals(side - 101, trimOf(trimForDrag(withOpp, e.cell, e.edge, inward(e.edge, 1e7)), e))
        }
    }

    @Test
    fun oneSideNeverChangesTheOther() {
        for (c in cases) {
            val s = seams(c.doc, layout(c.doc))[c.seam]
            val r = trimForDrag(c.doc, s.a.cell, s.a.edge, inward(s.a.edge, 30.0))
            assertEquals(c.doc.cells[s.b.cell], r.cells[s.b.cell])
            for (i in c.doc.cells.indices) if (i != s.a.cell) assertEquals(c.doc.cells[i], r.cells[i])
        }
    }

    @Test
    fun theCellCropTrimsAnEdgeWithNoSeam() {
        val d = cases[0].doc
        val r = trimForDrag(d, 0, Edge.LEFT, 40.0)
        assertEquals((40.0 / scaleOf(d, CellEdge(0, Edge.LEFT))).roundToInt(), r.cells[0].trim.left)
        val t = trimForDrag(d, 0, Edge.TOP, 20.0)
        assertEquals((20.0 / scaleOf(d, CellEdge(0, Edge.TOP))).roundToInt(), t.cells[0].trim.top)
        assertEquals(Trim(left = 399, top = 299, right = 399, bottom = 299), trimLimits(d, 0))
        val limits = trimLimits(d.copy(cells = listOf(d.cells[0].copy(trim = Trim(10, 20, 30, 40)), d.cells[1])), 0)
        assertEquals(Trim(left = 369, top = 259, right = 389, bottom = 279), limits)
    }

    @Test
    fun theSameFingerMovementOnTheNaturalAndTheCappedCanvas() {
        val d = J.doc(List(4) { 20000 to 500 }, 1, 4)
        val natural = layout(d, cap = Long.MAX_VALUE)
        val capped = layout(d)
        assertTrue(capped.capped)
        val screenWidth = 1000.0
        for (finger in doubleArrayOf(3.0, 17.0, 50.0, 200.0)) {
            val dn = finger * natural.canvas.width / screenWidth
            val dc = finger * capped.canvas.width / screenWidth
            val tn = trimForDrag(d, 1, Edge.RIGHT, -dn, natural).cells[1].trim.right
            val tc = trimForDrag(d, 1, Edge.RIGHT, -dc, capped).cells[1].trim.right
            assertTrue("finger $finger: $tn vs $tc", abs(tn - tc) <= maxOf(1.0, tn * 1e-3))
        }
    }

    @Test
    fun badInputLeavesTheDocAlone() {
        val d = cases[0].doc
        assertEquals(d, trimForDrag(d, 7, Edge.LEFT, 10.0))
        assertEquals(d, trimForDrag(d, -1, Edge.LEFT, 10.0))
        assertEquals(d, trimForDrag(d, 0, Edge.LEFT, Double.NaN))
        assertEquals(Trim(), trimLimits(d, 5))
    }
}
