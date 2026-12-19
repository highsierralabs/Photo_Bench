package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.model.RectD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JN-9 (v1.3 note), architecture.md §13.3: the X and the checkmark sit in the strips the join's area keeps free, never over
 * the viewport (which holds the picture): above it, side by side, for a vertical cut line; at its right, X above, for a
 * horizontal one; centred on the line and kept inside the area near its ends. Phone numbers: density 2.625, 48 dp targets
 * (126 px), 8 dp apart (21 px), 48 dp strips (126 px).
 */
class CutButtonPlacementTest {
    private val b = 126.0
    private val g = 21.0
    private val s = 126.0
    private val span = 2 * b + g

    private fun place(vertical: Boolean, line: Double, w: Double = 1080.0, h: Double = 1300.0) =
        CutButtonPlacement.place(vertical, line, w, h, s, b, g)

    /** The viewport in area px: the area less the top and right strips. */
    private fun viewport(w: Double, h: Double) = RectD(0.0, s, w - s, h)

    private fun overlaps(a: RectD, c: RectD) = a.left < c.right && c.left < a.right && a.top < c.bottom && c.top < a.bottom

    private fun inside(r: RectD, w: Double, h: Double) = r.left >= -1e-9 && r.top >= -1e-9 && r.right <= w + 1e-9 && r.bottom <= h + 1e-9

    @Test
    fun aVerticalLineGetsThePairSideBySideInTheTopStripCentredOnIt() {
        val p = place(vertical = true, line = 500.0)
        assertEquals(500.0 - span / 2, p.cancel.left, 1e-9)
        assertEquals(500.0, (p.cancel.left + p.apply.right) / 2, 1e-9)
        assertEquals("X first, then the checkmark, one gap apart", p.cancel.right + g, p.apply.left, 1e-9)
        assertEquals("level", p.cancel.top, p.apply.top, 1e-9)
        assertEquals("in the top strip", 0.0, p.cancel.top, 1e-9)
        assertTrue("above the viewport", p.cancel.bottom <= s && p.apply.bottom <= s)
        assertEquals(b, p.cancel.width, 1e-9)
        assertEquals(b, p.apply.height, 1e-9)
    }

    @Test
    fun aHorizontalLineGetsThePairStackedInTheRightStripXAbove() {
        val p = place(vertical = false, line = 700.0)
        assertEquals(1080.0 - s, p.cancel.left, 1e-9)
        assertEquals("one column", p.cancel.left, p.apply.left, 1e-9)
        assertEquals("X above, one gap over the checkmark", p.cancel.bottom + g, p.apply.top, 1e-9)
        assertEquals(700.0, (p.cancel.top + p.apply.bottom) / 2, 1e-9)
        assertTrue("right of the viewport", p.cancel.left >= 1080.0 - s && p.apply.left >= 1080.0 - s)
    }

    @Test
    fun nearTheAreasEndsThePairStaysInside() {
        // A row's left end (the line at the area's left) and its right end (in the corner by the right strip).
        assertEquals(0.0, place(true, 3.0).cancel.left, 1e-9)
        assertEquals(1080.0 - span, place(true, 1080.0 - s - 2.0).cancel.left, 1e-9)
        // A column's top end (at the top strip) and its bottom end (the area's bottom).
        assertEquals(0.0, place(false, s + 2.0).cancel.top, 1e-9)
        assertEquals(1300.0 - span, place(false, 1299.0).cancel.top, 1e-9)
        for (line in listOf(-50.0, 0.0, 3.0, 1077.0, 2000.0)) {
            val v = place(true, line)
            val hz = place(false, line)
            for (r in listOf(v.cancel, v.apply, hz.cancel, hz.apply)) assertTrue("$r inside for $line", inside(r, 1080.0, 1300.0))
        }
    }

    @Test
    fun inLandscapeTooAndNeverOverThePicture() {
        // Phone landscape with the tools beside: a short, wide area.
        val w = 1500.0
        val h = 700.0
        val vp = viewport(w, h)
        var line = -100.0
        while (line < 1700.0) {
            for (vertical in listOf(true, false)) {
                val p = place(vertical, line, w, h)
                for (r in listOf(p.cancel, p.apply)) {
                    assertTrue("$r over the viewport $vp (vertical $vertical, line $line)", !overlaps(r, vp))
                    assertTrue("$r inside the area", inside(r, w, h))
                }
                assertTrue("the two apart", !overlaps(p.cancel, p.apply))
            }
            line += 37.0
        }
        // A horizontal seam low in the short area: X above, both inside, centred where room allows.
        val p = place(false, 600.0, w, h)
        assertEquals(h - span, p.cancel.top, 1e-9)
        assertTrue(p.cancel.bottom < p.apply.top)
    }

    @Test
    fun anAreaNarrowerThanThePairCentresIt() {
        val p = place(true, 10.0, w = 200.0)
        assertEquals((200.0 - span) / 2, p.cancel.left, 1e-9)
        // A strip narrower than a target: flush with the area's edge, not outside it.
        val q = CutButtonPlacement.place(true, 500.0, 1080.0, 1300.0, 100.0, b, g)
        assertEquals(0.0, q.cancel.top, 1e-9)
    }
}
