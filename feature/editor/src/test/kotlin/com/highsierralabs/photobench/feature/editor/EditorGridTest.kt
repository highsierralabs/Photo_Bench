package com.highsierralabs.photobench.feature.editor

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.4.2: the grid's patterns and its setting (T05 plan, the grid entry). */
class EditorGridTest {
    private class MemoryStore(var stored: GridSetting? = null) : GridStore {
        var saves = 0
        override fun load(): GridSetting = stored ?: GridSetting()
        override fun save(setting: GridSetting) {
            stored = setting
            saves++
        }
    }

    @Test
    fun thePatternsPutTheirLinesWhereTheirNamesSay() {
        assertArrayEquals(floatArrayOf(1f / 3f, 2f / 3f), GridPattern.THIRDS.fractions, 1e-6f)
        assertArrayEquals(floatArrayOf(0.25f, 0.5f, 0.75f), GridPattern.QUARTERS.fractions, 1e-6f)
        val (a, b) = GridPattern.GOLDEN.fractions.let { it[0] to it[1] }
        val phi = (1.0 + Math.sqrt(5.0)) / 2.0
        // Symmetric, and the whole is to the larger part as the larger part is to the smaller.
        assertEquals(1.0, (a + b).toDouble(), 1e-6)
        assertEquals(phi, 1.0 / b, 1e-5)
        assertEquals(phi, b.toDouble() / a, 1e-5)
    }

    @Test
    fun theGridStartsOffWithThirdsForACropDrag() {
        val g = EditorGrid(MemoryStore())
        assertFalse(g.shown)
        assertNull(g.choice)
        assertEquals(GridPattern.THIRDS, g.pattern)
        assertEquals(GridPattern.THIRDS, EditorGrid().pattern)
    }

    @Test
    fun noneHidesTheGridAndKeepsThePatternForTheCrop() {
        val store = MemoryStore()
        val g = EditorGrid(store)
        g.choose(GridPattern.QUARTERS)
        assertTrue(g.shown)
        assertEquals(GridPattern.QUARTERS, g.choice)
        g.choose(null)
        assertFalse(g.shown)
        assertNull(g.choice)
        assertEquals("the crop's drag keeps the last pattern chosen", GridPattern.QUARTERS, g.pattern)
        assertEquals(GridSetting(false, GridPattern.QUARTERS), store.stored)
    }

    @Test
    fun theChoiceIsStoredAndReadBack() {
        val store = MemoryStore()
        EditorGrid(store).choose(GridPattern.GOLDEN)
        val again = EditorGrid(store)
        assertTrue(again.shown)
        assertEquals(GridPattern.GOLDEN, again.choice)
        val saves = store.saves
        again.choose(GridPattern.GOLDEN)
        assertEquals("the same choice again writes nothing", saves, store.saves)
    }

    @Test
    fun everyPatternHasATagThatReadsBack() {
        for (p in GridPattern.entries) assertEquals(p, GridPattern.ofTag(p.tag))
        assertNull(GridPattern.ofTag("5x5"))
        assertNull(GridPattern.ofTag(null))
        assertEquals("pb.editor.grid.none", GridTags.choice(null))
        assertEquals("pb.editor.grid.golden", GridTags.choice(GridPattern.GOLDEN))
    }
}
