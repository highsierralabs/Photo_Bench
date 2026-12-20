package com.highsierralabs.photobench.feature.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

/** 1.4.1: the levels, the pinch's step rule, the full-frame switch and the aspect memory. */
class GalleryZoomTest {
    /** The grid's columns for a level on a window [widthDp] wide at [density], as the screen computes them (px, rounded as Compose rounds dp). */
    private fun columnsAt(widthDp: Float, density: Float): (Int) -> Int {
        val gap = (4 * density).roundToInt()
        val available = (widthDp * density).roundToInt() - 2 * gap
        return { dp -> GridLevels.columns(available, (dp * density).roundToInt(), gap) }
    }

    /** Every level reached by stepping from the smallest tiles to the biggest, as column counts. */
    private fun walk(columnsOf: (Int) -> Int): List<Int> {
        var dp = GridLevels.TILE_DP.first()
        val out = arrayListOf(columnsOf(dp))
        while (true) {
            dp = GridLevels.next(dp, 1, columnsOf) ?: break
            out += columnsOf(dp)
        }
        return out
    }

    @Test
    fun aPortraitPhoneStepsThroughSixToOneColumns() {
        // The phone AVD: 1080 px at 2.625 (411 dp); a 448 dp phone at 3.0; a small 360 dp phone at 3.0.
        assertEquals(listOf(6, 5, 4, 3, 2, 1), walk(columnsAt(411.4f, 2.625f)))
        assertEquals(listOf(6, 5, 4, 3, 2, 1), walk(columnsAt(448f, 3f)))
        assertEquals(listOf(5, 4, 3, 2, 1), walk(columnsAt(360f, 3f)))
    }

    @Test
    fun theStartingLevelIsTheOldAdaptiveGrid() {
        // 1.4.0: GridCells.Adaptive(104.dp) with 4 dp gaps and padding: (available + gap) / (104 dp + gap).
        assertEquals(104, GridLevels.DEFAULT_TILE_DP)
        assertEquals(GridLevels.DEFAULT_TILE_DP, GridLevels.nearest(null))
        assertEquals(3, columnsAt(411.4f, 2.625f)(104))
        assertEquals(4, columnsAt(448f, 3f)(104))
        // The same level gives about the same tile in a wider window, so more columns (an 867 dp window).
        assertEquals(7, columnsAt(867f, 2.625f)(104))
    }

    @Test
    fun aLevelGivesMoreColumnsInLandscapeAtTheSameTileSize() {
        val portrait = columnsAt(411.4f, 2.625f)
        val landscape = columnsAt(867f, 2.625f)
        for (dp in GridLevels.TILE_DP) assertTrue("$dp dp", landscape(dp) > portrait(dp))
        assertEquals(3, landscape(240))
        assertEquals(1, portrait(240))
    }

    @Test
    fun aStepSkipsALevelWithTheSameCountAndClampsAtTheEnds() {
        val c = columnsAt(411.4f, 2.625f)
        // 104 and 120 both give three columns at 411 dp: out from 104 goes to 160 (two), in from 120 to 92 (four).
        assertEquals(160, GridLevels.next(104, 1, c))
        assertEquals(92, GridLevels.next(120, -1, c))
        assertEquals(92, GridLevels.next(104, -1, c))
        assertNull(GridLevels.next(240, 1, c))
        assertNull(GridLevels.next(62, -1, c))
        // A level beyond which nothing changes the count is an end too (a very narrow window: one column throughout).
        val narrow = columnsAt(120f, 2.625f)
        assertNull(GridLevels.next(62, 1, narrow))
    }

    @Test
    fun aStoredWidthIsMappedOntoTheLevels() {
        assertEquals(104, GridLevels.nearest(104))
        assertEquals(240, GridLevels.nearest(900))
        assertEquals(62, GridLevels.nearest(1))
        assertEquals(104, GridLevels.nearest(0))
        assertEquals(92, GridLevels.nearest(98)) // a tie goes to the smaller
    }

