package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinGrid
import org.junit.Test
import kotlin.random.Random

/** No pixel covered twice; with gap 0 the content area covered exactly once; with a gap, only gaps and border uncovered. */
class LayoutCoverageTest {
    private val shapes = J.sizes(400, 300, 300, 400, 500, 200, 200, 500, 640, 480, 333, 777, 1000, 1000, 120, 900, 900, 120)

    @Test
    fun rowsColumnsAndTightGrids() {
        for (n in 2..9) for (grid in layoutsFor(n)) for (gap in intArrayOf(0, 1, 5, 17)) for (border in listOf(false, true)) {
            val d = J.doc(shapes.take(n), grid.rows, grid.cols, GridMode.TIGHT, gap, border)
            val l = layout(d, cap = 400_000)
            J.checkInvariants(d, l, cap = 400_000)
            J.checkCoverage(d, l, expectFull = true)
        }
    }

    @Test
    fun fillGridsCoverTheirSlots() {
        for (n in 2..9) for (grid in layoutsFor(n)) for (gap in intArrayOf(0, 3)) for (border in listOf(false, true)) {
            val d = J.doc(shapes.take(n), grid.rows, grid.cols, GridMode.FILL, gap, border)
            val l = layout(d, cap = 400_000)
            J.checkInvariants(d, l, cap = 400_000)
            J.checkCoverage(d, l, expectFull = true)
        }
    }

    @Test
    fun fitGridsNeverOverlap() {
        for (n in 2..9) for (grid in layoutsFor(n)) for (gap in intArrayOf(0, 3)) {
            val d = J.doc(shapes.take(n), grid.rows, grid.cols, GridMode.FIT, gap, true)
            val l = layout(d, cap = 400_000)
            J.checkInvariants(d, l, cap = 400_000)
            J.checkCoverage(d, l, expectFull = false)
        }
    }

    @Test
    fun randomSmallTightLayoutsAreCrackFree() {
        val rnd = Random(3031)
        repeat(300) {
            val n = rnd.nextInt(2, 10)
            val grid: JoinGrid = layoutsFor(n).let { it[rnd.nextInt(it.size)] }
            val sizes = List(n) { rnd.nextInt(1, 400) to rnd.nextInt(1, 400) }
            val d = J.doc(sizes, grid.rows, grid.cols, GridMode.TIGHT, rnd.nextInt(0, 6), rnd.nextBoolean())
            val l = layout(d, cap = 250_000)
            J.checkInvariants(d, l, cap = 250_000)
            J.checkCoverage(d, l, expectFull = true)
        }
    }
}
