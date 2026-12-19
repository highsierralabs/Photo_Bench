package com.highsierralabs.photobench.feature.join

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** PL-1 (v1.3 review, finding 6): the join's top bar by width and label size, in dp. Label widths as measured on phone2. */
class TopBarFitTest {
    private val label = 29.3f // "Next" in labelLarge at font scale 1
    private val label13 = 40.0f // at 1.3

    @Test
    fun theNormalPhoneWidthIsAsBefore() {
        // 411 dp less the bar's 4 dp padding a side.
        val f = TopBarFit.of(403f, label)
        assertEquals(TopBarFit.Mode.FULL, f.mode)
        assertEquals(48f, f.slotDp, 0f)
        assertEquals(58f, f.nextDp, 0f)
        assertEquals(TopBarFit.Mode.FULL, TopBarFit.of(403f, label13).mode)
    }

    @Test
    fun at320DpNextIsCompactAndEverythingFits() {
        val f = TopBarFit.of(312f, label)
        assertEquals(TopBarFit.Mode.COMPACT, f.mode)
        assertEquals(48f, f.nextDp, 0f)
        assertEquals(44f, f.slotDp, 0.01f)
        assertTrue(6 * f.slotDp + f.nextDp <= 312f + 0.01f)
    }

    @Test
    fun aLargeFontAtTheNarrowWidthStillShowsTheLabel() {
        val f = TopBarFit.of(312f, 2 * label)
        assertEquals(TopBarFit.Mode.COMPACT, f.mode)
        assertEquals(2 * label + 8f, f.nextDp, 0.01f)
        assertTrue(f.slotDp >= TopBarFit.MIN_SLOT_DP)
    }

    @Test
    fun belowTheFloorNextIsAnIcon() {
        val f = TopBarFit.of(312f, 3 * label)
        assertEquals(TopBarFit.Mode.ICON, f.mode)
        assertEquals(48f, f.nextDp, 0f)
        assertEquals(44f, f.slotDp, 0.01f)
    }

    @Test
    fun theModesFollowTheWidth() {
        var last = TopBarFit.Mode.ICON
        for (w in 250..800) {
            val f = TopBarFit.of(w.toFloat(), label)
            assertTrue("modes go ICON -> COMPACT -> FULL as the width grows (at $w: ${f.mode} after $last)", f.mode.ordinal <= last.ordinal)
            if (f.mode != TopBarFit.Mode.ICON) assertTrue("fits at $w: $f", 6 * f.slotDp + f.nextDp <= w + 0.01f)
            last = f.mode
        }
    }
}
