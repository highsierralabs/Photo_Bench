package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.FillOffset
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.Trim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

/** 5,000 seeded random docs; a failure names its seed and the doc, so it can be pinned as a named case. */
class LayoutPropertyTest {
    private fun randomDoc(seed: Int): Pair<JoinDoc, Long> {
        val rnd = Random(seed)
        val n = rnd.nextInt(2, 10)
        val cells = List(n) { i ->
            val aspect = exp(rnd.nextDouble(ln(1.0 / 200), ln(200.0)))
            var w = rnd.nextInt(1, 9001)
            var h = (w / aspect).toInt().coerceIn(1, 9000)
            if (rnd.nextInt(10) == 0) { w = rnd.nextInt(1, 4); h = rnd.nextInt(1, 4) }
            fun t(side: Int) = when (rnd.nextInt(4)) {
                0 -> 0
                1 -> rnd.nextInt(0, side / 3 + 1)
                2 -> rnd.nextInt(0, side + 2)
                else -> rnd.nextInt(0, 20)
            }
            val trim = Trim(t(w), t(h), t(w), t(h))
            val fill = FillOffset(rnd.nextDouble(-1.0, 1.0), if (rnd.nextBoolean()) 0.0 else rnd.nextDouble(-1.0, 1.0))
            J.cell(i, w, h, trim, fill)
        }
        val grids = layoutsFor(n)
        val grid: JoinGrid = grids[rnd.nextInt(grids.size)]
        val mode = GridMode.values()[rnd.nextInt(3)]
        val doc = JoinDoc(cells, grid, mode, rnd.nextInt(0, 51), border = rnd.nextBoolean())
        val cap = exp(rnd.nextDouble(ln(10_000.0), ln(64_000_000.0))).toLong()
        return doc to cap
    }

    @Test
    fun invariantsHoldForRandomDocs() {
        var capped = 0
        var gapReduced = 0
        var hardSide = 0
        for (seed in 1..5000) {
            val (d, cap) = randomDoc(seed)
            val what = "seed $seed cap $cap ${J.describe(d)}"
            val l = layout(d, cap = cap)
            J.checkInvariants(d, l, cap, Limits.MAX_SIDE, what)
            assertEquals(what, l, layout(d, cap = cap))
            if (l.capped) capped++
            if (isTight(d)) {
                val b = if (d.border) d.gap else 0
                for (row in rowsOf(d)) {
                    val last = l.cells[row.last].dst.right
                    // The gap may have been reduced under a tiny cap: the right edge then meets the canvas minus that border.
                    assertTrue(what, last == l.canvas.width - b || l.capped)
                    if (!l.capped) assertEquals(what, l.canvas.width - b, last)
                }
            } else if (d.mode == GridMode.FILL) {
                for (c in l.cells) {
                    assertEquals(what, c.slot.width.toDouble() / c.slot.height, c.src.width / c.src.height, 1e-6 * (1 + c.slot.width.toDouble() / c.slot.height))
                }
            }
            val b = if (d.border) d.gap else 0
            if (l.cells.isNotEmpty() && l.cells[0].slot.left < b) gapReduced++
            val natural = layout(d, cap = Long.MAX_VALUE)
            assertEquals(what, natural.natural, l.natural)
            // The natural layout is capped only by HARD_SIDE (2^30 px a side), which a 1-px sliver next to wide pictures can pass.
            val huge = l.natural.width > HARD_SIDE || l.natural.height > HARD_SIDE
            assertEquals(what, huge, natural.capped)
            if (huge) hardSide++
            if (!l.capped) assertEquals(what, natural, l)
            else assertTrue(what, l.scale < 1.0 + 1e-12 && (l.natural.pixels > cap || l.natural.width > Limits.MAX_SIDE || l.natural.height > Limits.MAX_SIDE))
        }
        println("PROPERTY 5000 docs: $capped capped, $gapReduced with the gap reduced, $hardSide natural past HARD_SIDE")
        assertTrue("both capped and uncapped cases", capped in 500..4900)
    }
}
