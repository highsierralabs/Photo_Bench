package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.Trim
import org.junit.Assert.assertEquals
import org.junit.Test

class ExtremeShapesTest {
    private fun all(sizes: List<Pair<Int, Int>>, check: (JoinDoc) -> Unit) {
        val n = sizes.size
        val grids = layoutsFor(n) + listOf(JoinGrid(1, n), JoinGrid(n, 1))
        for (g in grids.distinct()) for (mode in GridMode.values()) for (gap in intArrayOf(0, 2)) for (border in listOf(false, true)) {
            check(J.doc(sizes, g.rows, g.cols, mode, gap, border))
        }
    }

    @Test
    fun onePixelPictures() {
        all(List(4) { 1 to 1 }) { d ->
            val l = layout(d)
            J.checkInvariants(d, l, Limits.PIXEL_CAP, Limits.MAX_SIDE)
            J.checkCoverage(d, l, expectFull = d.mode != GridMode.FIT)
        }
        val l = layout(J.doc(List(9) { 1 to 1 }, 3, 3))
        assertEquals(IntSize(3, 3), l.canvas)
    }

    @Test
    fun hairsAndSlivers() {
        val sizes = J.sizes(1, 10000, 10000, 1, 1, 10000, 10000, 1)
        for (n in 2..4) all(sizes.take(n)) { d ->
            val l = layout(d)
            J.checkInvariants(d, l, Limits.PIXEL_CAP, Limits.MAX_SIDE)
            val small = layout(d, cap = 10_000)
            J.checkInvariants(d, small, 10_000)
        }
    }

    @Test
    fun onePixelTrimmedRemains() {
        val base = J.doc(J.sizes(400, 300, 300, 400, 500, 200, 200, 500), 2, 2)
        val d0 = base.copy(cells = base.cells.mapIndexed { i, c ->
            when (i) {
                0 -> c.copy(trim = Trim(left = 399))
                1 -> c.copy(trim = Trim(top = 399))
                2 -> c.copy(trim = Trim(left = 250, right = 249, top = 100, bottom = 99))
                else -> c
            }
        })
        for (mode in GridMode.values()) for (g in listOf(JoinGrid(2, 2), JoinGrid(1, 4), JoinGrid(4, 1))) {
            val d = d0.copy(mode = mode, grid = g)
            J.checkInvariants(d, layout(d), Limits.PIXEL_CAP, Limits.MAX_SIDE)
            J.checkInvariants(d, layout(d, cap = 10_000), 10_000)
        }
    }

    @Test
    fun zeroSizedSourcesDoNotBreakIt() {
        val d = J.doc(J.sizes(0, 0, 100, 0, 100, 100), 1, 3)
        J.checkInvariants(d, layout(d))
    }
}
