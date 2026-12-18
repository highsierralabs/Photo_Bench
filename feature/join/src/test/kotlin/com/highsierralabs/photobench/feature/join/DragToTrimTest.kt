package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.JoinGrid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DragToTrimTest {
    // A row of two: 1200x800 and 600x900. The row's height is 900, so the first picture is shown at 900/800 = 1.125 px a px.
    private val doc = TestDocs.doc(2, JoinGrid(1, 2))
    private val start = layout(doc)
    private val scale = start.cells[0].dst.width.toDouble() / start.cells[0].src.width

    private fun right(d: com.highsierralabs.photobench.core.model.JoinDoc) = d.cells[0].trim.right

    @Test
    fun trimFollowsTotalDelta() {
        val t = TrimDrag(doc, 0, Edge.RIGHT, start)
        // Moving the right edge left (negative) by 112.5 canvas px trims 100 source px; the steps between do not matter.
        t.update(-10.0); t.update(-60.0); t.update(-30.0)
        assertEquals(Math.round(112.5 / scale).toInt(), right(t.update(-112.5)))
        // The same total in one step gives the same trim.
        assertEquals(right(TrimDrag(doc, 0, Edge.RIGHT, start).update(-112.5)), right(t.update(-112.5)))
    }

    @Test
    fun reversalReducesTrim() {
        val t = TrimDrag(doc, 0, Edge.RIGHT, start)
        val deep = right(t.update(-300.0))
        val back = right(t.update(-150.0))
        assertTrue("reversing reduces the trim: $deep then $back", back < deep && back > 0)
        assertEquals(0, right(t.update(0.0)))
    }

    @Test
    fun limitReachedThenReversedRespondsAtOnce() {
        val t = TrimDrag(doc, 0, Edge.RIGHT, start)
        // Far past the limit: since the v1.1 fixes (R2) a drag keeps 10% of the side, 120 px of the 1200 (it was 1 px).
        val atLimit = t.update(-5000.0)
        assertEquals(1080, right(atLimit))
        val further = t.update(-9000.0)
        assertEquals(1080, right(further))
        // Reversing by 20 canvas px untrims at once, from the limit, not after the 4000 px of overshoot.
        val back = right(t.update(-8980.0))
        assertEquals(1080 - Math.round(20 / scale).toInt(), back)
        // The same at zero: dragging outward first, then inward, trims at once.
        val z = TrimDrag(doc, 0, Edge.RIGHT, start)
        assertEquals(0, right(z.update(500.0)))
        assertEquals(Math.round(30 / scale).toInt(), right(z.update(470.0)))
    }

    @Test
    fun trimNeverBelowZero() {
        for (edge in Edge.values()) {
            val t = TrimDrag(doc, 1, edge, start)
            for (d in listOf(-2000.0, 2000.0, -1.0, 1.0, 0.0)) {
                val c = t.update(d).cells[1].trim
                assertTrue("$edge at $d: $c", c.left >= 0 && c.top >= 0 && c.right >= 0 && c.bottom >= 0)
                assertTrue("only $edge changes: $c", listOf(Edge.LEFT, Edge.TOP, Edge.RIGHT, Edge.BOTTOM).filter { it != edge }.all { c.of(it) == 0 })
            }
        }
    }

    @Test
    fun liveLayoutIsAnchoredAtTheOppositeEdge() {
        val t = TrimDrag(doc, 1, Edge.LEFT, start)
        val live = layout(t.update(100.0))
        val m = liveToStart(start, live, 1, Edge.LEFT)
        val a = start.cells[1].dst
        val b = live.cells[1].dst
        assertEquals(a.right.toDouble(), m.mapX(b.right.toDouble(), b.top.toDouble()), 1e-6)
        assertEquals(a.top.toDouble(), m.mapY(b.right.toDouble(), b.top.toDouble()), 1e-6)
        // The dragged edge moved by the finger's delta (within a canvas px of rounding).
        assertEquals(a.left + 100.0, m.mapX(b.left.toDouble(), b.top.toDouble()), 1.5)
    }
}