    @Test
    fun fullFrameAtThreeColumnsOrFewer() {
        assertTrue(GridLevels.fullFrame(1))
        assertTrue(GridLevels.fullFrame(3))
        assertFalse(GridLevels.fullFrame(4))
        assertFalse(GridLevels.fullFrame(6))
        // The aspect a full-frame tile gets: square until known, the picture's own, held to 1:3 .. 3:1.
        assertEquals(1f, GridLevels.shownAspect(null), 0f)
        assertEquals(0.75f, GridLevels.shownAspect(0.75f), 0f)
        assertEquals(4f / 3f, GridLevels.shownAspect(4f / 3f), 0f)
        assertEquals(3f, GridLevels.shownAspect(15f), 0f)
        assertEquals(1f / 3f, GridLevels.shownAspect(0.015f), 1e-6f)
        assertEquals(1f, GridLevels.shownAspect(Float.NaN), 0f)
        // Folder tiles: square in the square grid; in full frame at most 140 dp tall (a band beyond).
        assertEquals(1f, GridLevels.folderAspect(250f, fullFrame = false), 0f)
        assertEquals(1f, GridLevels.folderAspect(131f, fullFrame = true), 0f)
        assertEquals(403f / 140f, GridLevels.folderAspect(403f, fullFrame = true), 1e-4f)
        assertEquals(300f / 140f, GridLevels.folderAspect(300f, fullFrame = true), 1e-4f)
    }

    @Test
    fun thumbnailsAreAskedAtTheTileWidthAndABiggerOneIsReused() {
        assertEquals(384, GridLevels.thumbPx(353.5f))
        assertEquals(64, GridLevels.thumbPx(10f))
        assertEquals(1088, GridLevels.thumbPx(1058f))
        assertTrue(GridLevels.thumbNeedsLoad(null, 384))
        assertTrue(GridLevels.thumbNeedsLoad(192, 384))
        assertFalse(GridLevels.thumbNeedsLoad(384, 384))
        assertFalse(GridLevels.thumbNeedsLoad(1088, 192))
        // Full frame: a narrow thumbnail asked for a square crop is asked again; one asked for full frame is not.
        assertTrue(GridLevels.thumbNeedsLoad(384, 384, fullFrame = true, heldFullFrame = false, heldWidth = 266))
        assertFalse(GridLevels.thumbNeedsLoad(384, 384, fullFrame = true, heldFullFrame = true, heldWidth = 266))
        assertFalse(GridLevels.thumbNeedsLoad(384, 384, fullFrame = true, heldFullFrame = false, heldWidth = 400))
        assertFalse(GridLevels.thumbNeedsLoad(384, 384, fullFrame = false, heldFullFrame = false, heldWidth = 266))
    }

    @Test
    fun aFullFrameThumbnailIsAskedWideEnough() {
        // Square crops and landscape or unknown pictures: the tile width, as 1.4.0.
        assertEquals(384, GridLevels.thumbRequest(384, false, 2f / 3f))
        assertEquals(384, GridLevels.thumbRequest(384, true, null))
        assertEquals(384, GridLevels.thumbRequest(384, true, 1.5f))
        // A portrait picture in full frame: its long side at the tile's width (2:3 -> 576), never past 3x.
        assertEquals(576, GridLevels.thumbRequest(384, true, 2f / 3f))
        assertEquals(1152, GridLevels.thumbRequest(384, true, 0.01f))
        // The provider's 266x400 for 384 (an 800x1200 picture): ask again at 578; none when wide enough, for a crop, or
        // when the provider gave its whole picture (long side short of the size asked).
        assertEquals(578, GridLevels.thumbRetry(384, true, 384, 266, 400))
        assertNull(GridLevels.thumbRetry(384, true, 384, 400, 266))
        assertNull(GridLevels.thumbRetry(384, false, 384, 266, 400))
        assertNull(GridLevels.thumbRetry(1088, true, 1088, 800, 1000))
        assertNull(GridLevels.thumbRetry(384, true, 576, 384, 576))
        // A thumbnail far bigger than its tile shows is scaled down before it is kept: the shown side to px.
        assertEquals(1088 to 1445, GridLevels.thumbShrink(1088, true, 1536, 2040))
        assertEquals(384 to 512, GridLevels.thumbShrink(384, false, 600, 800))
        assertEquals(576 to 864, GridLevels.thumbShrink(576, true, 800, 1200))
        assertNull(GridLevels.thumbShrink(576, true, 700, 1050)) // 700 is under 1.25 x 576
        assertNull(GridLevels.thumbShrink(384, false, 266, 400))
        assertNull(GridLevels.thumbShrink(384, true, 0, 400))
    }

