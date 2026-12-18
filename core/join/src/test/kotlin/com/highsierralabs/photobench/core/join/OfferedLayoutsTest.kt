package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.Limits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferedLayoutsTest {
    private fun g(s: String): JoinGrid = s.split("x").let { JoinGrid(it[0].toInt(), it[1].toInt()) }

    @Test
    fun theWholeTable() {
        val table = mapOf(
            0 to "", 1 to "",
            2 to "1x2 2x1",
            3 to "1x3 3x1 2x2",
            4 to "2x2 1x4 4x1 2x3",
            5 to "2x3 3x2",
            6 to "2x3 3x2",
            7 to "3x3", 8 to "3x3", 9 to "3x3",
            10 to "", 11 to "", 12 to "",
        )
        for ((n, want) in table) {
            val expected = if (want.isEmpty()) emptyList() else want.split(" ").map { g(it) }
            assertEquals("n = $n", expected, layoutsFor(n))
        }
        assertEquals(emptyList<JoinGrid>(), layoutsFor(-1))
    }

    @Test
    fun theRuleBehindTheTable() {
        // Rows and columns need exactly n; a grid fits when no row is wholly empty: (r - 1) * c < n <= r * c.
        val grids = listOf("1x2", "2x1", "1x3", "3x1", "1x4", "4x1", "2x2", "2x3", "3x2", "3x3").map { g(it) }
        for (n in 0..12) for (grid in grids) {
            val line = grid.rows == 1 || grid.cols == 1
            val fits = n in Limits.JOIN_MIN_CELLS..Limits.JOIN_MAX_CELLS &&
                if (line) grid.rows * grid.cols == n else (grid.rows - 1) * grid.cols < n && n <= grid.rows * grid.cols
            assertEquals("$grid for $n", fits, isOffered(grid, n))
        }
    }

    @Test
    fun namedRefusals() {
        assertFalse(isOffered(g("3x2"), 4))
        assertFalse(isOffered(g("3x3"), 6))
        assertFalse(isOffered(g("1x4"), 3))
        assertTrue(isOffered(g("2x3"), 4))
        assertTrue(isOffered(g("2x2"), 3))
    }
}
