package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkGeometryTest {
    private val eps = 1e-9

    @Test
    fun arrowheadScalesWithStroke() {
        for (w in listOf(1.0, 2.0, 5.0, 12.0)) {
            val a = MarkGeometry.arrow(Vec2(0.0, 0.0), Vec2(1000.0, 0.0), w)
            assertNotNull(a)
            a!!
            assertEquals(4 * w, a.headLength, eps)
            assertEquals(2 * w, a.halfBase, eps)
            assertEquals(Vec2(1000.0, 0.0), a.tip)
            assertEquals(1000.0 - 4 * w, a.left.x, eps)
            assertEquals(2 * w, kotlin.math.abs(a.left.y), eps)
            assertEquals(-a.left.y, a.right.y, eps)
        }
    }

    @Test
    fun shortArrowShrinksHead() {
        val w = 4.0
        val a = MarkGeometry.arrow(Vec2(0.0, 0.0), Vec2(0.0, 10.0), w)!!
        assertEquals("head is half the arrow", 5.0, a.headLength, eps)
        assertEquals("base keeps the head's proportion", 2.5, a.halfBase, eps)
        assertEquals(Vec2(0.0, 10.0), a.tip)
        // A long arrow keeps the full head.
        val b = MarkGeometry.arrow(Vec2(0.0, 0.0), Vec2(0.0, 32.0), w)!!
        assertEquals(16.0, b.headLength, eps)
    }

    @Test
    fun shaftStopsInsideHead() {
        val w = 6.0
        val a = MarkGeometry.arrow(Vec2(10.0, 10.0), Vec2(310.0, 10.0), w)!!
        val baseX = 310.0 - 4 * w
        assertEquals("the shaft ends half a stroke inside the base", baseX + 0.5 * w, a.shaftEnd.x, eps)
        assertTrue(a.shaftEnd.x > baseX && a.shaftEnd.x < a.tip.x)
        assertEquals(Vec2(10.0, 10.0), a.shaftStart)
        // The shaft's half width fits inside the head at its end.
        val headHalfAtShaftEnd = a.halfBase * (a.tip.x - a.shaftEnd.x) / a.headLength
        assertTrue(headHalfAtShaftEnd >= w / 2)
    }

    @Test
    fun freehandPathStartsAndEndsOnItsPoints() {
        val pts = listOf(Vec2(0.0, 0.0), Vec2(10.0, 5.0), Vec2(20.0, -3.0), Vec2(30.0, 8.0))
        val segs = MarkGeometry.freehandPath(pts)
        assertEquals(MarkGeometry.Seg.Move(pts.first()), segs.first())
        assertEquals(MarkGeometry.Seg.Line(pts.last()), segs.last())
        val two = MarkGeometry.freehandPath(pts.take(2))
        assertEquals(listOf(MarkGeometry.Seg.Move(pts[0]), MarkGeometry.Seg.Line(pts[1])), two)
    }

    @Test
    fun quadSegmentsPassMidpoints() {
        val pts = (0 until 6).map { Vec2(it * 10.0, if (it % 2 == 0) 0.0 else 7.0) }
        val quads = MarkGeometry.freehandPath(pts).filterIsInstance<MarkGeometry.Seg.Quad>()
        assertEquals(pts.size - 2, quads.size)
        quads.forEachIndexed { k, q ->
            val i = k + 1
            assertEquals(pts[i], q.control)
            assertEquals(MarkGeometry.mid(pts[i], pts[i + 1]), q.to)
        }
    }

    @Test
    fun textBlockCentredOnOrigin() {
        val l = MarkGeometry.textLayout("Photo Bench\n1234", 40.0, FakeMeasure, FAKE_BASELINE)
        val b = l.blockBounds
        assertEquals(0.0, b.centerX, eps)
        assertEquals(0.0, b.centerY, eps)
        assertEquals(0.6 * 40 * 11, b.width, eps)
        // Each line centred.
        for (line in l.lines) assertEquals(0.0, line.left + line.width / 2, eps)
        // Baselines one line height apart, symmetric about the origin.
        assertEquals(1.25 * 40, l.lines[1].baseline - l.lines[0].baseline, eps)
        assertEquals(0.0, (l.lines[0].baseline + l.lines[1].baseline) / 2 - FAKE_BASELINE * 40, eps)
    }

    @Test
    fun boxPaddingFollowsSize() {
        for (size in listOf(20.0, 80.0)) {
            val l = MarkGeometry.textLayout("Hi", size, FakeMeasure, FAKE_BASELINE)
            assertEquals(0.35 * size, l.blockBounds.left - l.boxBounds.left, eps)
            assertEquals(0.35 * size, l.boxBounds.right - l.blockBounds.right, eps)
            assertEquals(0.2 * size, l.blockBounds.top - l.boxBounds.top, eps)
            assertEquals(0.2 * size, l.boxBounds.bottom - l.blockBounds.bottom, eps)
            assertEquals(0.25 * size, l.radius, eps)
        }
    }

    @Test
    fun multiLineHeight() {
        for (n in 1..4) {
            val l = MarkGeometry.textLayout(List(n) { "ab" }.joinToString("\n"), 30.0, FakeMeasure, FAKE_BASELINE)
            assertEquals(n, l.lines.size)
            assertEquals(n * 1.25 * 30, l.blockBounds.height, eps)
        }
    }

    @Test
    fun contrastColourFollowsLuminance() {
        assertEquals(0xFF000000.toInt(), MarkGeometry.contrastColour(0xFFFFFFFF.toInt()))
        assertEquals(0xFF000000.toInt(), MarkGeometry.contrastColour(0xFFFDD835.toInt()))
        assertEquals(0xFFFFFFFF.toInt(), MarkGeometry.contrastColour(0xFFE53935.toInt()))
        assertEquals(0xFFFFFFFF.toInt(), MarkGeometry.contrastColour(0xFF000000.toInt()))
    }
}
