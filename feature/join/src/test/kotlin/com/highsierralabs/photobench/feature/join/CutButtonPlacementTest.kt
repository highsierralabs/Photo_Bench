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

    private val pad = 21.0 // 8 dp at density 2.625

    @Test
    fun withThePictureWellInsideThePairSitsPadOffItsEdge() {
        // p-vert's picture (follow-up to M13): its top at 737, well below the strip.
        val picture = RectD(63.0, 737.0, 892.0, 1013.0)
        val v = CutButtonPlacement.place(true, 396.0, 1080.0, 1300.0, s, b, g, picture, pad)
        assertEquals("the targets' bottom 8 dp above the picture's top", 737.0 - pad, v.cancel.bottom, 1e-9)
        assertEquals(v.cancel.top, v.apply.top, 1e-9)
        assertEquals("still centred on the line", 396.0, (v.cancel.left + v.apply.right) / 2, 1e-9)
        // p-horiz's picture: its right at 757.
        val column = RectD(197.0, 500.0, 757.0, 1250.0)
        val hz = CutButtonPlacement.place(false, 786.0, 1080.0, 1300.0, s, b, g, column, pad)
        assertEquals("the targets' left 8 dp right of the picture's right", 757.0 + pad, hz.cancel.left, 1e-9)
        assertEquals(hz.cancel.left, hz.apply.left, 1e-9)
        assertEquals("still centred on the line", 786.0, (hz.cancel.top + hz.apply.bottom) / 2, 1e-9)
        for (r in listOf(v.cancel, v.apply)) assertTrue(!overlaps(r, picture))
        for (r in listOf(hz.cancel, hz.apply)) assertTrue(!overlaps(r, column))
    }

    @Test
    fun aPictureThatReachesTheStripPutsThePairInTheStrip() {
        // Filling the viewport (zoomed in, or a fit that touches the strip): the clipped picture is the viewport.
        val full = viewport(1080.0, 1300.0)
        assertEquals(0.0, CutButtonPlacement.place(true, 400.0, 1080.0, 1300.0, s, b, g, full, pad).cancel.top, 1e-9)
        assertEquals(1080.0 - s, CutButtonPlacement.place(false, 700.0, 1080.0, 1300.0, s, b, g, full, pad).cancel.left, 1e-9)
        // Less than pad + a target below the strip: the strip, not over the picture.
        val near = RectD(50.0, s + 10.0, 1080.0 - s - 10.0, 1200.0)
        val v = CutButtonPlacement.place(true, 400.0, 1080.0, 1300.0, s, b, g, near, pad)
        assertEquals(0.0, v.cancel.top, 1e-9)
        assertTrue(!overlaps(v.cancel, near))
        // 10 px from the right strip: pad would pass the area's edge, so the strip.
        val hz = CutButtonPlacement.place(false, 700.0, 1080.0, 1300.0, s, b, g, near, pad)
        assertEquals(1080.0 - s, hz.cancel.left, 1e-9)
        assertTrue(!overlaps(hz.cancel, near) && inside(hz.apply, 1080.0, 1300.0))
    }

    @Test
    fun zoomedWithTheEdgeOffScreenTheStripIsThePlace() {
        // Zoomed and panned: the picture's top is above the viewport (clipped to the viewport's top), its right on screen.
        val clipped = RectD(0.0, s, 700.0, 1300.0)
        assertEquals("top off screen: the strip", 0.0, CutButtonPlacement.place(true, 300.0, 1080.0, 1300.0, s, b, g, clipped, pad).cancel.top, 1e-9)
        assertEquals("right on screen: next to it", 700.0 + pad, CutButtonPlacement.place(false, 600.0, 1080.0, 1300.0, s, b, g, clipped, pad).cancel.left, 1e-9)
        // Panned so none of the picture shows: the strip.
        assertEquals(0.0, CutButtonPlacement.place(true, 300.0, 1080.0, 1300.0, s, b, g, null, pad).cancel.top, 1e-9)
        assertEquals(1080.0 - s, CutButtonPlacement.place(false, 600.0, 1080.0, 1300.0, s, b, g, null, pad).cancel.left, 1e-9)
    }

    @Test
    fun nextToThePictureItNeverCoversItNorLeavesTheArea() {
        val w = 1500.0
        val h = 700.0
        val vp = viewport(w, h)
        val pictures = listOf(vp, RectD(60.0, 300.0, 1300.0, 650.0), RectD(400.0, s + 5.0, 900.0, h), RectD(0.0, 200.0, w - s, 500.0))
        for (pic in pictures) {
            var line = -100.0
            while (line < 1700.0) {
                for (vertical in listOf(true, false)) {
                    val p = CutButtonPlacement.place(vertical, line, w, h, s, b, g, pic, pad)
                    for (r in listOf(p.cancel, p.apply)) {
                        assertTrue("$r over the picture $pic (vertical $vertical, line $line)", !overlaps(r, pic))
                        assertTrue("$r inside the area", inside(r, w, h))
                    }
                }
                line += 53.0
            }
        }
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
