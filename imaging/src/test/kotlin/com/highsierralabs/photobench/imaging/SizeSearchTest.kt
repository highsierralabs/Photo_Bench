package com.highsierralabs.photobench.imaging

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

class SizeSearchTest {
    /** A fake encoder: each encode is a token; live holds the tokens not yet discarded. */
    private class Encoder(val curve: (Int) -> Long) {
        val live = HashSet<Int>()
        val measured = ArrayList<Int>()
        var next = 0
        suspend fun measure(q: Int): Measured<Int> {
            measured += q
            val t = next++
            live += t
            return Measured(curve(q), t)
        }
        fun discard(t: Int) { assertTrue("discarded twice", live.remove(t)) }
    }

    private fun run(target: Long, e: Encoder) = runBlocking { SizeSearch.run(target, e::measure, e::discard) }

    private fun monotone(rnd: Random): (Int) -> Long {
        val steps = LongArray(101)
        var v = 1000L + rnd.nextInt(5000)
        for (q in 0..100) { v += 1 + rnd.nextInt(2000); steps[q] = v }
        return { q -> steps[q] }
    }

    @Test
    fun fitsAt100InOneEncode() {
        val e = Encoder { it * 10L }
        val r = run(5_000, e)
        assertTrue(r is SizeSearch.Result.Fit)
        r as SizeSearch.Result.Fit
        assertEquals(100, r.quality)
        assertEquals(listOf(100), e.measured)
        assertEquals(setOf(r.measured.encode), e.live)
    }

    @Test
    fun monotoneFindsHighestFittingQuality() {
        val rnd = Random(7)
        repeat(200) {
            val curve = monotone(rnd)
            val target = curve(40 + rnd.nextInt(61)) + rnd.nextInt(3) - 1
            val e = Encoder(curve)
            val r = run(target, e)
            val truth = (40..100).filter { curve(it) <= target }.maxOrNull()
            if (truth == null) {
                assertTrue(r is SizeSearch.Result.Unreachable)
            } else {
                r as SizeSearch.Result.Fit
                assertEquals(truth, r.quality)
                if (truth < 100) assertTrue("q ${truth + 1} was not measured", (truth + 1) in e.measured)
                assertEquals(setOf(r.measured.encode), e.live)
            }
        }
    }

    @Test
    fun atMostSevenEncodes() {
        assertEquals(7, SizeSearch.maxEncodes(40, 100))
        val rnd = Random(3)
        for (t in 0 until 300) {
            val curve = monotone(rnd)
            val e = Encoder(curve)
            run(curve(rnd.nextInt(30, 101)), e)
            assertTrue("${e.measured.size} encodes", e.measured.size <= 7)
            assertEquals(e.measured.size, e.measured.toSet().size)
        }
    }

    @Test
    fun nonMonotoneNeverReturnsOverTarget() {
        val rnd = Random(11)
        repeat(300) {
            val sizes = LongArray(101) { 1000L + rnd.nextInt(100_000) }
            val e = Encoder { sizes[it] }
            val target = 50_000L
            when (val r = run(target, e)) {
                is SizeSearch.Result.Fit -> {
                    assertTrue(r.measured.bytes <= target)
                    assertEquals(sizes[r.quality], r.measured.bytes)
                    // The highest quality measured to fit.
                    assertEquals(e.measured.filter { sizes[it] <= target }.max(), r.quality)
                }
                is SizeSearch.Result.Unreachable -> assertTrue(e.measured.none { sizes[it] <= target })
            }
        }
    }

    @Test
    fun returnedEncodeIsTheMeasuredOne() {
        val e = Encoder { 100L + it * 3L }
        val r = run(300, e) as SizeSearch.Result.Fit
        val count = e.measured.size
        // The returned token is one the search measured, and nothing was encoded after the last measurement.
        assertTrue(r.measured.encode < count)
        assertEquals(r.measured.encode, e.measured.indexOf(r.quality))
        assertEquals(count, e.next)
        assertEquals(r.encodes, count)
    }

    @Test
    fun floorNotFittingIsUnreachable() {
        val e = Encoder { 1000L + it }
        val r = run(10, e)
        assertTrue(r is SizeSearch.Result.Unreachable)
        r as SizeSearch.Result.Unreachable
        assertEquals(1040L, r.floorBytes)
        assertTrue(40 in e.measured)
        assertTrue(e.measured.size <= 7)
        assertTrue(e.live.isEmpty())
    }

    @Test
    fun beatenEncodesAreDropped() {
        val e = Encoder { it * 100L }
        val r = run(8_550, e) as SizeSearch.Result.Fit
        assertEquals(85, r.quality)
        assertEquals(1, e.live.size)
        assertTrue(e.measured.count { it * 100L <= 8_550 } >= 2) // more than one fit was measured and only the best kept
    }

