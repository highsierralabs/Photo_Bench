package com.highsierralabs.photobench.ui.common

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/** ED-11's placement (architecture.md §12.3): default, the left edge, the top, a corner, landscape, always inside. */
class LoupePlacementTest {
    // The phone emulator at 2.75 px per dp: a loupe of 120 dp (330 px), its centre 90 dp (247.5 px) from the finger.
    private val diameter = 330f
    private val offset = 247.5f
    private val d = offset / sqrt(2f)
    private val r = diameter / 2f

    private fun place(w: Float, h: Float, x: Float, y: Float, insets: LoupeInsets = LoupeInsets.Zero) =
        LoupePlacement.centre(w, h, Offset(x, y), insets, diameter, offset)

    private fun assertInside(c: Offset, w: Float, h: Float, i: LoupeInsets = LoupeInsets.Zero) {
        assertTrue("left: $c", c.x - r >= i.left - 1e-3f)
        assertTrue("top: $c", c.y - r >= i.top - 1e-3f)
        assertTrue("right: $c", c.x + r <= w - i.right + 1e-3f)
        assertTrue("bottom: $c", c.y + r <= h - i.bottom + 1e-3f)
    }

    @Test
    fun byDefaultUpAndLeftOfTheFinger() {
        val c = place(1080f, 2400f, 700f, 1200f)
        assertEquals(700f - d, c.x, 1e-3f)
        assertEquals(1200f - d, c.y, 1e-3f)
        assertEquals(offset, sqrt((700f - c.x) * (700f - c.x) + (1200f - c.y) * (1200f - c.y)), 1e-2f)
    }

    @Test
    fun toTheRightWhenItWouldPassTheLeftEdge() {
        val c = place(1080f, 2400f, 200f, 1200f)
        assertEquals(200f + d, c.x, 1e-3f)
        assertEquals(1200f - d, c.y, 1e-3f)
        // A left inset (a cutout, the back-gesture strip) counts as the edge.
        val i = LoupeInsets(left = 120f)
        val c2 = place(1080f, 2400f, 400f, 1200f, i)
        assertEquals(400f + d, c2.x, 1e-3f)
        assertInside(c2, 1080f, 2400f, i)
    }

    @Test
    fun belowTheFingerWhenItWouldPassTheTopInset() {
        val i = LoupeInsets(top = 140f)
        val c = place(1080f, 2400f, 700f, 400f, i)
        assertEquals(700f - d, c.x, 1e-3f)
        assertEquals(400f + d, c.y, 1e-3f)
        assertInside(c, 1080f, 2400f, i)
        // Just clear of the top: still above.
        val c2 = place(1080f, 2400f, 700f, 140f + r + d + 1f, i)
        assertEquals(140f + r + 1f, c2.y, 1e-3f)
    }

    @Test
    fun inTheTopLeftCornerBelowAndRight() {
        val c = place(1080f, 2400f, 30f, 30f)
        assertEquals(30f + d, c.x, 1e-3f)
        assertEquals(30f + d, c.y, 1e-3f)
        assertInside(c, 1080f, 2400f)
    }

    @Test
    fun clampedInsideAtTheRightAndBottomEdges() {
        // At the right edge, up-left already fits; at the bottom right corner too.
        val c = place(1080f, 2400f, 1075f, 2395f)
        assertEquals(1075f - d, c.x, 1e-3f)
        assertEquals(2395f - d, c.y, 1e-3f)
        assertInside(c, 1080f, 2400f)
        // Moved to the right near the left edge in a narrow area: clamped against the right side.
        val narrow = place(400f, 2400f, 100f, 1200f)
        assertInside(narrow, 400f, 2400f)
        assertEquals(400f - r, narrow.x, 1e-3f)
        // A bottom inset (the navigation bar) clamps the loupe up when it was put below the finger.
        val i = LoupeInsets(top = 100f, bottom = 300f)
        val low = place(1080f, 1000f, 600f, 300f, i)
        assertInside(low, 1080f, 1000f, i)
    }

    @Test
    fun landscapeWithASideInset() {
        val i = LoupeInsets(left = 136f, top = 0f, right = 0f, bottom = 66f)
        val c = place(2400f, 1080f, 1800f, 700f, i)
        assertEquals(1800f - d, c.x, 1e-3f)
        assertEquals(700f - d, c.y, 1e-3f)
        val nearLeft = place(2400f, 1080f, 300f, 700f, i)
        assertEquals(300f + d, nearLeft.x, 1e-3f)
        val nearTop = place(2400f, 1080f, 1800f, 120f, i)
        assertEquals(120f + d, nearTop.y, 1e-3f)
        for (p in listOf(c, nearLeft, nearTop)) assertInside(p, 2400f, 1080f, i)
    }

    @Test
    fun alwaysInsideForEveryFinger() {
        val i = LoupeInsets(10f, 80f, 20f, 60f)
        var y = 0f
        while (y <= 1080f) {
            var x = 0f
            while (x <= 2400f) {
                assertInside(place(2400f, 1080f, x, y, i), 2400f, 1080f, i)
                x += 37f
            }
            y += 29f
        }
        // An area smaller than the loupe: centred.
        val tiny = place(200f, 150f, 50f, 50f)
        assertEquals(100f, tiny.x, 1e-3f)
        assertEquals(75f, tiny.y, 1e-3f)
    }
}
