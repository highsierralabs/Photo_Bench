package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/** M2: the closed forms against brute-force searches written here. */
class InscribedRectTest {
    private val presetRatios = AspectPreset.values().mapNotNull { it.ratio(IntSize(3, 2)) } + listOf(0.01, 100.0)
    private val angles = listOf(0.0, 45.0, -45.0, 89.9, 0.1, -0.1)

    /** Brute force: bisection on the width of a box of aspect a centred at (cx, cy), containment by cross products. */
    private fun bruteWidth(v: DoubleArray, cx: Double, cy: Double, a: Double, limit: Double): Double {
        if (!Brute.containsPoint(v, cx, cy, 0.0)) return 0.0
        var lo = 0.0
        var hi = limit
        repeat(200) {
            val mid = (lo + hi) / 2.0
            val b = RectD(cx - mid / 2, cy - mid / (2 * a), cx + mid / 2, cy + mid / (2 * a))
            if (Brute.containsBox(v, b, 0.0)) lo = mid else hi = mid
            if (hi - lo <= 1e-12 * max(1.0, hi)) return lo
        }
        return lo
    }

    @Test fun ofAspectIsTheLargestBoxAtItsCentre() {
        val gen = Gen(20261217)
        var outside = 0
        for (case in 0 until 3000) {
            val w = exp(gen.range(0.0, ln(9000.0))).let { if (gen.rnd.nextInt(5) == 0) Math.rint(it) else it }
            val h = exp(gen.range(0.0, ln(9000.0)))
            val angle = if (case < angles.size * 50) angles[case % angles.size] else gen.range(-45.0, 45.0)
            val a = if (gen.bool()) presetRatios[gen.int(0, presetRatios.size - 1)] else exp(gen.range(ln(0.01), ln(100.0)))
            val cx = gen.range(-0.2, 1.2) * w
            val cy = gen.range(-0.2, 1.2) * h
            val v = Brute.vertices(w, h, angle)
            val box = Inscribed.ofAspect(w, h, angle, a, cx, cy)
            val ctx = "case $case: w=$w h=$h angle=$angle a=$a c=($cx, $cy) -> $box"
            assertTrue(ctx, Brute.finite(box))
            val bf = bruteWidth(v, cx, cy, a, 4.0 * (w + h) * max(1.0, a))
            if (bf == 0.0 && box.width == 0.0) { outside++; continue }
            assertTrue("$ctx fits", Brute.containsBox(v, box, 1e-6))
            assertEquals("$ctx centre x", cx, box.centerX, 1e-9 * max(1.0, abs(cx)))
            assertEquals("$ctx aspect", a, box.width / box.height, 1e-9 * a)
            if (box.width > 1e-3) {
                assertFalse("$ctx grown by 1e-6 still fits", Brute.containsBox(v, Brute.scaled(box, 1.0 + 1e-6), 0.0))
            }
            assertEquals("$ctx against brute force ($bf)", bf, box.width, 1e-6 * max(bf, 1e-3))
        }
        assertTrue("some centres were outside R ($outside)", outside > 50)
    }

    @Test fun largestOfAspectIsCentredAtO() {
        val gen = Gen(7)
        for (case in 0 until 500) {
            val w = gen.range(1.0, 9000.0); val h = gen.range(1.0, 9000.0)
            val angle = gen.range(-45.0, 45.0)
            val a = presetRatios[gen.int(0, presetRatios.size - 1)]
            val box = Inscribed.largestOfAspect(w, h, angle, a)
            assertEquals(w / 2, box.centerX, 1e-9 * w); assertEquals(h / 2, box.centerY, 1e-9 * h)
            // No other centre does better (symmetry plus convexity): sample a few.
            repeat(5) {
                val other = Inscribed.ofAspect(w, h, angle, a, gen.range(0.0, w), gen.range(0.0, h))
                assertTrue(other.width <= box.width * (1 + 1e-12))
            }
        }
    }

    private fun areaAt(w: Double, h: Double, angle: Double, logA: Double): Double {
        val b = Inscribed.largestOfAspect(w, h, angle, exp(logA))
        return b.width * b.height
    }

    @Test fun largestAreaBeatsABruteForceOverAspects() {
        val gen = Gen(99)
        val frames = listOf(400.0 to 300.0, 301.0 to 199.0, 1000.0 to 1000.0, 9000.0 to 40.0, 40.0 to 9000.0, 8160.0 to 6120.0, 1.0 to 1.0, 3.0 to 2000.0)
        val cases = frames.flatMap { f -> listOf(0.1, 3.0, 7.3, 15.0, 30.0, 44.9, 45.0, -12.5, -45.0, gen.range(-45.0, 45.0)).map { f to it } }
        val lo = ln(1.0 / 200.0); val hi = ln(200.0)
        val n = 20000
        for ((f, angle) in cases) {
            val (w, h) = f
            var bestI = 0
            var best = -1.0
            for (i in 0..n) {
                val ar = areaAt(w, h, angle, lo + (hi - lo) * i / n)
                if (ar > best) { best = ar; bestI = i }
            }
            // Golden-section refinement between the neighbours of the best grid point.
            var a = lo + (hi - lo) * max(0, bestI - 1) / n
            var b = lo + (hi - lo) * minOf(n, bestI + 1) / n
            val g = (sqrt(5.0) - 1) / 2
            repeat(100) {
                val x1 = b - g * (b - a); val x2 = a + g * (b - a)
                if (areaAt(w, h, angle, x1) < areaAt(w, h, angle, x2)) a = x1 else b = x2
            }
            best = max(best, areaAt(w, h, angle, (a + b) / 2))
            val box = Inscribed.largestArea(w, h, angle)
            val ctx = "frame ${w}x$h angle $angle: $box area ${box.width * box.height} vs brute $best"
            assertTrue(ctx, Brute.containsBox(w, h, angle, box, 1e-6))
            assertTrue(ctx, box.width * box.height >= best * (1 - 1e-6))
            assertEquals(ctx, w / 2, box.centerX, 1e-9 * w)
            assertEquals(ctx, h / 2, box.centerY, 1e-9 * h)
        }
    }

    @Test fun knownValues() {
        for ((w, h) in listOf(400.0 to 300.0, 301.0 to 199.0, 1.0 to 1.0, 8160.0 to 6120.0)) {
            assertEquals(RectD(0.0, 0.0, w, h), Inscribed.largestArea(w, h, 0.0))
            assertEquals(RectD(0.0, 0.0, w, h), Inscribed.largestOfAspect(w, h, 0.0, AspectPreset.ORIGINAL.ratio(IntSize(w.toInt(), h.toInt()))!!))
        }
        val sq = Inscribed.largestArea(1000.0, 1000.0, 45.0)
        assertEquals(1000 / sqrt(2.0), sq.width, 1e-9)
        assertEquals(1000 / sqrt(2.0), sq.height, 1e-9)
        val sq1 = Inscribed.largestOfAspect(1000.0, 1000.0, 45.0, 1.0)
        assertEquals(1000 / sqrt(2.0), sq1.width, 1e-9)
        // Under Free the aspect follows the angle.
        val a10 = Inscribed.largestArea(400.0, 300.0, 10.0).let { it.width / it.height }
        val a30 = Inscribed.largestArea(400.0, 300.0, 30.0).let { it.width / it.height }
        assertTrue("$a10 vs $a30", abs(a10 - a30) > 1e-3)
    }
}