    @Test
    fun cancelBetweenEncodesLeavesNothing() {
        val e = Encoder { it * 100L }
        var calls = 0
        try {
            runBlocking {
                SizeSearch.run(6_000, { q ->
                    calls++
                    if (calls == 4) throw CancellationException("cancelled")
                    e.measure(q)
                }, e::discard)
            }
            fail("no cancellation")
        } catch (x: CancellationException) {
            // expected
        }
        assertTrue("held ${e.live}", e.live.isEmpty())
        assertFalse(e.measured.isEmpty())
    }
}

class ScaleSearchTest {
    private class Renderer(val bytesAt: (Int) -> Long) {
        val live = HashSet<Int>()
        val rendered = ArrayList<Int>()
        suspend fun measure(l: Int): Measured<Int> {
            rendered += l
            live += l
            return Measured(bytesAt(l), l)
        }
        fun discard(l: Int) { live.remove(l) }
    }

    /** Bytes proportional to area, as an encode roughly is. */
    private fun area(perPx: Double, aspect: Double = 0.75): (Int) -> Long = { l -> (l * l * aspect * perPx).toLong() }

    @Test
    fun offerFitsAndIsLargestWithinBracket() {
        val rnd = Random(5)
        repeat(200) {
            val full = 2000 + rnd.nextInt(8000)
            val perPx = 0.2 + rnd.nextDouble() * 2
            val f = area(perPx)
            val target = (f(full) * (0.02 + rnd.nextDouble() * 0.9)).toLong()
            val r = Renderer(f)
            val fit = runBlocking { ScaleSearch.run(full, target, f(full), r::measure, r::discard) }!!
            assertTrue(fit.measured.bytes <= target)
            val truth = (16..full).last { f(it) <= target }
            assertTrue("$full: ${fit.longSide} vs $truth", truth - fit.longSide < maxOf(16, (full * 0.01).toInt()) + 1)
            assertEquals(setOf(fit.longSide), r.live)
        }
    }

    @Test
    fun atMostSixRenders() {
        val rnd = Random(9)
        repeat(300) {
            val full = 1000 + rnd.nextInt(9000)
            val f: (Int) -> Long = { l -> (l * l * 0.5 + rnd.nextInt(5000)).toLong() }
            val r = Renderer(f)
            runBlocking { ScaleSearch.run(full, (full * full * 0.5 * rnd.nextDouble()).toLong() + 1, f(full), r::measure, r::discard) }
            assertTrue("${r.rendered.size}", r.rendered.size <= 6)
        }
    }

    @Test
    fun firstGuessFromBytesAt80() {
        // A quarter of the bytes: half the long side, times 0.95.
        assertEquals((8000 * 0.5 * 0.95).toInt(), ScaleSearch.firstGuess(8000, 1_000_000, 4_000_000))
        val r = Renderer(area(1.0))
        runBlocking { ScaleSearch.run(8000, 1_000_000, 4_000_000, r::measure, r::discard) }
        assertEquals(3800, r.rendered.first())
    }

    @Test
    fun tooSmallTargetGivesNoOffer() {
        val r = Renderer { 1_000_000L } // nothing is ever small enough
        val fit = runBlocking { ScaleSearch.run(4000, 100, 50_000_000, r::measure, r::discard) }
        assertNull(fit)
        assertTrue(r.live.isEmpty())
        assertTrue(r.rendered.size <= 6)
        assertNull(runBlocking { ScaleSearch.run(16, 100, 1000, r::measure, r::discard) })
    }

    @Test
    fun pngTargetFullSizeWhenEstimateFits() {
        assertTrue(PngProgressEstimate.tryFullSize(900, 1000))
        assertFalse(PngProgressEstimate.tryFullSize(901, 1000))
    }

    @Test
    fun pngTargetAtMostFiveEncodes() {
        val f = area(3.0)
        val r = Renderer(f)
        runBlocking { ScaleSearch.run(6000, f(6000) / 7, f(6000), r::measure, r::discard, maxRenders = 4) }
        assertTrue(r.rendered.size <= 4) // plus the one full-size attempt: at most five
    }
}

class PngProgressEstimateTest {
    @Test
    fun bandEstimateTimesSixteen() {
        assertEquals(16_000L, PngProgressEstimate.total(1_000))
    }

    @Test
    fun fractionCappedUntilDone() {
        assertEquals(0.5f, PngProgressEstimate.fraction(500, 1000, false), 1e-6f)
        assertEquals(0.95f, PngProgressEstimate.fraction(5000, 1000, false), 1e-6f)
        assertEquals(1f, PngProgressEstimate.fraction(10, 1000, true), 1e-6f)
        assertEquals(0f, PngProgressEstimate.fraction(10, 0, false), 1e-6f)
    }
}
