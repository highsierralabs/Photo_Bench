package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Pixels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class EmptySpaceTest {
    companion object {
        const val WHITE = -1
        const val BLACK = -16777216
        val ALL = setOf(Edge.LEFT, Edge.TOP, Edge.RIGHT, Edge.BOTTOM)

        fun opaque(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

        /** Strongly varied content: no line of it is near-uniform. */
        fun content(x: Int, y: Int): Int {
            var h = x * 73856093 xor y * 19349663
            h = h xor (h ushr 13)
            h *= 0x5bd1e995
            h = h xor (h ushr 15)
            return h or (0xFF shl 24)
        }

        fun grid(w: Int, h: Int, f: (Int, Int) -> Int): Pixels {
            val a = IntArray(w * h)
            for (y in 0 until h) for (x in 0 until w) a[y * w + x] = f(x, y)
            return Pixels(w, h, a, IntSize(w, h))
        }

        /** Margins l, t, r, b of colour c around content. */
        fun framed(w: Int, h: Int, l: Int, t: Int, r: Int, b: Int, c: Int = WHITE): Pixels =
            grid(w, h) { x, y -> if (x < l || y < t || x >= w - r || y >= h - b) c else content(x, y) }
    }

    @Test
    fun plainWhiteMargins() {
        for (m in intArrayOf(0, 1, 37)) {
            val g = framed(300, 200, m, m, m, m)
            assertEquals(Bands(m, m, m, m, false, false), detectBands(g, IntRect(0, 0, 300, 200), ALL))
        }
        val g = framed(300, 200, 5, 0, 37, 1)
        assertEquals(Bands(5, 0, 37, 1, false, false), detectBands(g, IntRect(0, 0, 300, 200), ALL))
    }

    @Test
    fun letterboxBarsOnTheEdgesFacingAColumnSeam() {
        val frame = framed(1920, 1080, 0, 140, 0, 140, BLACK)
        val doc = J.doc(J.sizes(1920, 1080, 1920, 1080), 2, 1)
        val l = layout(doc)
        val upper = facingEdges(doc, l, 0)
        val lower = facingEdges(doc, l, 1)
        assertEquals(setOf(Edge.BOTTOM), upper)
        assertEquals(setOf(Edge.TOP), lower)
        val region = IntRect(0, 0, 1920, 1080)
        assertEquals(Bands(0, 0, 0, 140, false, false), detectBands(frame, region, upper))
        assertEquals(Bands(0, 140, 0, 0, false, false), detectBands(frame, region, lower))
        assertEquals(Bands(0, 140, 0, 140, false, false), detectBands(frame, region, ALL))
    }

    @Test
    fun noiseInsideTheToleranceIsEmptyAndBeyondItIsNot() {
        for ((amp, found) in listOf(8 to true, 20 to false)) {
            val rnd = Random(77 + amp)
            val g = grid(400, 300) { x, y ->
                if (x < 50) opaque(200 + rnd.nextInt(-amp, amp + 1), 180 + rnd.nextInt(-amp, amp + 1), 160 + rnd.nextInt(-amp, amp + 1))
                else content(x, y)
            }
            val b = detectBands(g, IntRect(0, 0, 400, 300), setOf(Edge.LEFT))
            if (found) assertEquals(50, b.left) else assertTrue("amp $amp band ${b.left}", b.left < 5)
        }
    }

    @Test
    fun exactlyOnePercentOffIsStillEmpty() {
        for ((off, band) in listOf(10 to 10, 11 to 5)) {
            val g = grid(100, 1000) { x, y ->
                when {
                    x == 5 && y < off -> BLACK
                    x < 10 -> WHITE
                    else -> content(x, y)
                }
            }
            assertEquals("$off off", band, detectBands(g, IntRect(0, 0, 100, 1000), setOf(Edge.LEFT)).left)
        }
    }

    @Test
    fun noMarginGivesZero() {
        val g = framed(200, 100, 0, 0, 0, 0)
        assertEquals(Bands(0, 0, 0, 0, false, false), detectBands(g, IntRect(0, 0, 200, 100), ALL))
    }

    @Test
    fun anEdgeThatFacesNoSeamIsLeftAlone() {
        val g = framed(300, 200, 30, 0, 20, 0)
        val doc = J.doc(J.sizes(300, 200, 300, 200), 1, 2)
        val edges = facingEdges(doc, layout(doc), 0)
        assertEquals(setOf(Edge.RIGHT), edges)
        assertEquals(Bands(0, 0, 20, 0, false, false), detectBands(g, IntRect(0, 0, 300, 200), edges))
    }

    @Test
    fun aGradientStopsWhereItLeavesTheTolerance() {
        val g = grid(200, 100) { x, y -> if (x < 60) opaque(255 - x, 255 - x, 255 - x) else content(x, y) }
        assertEquals(13, detectBands(g, IntRect(0, 0, 200, 100), setOf(Edge.LEFT)).left)
        assertEquals(21, detectBands(g, IntRect(0, 0, 200, 100), setOf(Edge.LEFT), tolerance = 20).left)
        assertEquals(1, detectBands(g, IntRect(0, 0, 200, 100), setOf(Edge.LEFT), tolerance = 0).left)
    }

    @Test
    fun aBlankPictureIsNotTrimmedAway() {
        val g = grid(120, 80) { _, _ -> WHITE }
        assertEquals(Bands(0, 0, 0, 0, true, true), detectBands(g, IntRect(0, 0, 120, 80), ALL))
        assertEquals(Bands(0, 0, 0, 0, true, false), detectBands(g, IntRect(0, 0, 120, 80), setOf(Edge.LEFT)))
        val halves = grid(120, 80) { x, _ -> if (x < 60) WHITE else BLACK }
        val b = detectBands(halves, IntRect(0, 0, 120, 80), setOf(Edge.LEFT, Edge.RIGHT))
        assertEquals(Bands(0, 0, 0, 0, true, false), b)
        // Bands that would leave less than 1% of the side count as blank too; leaving 1% does not.
        val thin = grid(1000, 10) { x, y -> if (x in 500..504) content(x, y) else WHITE }
        val t = detectBands(thin, IntRect(0, 0, 1000, 10), setOf(Edge.LEFT, Edge.RIGHT))
        assertTrue(t.uniformX)
        val enough = grid(1000, 10) { x, y -> if (x in 500..509) content(x, y) else WHITE }
        val e = detectBands(enough, IntRect(0, 0, 1000, 10), setOf(Edge.LEFT, Edge.RIGHT))
        assertFalse(e.uniformX)
        assertEquals(500, e.left)
        assertEquals(490, e.right)
    }

    @Test
    fun transparentMarginsMatchWhateverTheirColour() {
        val rnd = Random(5)
        val g = grid(200, 100) { x, y -> if (y < 25) (rnd.nextInt() and 0x00FFFFFF) else content(x, y) }
        assertEquals(25, detectBands(g, IntRect(0, 0, 200, 100), setOf(Edge.TOP)).top)
    }

    @Test
    fun tinyGrids() {
        val one = grid(1, 1) { _, _ -> WHITE }
        assertEquals(Bands(0, 0, 0, 0, true, true), detectBands(one, IntRect(0, 0, 1, 1), ALL))
        val row = grid(10, 1) { x, _ -> if (x < 2 || x == 9) WHITE else opaque(x * 25, 0, 255 - x * 25) }
        val b = detectBands(row, IntRect(0, 0, 10, 1), ALL)
        assertEquals(2, b.left)
        assertEquals(1, b.right)
        // The one row is itself the top and the bottom line, and it is not uniform: nothing to trim, not blank.
        assertEquals(0, b.top)
        assertFalse(b.uniformY)
        assertTrue(detectBands(grid(10, 1) { _, _ -> WHITE }, IntRect(0, 0, 10, 1), ALL).uniformY)
        val col = grid(1, 10) { _, y -> if (y < 3) BLACK else opaque(0, y * 25, 0) }
        assertEquals(3, detectBands(col, IntRect(0, 0, 1, 10), setOf(Edge.TOP)).top)
    }

    @Test
    fun aRegionInsideTheGrid() {
        // A trimmed cell: the region starts 10 px in; its margin is counted from the region's edge.
        val g = framed(300, 200, 40, 0, 0, 0)
        assertEquals(30, detectBands(g, IntRect(10, 0, 300, 200), setOf(Edge.LEFT)).left)
        assertEquals(Bands(0, 0, 0, 0, false, false), detectBands(g, IntRect(50, 50, 50, 80), ALL))
        assertEquals(30, detectBands(g, IntRect(10, -5, 400, 900), setOf(Edge.LEFT)).left)
    }

    @Test
    fun theCoarseHelpers() {
        assertEquals(80, bandToOriginal(10, 1.0 / 8))
        assertEquals(0, bandToOriginal(0, 0.25))
        assertEquals(5, bandToOriginal(5, Double.NaN))
        val region = IntRect(100, 50, 1100, 850)
        assertEquals(IntRect(100, 50, 100 + 97, 850), refineWindow(region, Edge.LEFT, 10, 1.0 / 8))
        assertEquals(IntRect(1100 - 97, 50, 1100, 850), refineWindow(region, Edge.RIGHT, 10, 1.0 / 8))
        assertEquals(IntRect(100, 50, 1100, 50 + 17), refineWindow(region, Edge.TOP, 0, 1.0 / 8))
        assertEquals(IntRect(100, 850 - 800, 1100, 850), refineWindow(region, Edge.BOTTOM, 500, 1.0 / 8))
        val w = refineWindow(region, Edge.LEFT, 10, 1.0 / 8)
        assertEquals(IntRect(100, 50, 100 + 194, 850), widenWindow(region, Edge.LEFT, w))
        assertEquals(region, widenWindow(region, Edge.LEFT, IntRect(100, 50, 700, 850)))
    }
}
