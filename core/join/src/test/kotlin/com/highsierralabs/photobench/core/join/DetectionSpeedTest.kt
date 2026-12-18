package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.IntRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A tripwire, not a benchmark: a phone-sized grid, four edges, 120-px margins, under 30 ms on this PC (median of 15). */
class DetectionSpeedTest {
    @Test
    fun fourEdgesOfAPhoneSizedGrid() {
        val g = EmptySpaceTest.framed(1080, 2400, 120, 120, 120, 120)
        val region = IntRect(0, 0, 1080, 2400)
        repeat(10) { detectBands(g, region, EmptySpaceTest.ALL) }
        val times = LongArray(15) {
            val t0 = System.nanoTime()
            val b = detectBands(g, region, EmptySpaceTest.ALL)
            val t = System.nanoTime() - t0
            assertEquals(Bands(120, 120, 120, 120, false, false), b)
            t
        }
        times.sort()
        val median = times[times.size / 2] / 1e6
        println("SPEED detectBands 1080x2400, four edges, 120 px margins: median %.2f ms, max %.2f ms".format(median, times.last() / 1e6))
        assertTrue("median $median ms", median < 30.0)
    }
}
