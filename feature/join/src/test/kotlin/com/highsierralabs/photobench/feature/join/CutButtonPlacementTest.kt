package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.model.RectD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JN-9 (v1.3.2, the operator's word): the X and the checkmark sit halfway over the picture's edge: centred on its top
 * edge, side by side, for a vertical cut line; centred on its right edge, X above, for a horizontal one; centred on the
 * line and kept inside the area (the viewport). Phone numbers: density 2.625, 48 dp targets (126 px), 8 dp apart (21 px),
 * the viewport's 24 dp fit margin (63 px).
 */
class CutButtonPlacementTest {
    private val b = 126.0
    private val g = 21.0
    private val span = 2 * b + g
    private val w = 1080.0
    private val h = 1300.0

    private fun place(vertical: Boolean, line: Double, picture: RectD?, aw: Double = w, ah: Double = h) =
        CutButtonPlacement.place(vertical, line, aw, ah, b, g, picture)

    private fun inside(r: RectD, aw: Double, ah: Double) = r.left >= -1e-9 && r.top >= -1e-9 && r.right <= aw + 1e-9 && r.bottom <= ah + 1e-9

    /** A row at fit: the 24 dp margin on every side of the viewport, the picture centred in it. */
    private val row = RectD(63.0, 500.0, w - 63.0, 800.0)

    @Test
    fun aVerticalLineGetsThePairSideBySideCentredOnThePicturesTopEdge() {
        val p = place(vertical = true, line = 500.0, picture = row)
        assertEquals("half above, half over the picture", row.top, p.cancel.centerY(), 1e-9)
        assertEquals(row.top, p.apply.centerY(), 1e-9)
        assertEquals("centred on the line", 500.0, (p.cancel.left + p.apply.right) / 2, 1e-9)
        assertEquals("X first, then the checkmark, one gap apart", p.cancel.right + g, p.apply.left, 1e-9)
        assertEquals(b, p.cancel.width, 1e-9)
        assertEquals(b, p.apply.height, 1e-9)
    }

    @Test
    fun aHorizontalLineGetsThePairStackedCentredOnThePicturesRightEdgeXAbove() {
        val column = RectD(300.0, 63.0, 780.0, h - 63.0)
        val p = place(vertical = false, line = 700.0, picture = column)
        assertEquals("half right of, half over the picture", column.right, p.cancel.centerX(), 1e-9)
        assertEquals("one column", p.cancel.left, p.apply.left, 1e-9)
        assertEquals("X above, one gap over the checkmark", p.cancel.bottom + g, p.apply.top, 1e-9)
        assertEquals("centred on the line", 700.0, (p.cancel.top + p.apply.bottom) / 2, 1e-9)
    }

    @Test
    fun atFitTheOuterHalfFitsInTheViewportsMargin() {
        // A picture that fills the viewport but for the 24 dp margin: the outer half of a 48 dp target is exactly 24 dp.
        val full = RectD(63.0, 63.0, w - 63.0, h - 63.0)
        val v = place(true, 540.0, full)
        assertEquals(0.0, v.cancel.top, 1e-9)
        assertEquals(full.top, v.cancel.centerY(), 1e-9)
        val hz = place(false, 650.0, full)
        assertEquals(w - b, hz.cancel.left, 1e-9)
        assertEquals(full.right, hz.cancel.centerX(), 1e-9)
    }

    @Test
    fun anEdgeNearerTheAreasEdgeThanHalfATargetPushesThePairInside() {
        // Zoomed: the picture's top 10 px below the viewport's top, its right 10 px from the viewport's right.
        val near = RectD(0.0, 10.0, w - 10.0, h)
        assertEquals(0.0, place(true, 400.0, near).cancel.top, 1e-9)
        assertEquals(w - b, place(false, 700.0, near).cancel.left, 1e-9)
        // The edges off screen (the clipped picture is the viewport): at the area's top and right edges.
        val clipped = RectD(0.0, 0.0, w, h)
        assertEquals(0.0, place(true, 400.0, clipped).cancel.top, 1e-9)
        assertEquals(w - b, place(false, 700.0, clipped).cancel.left, 1e-9)
        // None of the picture shows: the same places.
        assertEquals(0.0, place(true, 400.0, null).cancel.top, 1e-9)
        assertEquals(w - b, place(false, 700.0, null).cancel.left, 1e-9)
    }

    @Test
    fun nearTheAreasEndsThePairStaysInside() {
        assertEquals(0.0, place(true, 3.0, row).cancel.left, 1e-9)
        assertEquals(w - span, place(true, w - 2.0, row).cancel.left, 1e-9)
        val column = RectD(300.0, 63.0, 780.0, h - 63.0)
        assertEquals(0.0, place(false, 2.0, column).cancel.top, 1e-9)
        assertEquals(h - span, place(false, h - 1.0, column).cancel.top, 1e-9)
        // Landscape, a short wide area, every line and several pictures: inside, and the two never overlap.
        val lw = 1500.0
        val lh = 700.0
        val pictures = listOf(null, RectD(63.0, 63.0, lw - 63.0, lh - 63.0), RectD(400.0, 200.0, 900.0, lh), RectD(0.0, 0.0, lw, lh))
        for (pic in pictures) {
            var line = -100.0
            while (line < 1700.0) {
                for (vertical in listOf(true, false)) {
                    val p = place(vertical, line, pic, lw, lh)
                    for (r in listOf(p.cancel, p.apply)) assertTrue("$r inside (vertical $vertical, line $line, $pic)", inside(r, lw, lh))
                    assertTrue("the two apart", p.cancel.right <= p.apply.left + 1e-9 || p.cancel.bottom <= p.apply.top + 1e-9)
                }
                line += 37.0
            }
        }
    }

    @Test
    fun anAreaSmallerThanThePairCentresItAndATargetStaysAtTheOrigin() {
        assertEquals((200.0 - span) / 2, place(true, 10.0, null, aw = 200.0).cancel.left, 1e-9)
        assertEquals(0.0, place(true, 10.0, row, ah = 100.0).cancel.top, 1e-9)
    }

    private fun RectD.centerX() = (left + right) / 2
    private fun RectD.centerY() = (top + bottom) / 2
}