    /** Runs spans through the rule against a level index clamped to 0..max; returns the index after each span. */
    private fun run(spans: List<Float>, startIndex: Int, max: Int): List<Int> {
        val p = PinchSteps()
        var i = startIndex
        p.start(spans.first())
        return spans.drop(1).map { s ->
            p.update(s) { d -> val to = i + d; if (to in 0..max) { i = to; true } else false }
            i
        }
    }

    @Test
    fun oneStepPerThresholdFromWhereTheLastStepHappened() {
        // Spreading from 100: a step at 125, the next at 156.25; nothing between.
        assertEquals(listOf(0, 1, 1, 2), run(listOf(100f, 124f, 125f, 150f, 157f), 0, 9))
        // Pinching in: 80, then 64.
        assertEquals(listOf(5, 4, 4, 3), run(listOf(100f, 81f, 80f, 70f, 64f), 5, 9))
        // A jump across two thresholds in one event takes two steps.
        assertEquals(listOf(2), run(listOf(100f, 160f), 0, 9))
        // Turning back steps down only below 0.8 of the last step's span (125 -> 100).
        assertEquals(listOf(1, 1, 0), run(listOf(100f, 125f, 101f, 100f), 0, 9))
    }

    @Test
    fun theStepsClampAtTheEndsAndATurnBackRespondsAtOnce() {
        // At the last level, spreading further steps no more; the reference follows the span, so pinching back by 0.8 of
        // the widest span steps down at once.
        assertEquals(listOf(1, 1, 1, 0), run(listOf(100f, 125f, 300f, 400f, 320f), 0, 1))
        // At the first level, pinching in further does nothing; spreading back by 1.25 of the narrowest steps up.
        assertEquals(listOf(0, 0, 1), run(listOf(100f, 50f, 20f, 25f), 0, 5))
        // A span of zero or less is ignored.
        val p = PinchSteps()
        p.start(0f)
        assertEquals(0, p.update(100f) { true })
        assertEquals(1, p.update(125f) { true })
    }

    @Test
    fun aspectsAreRememberedByIdAndModifiedTime() {
        val m = AspectMemory(maxEntries = 3)
        m.put("a", 1L, 4000, 3000)
        m.put("b", 1L, 3000, 4000)
        assertEquals(4f / 3f, m.get("a", 1L)!!, 1e-6f)
        assertEquals(0.75f, m.get("b", 1L)!!, 1e-6f)
        assertNull("another modified time is another picture", m.get("a", 2L))
        m.put("c", 1L, 0, 10) // nothing for an empty size
        assertNull(m.get("c", 1L))
        m.get("a", 1L)
        m.put("d", 1L, 1, 1)
        m.put("e", 1L, 1, 1)
        assertEquals(3, m.size())
        assertNull("the least recently used goes first", m.get("b", 1L))
        assertEquals(4f / 3f, m.get("a", 1L)!!, 1e-6f)
    }

    @Test
    fun theItemUnderTheFingersStaysUnderThem() {
        // An item 100..400 (300 tall) with the fingers at 250 (half way): at 600 tall its top goes to -50.
        assertEquals(-50f, anchoredTop(250f, 100f, 300f, 600f), 1e-3f)
        // Fingers outside the item (in a gap): its edge stays at the fingers.
        assertEquals(90f, anchoredTop(90f, 100f, 300f, 600f), 1e-3f)
    }

    @Test
    fun theLevelIsStoredAndReadBack() {
        val store = ViewStore.InMemory()
        assertNull(store.readTileDp())
        store.writeTileDp(160)
        assertEquals(160, store.readTileDp())
    }
}
