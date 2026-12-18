package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.PixelGrid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Coarse on a reduced copy, then refined on strips of the original, as T07 runs it: the result equals detection on the
 * original for that edge, every time. The original and its reduced copy are procedural (no 2.6 MP arrays per case).
 */
class RefinementTest {
    /** A picture with one margin along [edge]: colour c, optional noise, a gradient, a hairline at depth [hair]. */
    private class Original(
        override val width: Int,
        override val height: Int,
        val edge: Edge,
        val margin: Int,
        val c: Int,
        val noise: Int,
        val gradient: Int,
        val hair: Int,
        val seed: Int,
    ) : PixelGrid {
        fun at(x: Int, y: Int): Int {
            val d = when (edge) {
                Edge.LEFT -> x
                Edge.RIGHT -> width - 1 - x
                Edge.TOP -> y
                Edge.BOTTOM -> height - 1 - y
            }
            if (d >= margin) return EmptySpaceTest.content(x + seed, y)
            if (d == hair) return EmptySpaceTest.opaque(((c shr 16) and 0xFF) xor 0x80, (c shr 8) and 0xFF, c and 0xFF)
            var r = (c shr 16) and 0xFF
            var g = (c shr 8) and 0xFF
            var b = c and 0xFF
            if (gradient > 0) {
                val k = d / gradient
                r -= k; g -= k; b -= k
            }
            if (noise > 0) {
                var h = (x * 374761393 + y * 668265263) xor seed
                h = (h xor (h ushr 13)) * 1274126177
                r += (h and 0xFF) % (2 * noise + 1) - noise
                g += ((h ushr 8) and 0xFF) % (2 * noise + 1) - noise
                b += ((h ushr 16) and 0xFF) % (2 * noise + 1) - noise
            }
            return EmptySpaceTest.opaque(r, g, b)
        }

        override fun readRow(y: Int, x0: Int, length: Int, out: IntArray) {
            for (i in 0 until length) out[i] = at(x0 + i, y)
        }

        override fun readColumn(x: Int, y0: Int, length: Int, out: IntArray) {
            for (i in 0 until length) out[i] = at(x, y0 + i)
        }
    }

    /** Box averaging by k from the top-left, the remainder dropped (like a decoder's sample size). */
    private class Reduced(val o: Original, val k: Int) : PixelGrid {
        override val width = maxOf(1, o.width / k)
        override val height = maxOf(1, o.height / k)

        fun at(x: Int, y: Int): Int {
            var r = 0; var g = 0; var b = 0; var n = 0
            for (yy in y * k until minOf(o.height, (y + 1) * k)) for (xx in x * k until minOf(o.width, (x + 1) * k)) {
                val p = o.at(xx, yy)
                r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF; n++
            }
            return EmptySpaceTest.opaque((r + n / 2) / n, (g + n / 2) / n, (b + n / 2) / n)
        }

        override fun readRow(y: Int, x0: Int, length: Int, out: IntArray) {
            for (i in 0 until length) out[i] = at(x0 + i, y)
        }

        override fun readColumn(x: Int, y0: Int, length: Int, out: IntArray) {
            for (i in 0 until length) out[i] = at(x, y0 + i)
        }
    }

    /** A window of the original, as Imaging.loadRegionPixels gives it. */
    private class Strip(val o: Original, val r: IntRect) : PixelGrid {
        override val width = r.width
        override val height = r.height
        override fun readRow(y: Int, x0: Int, length: Int, out: IntArray) = o.readRow(r.top + y, r.left + x0, length, out)
        override fun readColumn(x: Int, y0: Int, length: Int, out: IntArray) = o.readColumn(r.left + x, r.top + y0, length, out)
    }

    private fun band(b: Bands, e: Edge) = when (e) {
        Edge.LEFT -> b.left
        Edge.TOP -> b.top
        Edge.RIGHT -> b.right
        Edge.BOTTOM -> b.bottom
    }

    /** T07's loop. Returns the band and how many times the window was widened. */
    private fun refine(o: Original, k: Int, edge: Edge): Pair<Int, Int> {
        val reduced = Reduced(o, k)
        val coarse = band(detectBands(reduced, IntRect(0, 0, reduced.width, reduced.height), setOf(edge)), edge)
        val horizontal = edge == Edge.LEFT || edge == Edge.RIGHT
        val factor = if (horizontal) reduced.width.toDouble() / o.width else reduced.height.toDouble() / o.height
        val region = IntRect(0, 0, o.width, o.height)
        val side = if (horizontal) o.width else o.height
        var w = refineWindow(region, edge, coarse, factor)
        var r = refineBand(Strip(o, w), edge)
        var widened = 0
        while (r.reachedEnd && (if (horizontal) w.width else w.height) < side) {
            w = widenWindow(region, edge, w)
            r = refineBand(Strip(o, w), edge)
            widened++
        }
        val exact = if (r.reachedEnd || isBlankAxis(side, r.band, 0)) 0 else r.band
        return exact to widened
    }

    @Test
    fun refinementEqualsFullResolutionDetection() {
        var widenedCases = 0
        var plainWidened = 0
        var hairCases = 0
        val t0 = System.nanoTime()
        for (seed in 1..2000) {
            val rnd = Random(seed)
            val w = rnd.nextInt(16, 2401)
            val h = rnd.nextInt(16, 1081)
            val edge = Edge.values()[rnd.nextInt(4)]
            val side = if (edge == Edge.LEFT || edge == Edge.RIGHT) w else h
            val margin = minOf(rnd.nextInt(0, 301), side - 1)
            val c = EmptySpaceTest.opaque(rnd.nextInt(30, 226), rnd.nextInt(30, 226), rnd.nextInt(30, 226))
            val kind = rnd.nextInt(4) // 0 plain, 1 noisy, 2 gradient, 3 hairline
            val noise = if (kind == 1) rnd.nextInt(1, 9) else 0
            val gradient = if (kind == 2) rnd.nextInt(1, 12) else 0
            val hair = if (kind == 3 && margin > 1) rnd.nextInt(0, margin) else -1
            if (hair >= 0) hairCases++
            val o = Original(w, h, edge, margin, c, noise, gradient, hair, seed)
            val k = rnd.nextInt(2, 17)
            val expected = band(detectBands(o, IntRect(0, 0, w, h), setOf(edge)), edge)
            val (got, widened) = refine(o, k, edge)
            assertEquals("seed $seed ${w}x$h $edge margin $margin kind $kind hair $hair k $k", expected, got)
            if (widened > 0) widenedCases++
            // A margin over half the picture makes the reduced copy look blank (coarse 0, by the blank-axis rule): widening is right there.
            if (widened > 0 && (kind == 0 || kind == 1) && margin < side / 2) plainWidened++
        }
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("REFINE 2000 cases in $ms ms: $widenedCases widened ($plainWidened plain or noisy), $hairCases with a hairline")
        assertEquals("plain and noisy margins need no widening", 0, plainWidened)
        assertTrue(hairCases > 200)
    }

    @Test
    fun aTwoPixelBorderAtAnEighthIsFound() {
        for (edge in Edge.values()) {
            val o = Original(1600, 1000, edge, 2, EmptySpaceTest.opaque(250, 250, 250), 0, 0, -1, 9)
            val reduced = Reduced(o, 8)
            val coarse = detectBands(reduced, IntRect(0, 0, reduced.width, reduced.height), setOf(edge))
            assertEquals(0, band(coarse, edge))
            assertEquals(edge.name, 2 to 0, refine(o, 8, edge))
        }
    }
}
