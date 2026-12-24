package com.highsierralabs.photobench.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LimitsTest {
    private fun assertCapped(input: IntSize) {
        val out = Limits.capToPixels(input)
        assertTrue("$out over the cap", out.pixels <= Limits.PIXEL_CAP)
        assertTrue(out.width <= Limits.MAX_SIDE && out.height <= Limits.MAX_SIDE)
        // Aspect kept within a pixel: the width the height implies is within one pixel of the width.
        val implied = out.height.toDouble() * input.width / input.height
        assertTrue("$input -> $out changes the aspect", abs(implied - out.width) <= 1.0 + input.width.toDouble() / input.height)
    }

    @Test fun leavesTheOperatorsPhotosAlone() {
        assertEquals(IntSize(6144, 8160), Limits.capToPixels(IntSize(6144, 8160)))
        assertEquals(IntSize(8000, 8000), Limits.capToPixels(IntSize(8000, 8000)))
    }

    @Test fun capsLargePicturesUnderTheCap() {
        assertCapped(IntSize(10000, 10000))
        assertCapped(IntSize(12345, 9876))
        assertCapped(IntSize(30000, 3000))
        assertTrue(Limits.capToPixels(IntSize(10000, 10000)).pixels > Limits.PIXEL_CAP - 20_000)
    }

    @Test fun bringsAVeryLongSideToMaxSide() {
        val out = Limits.capToPixels(IntSize(70000, 10))
        assertEquals(Limits.MAX_SIDE, out.width)
        assertEquals(9, out.height)
    }

    @Test fun neverBelowOnePixel() {
        val out = Limits.capToPixels(IntSize(1_000_000, 1))
        assertEquals(1, out.height)
        assertEquals(Limits.MAX_SIDE, out.width)
    }

    /** v1.6: the starting values of the blur tool hang together. */
    @Test fun areaDefaultsAreInsideTheirRanges() {
        assertTrue(Limits.COVER_STRENGTH_DEFAULT in Limits.COVER_STRENGTH_MIN..Limits.COVER_STRENGTH_MAX)
        for (l in listOf(Limits.COVER_OVAL_LENGTH, Limits.COVER_BAR_LENGTH)) assertTrue(l in Limits.COVER_MIN_LENGTH..Limits.COVER_MAX_LENGTH)
        assertTrue(Limits.COVER_FREEHAND_MIN_SIDE < Limits.COVER_MIN_SIZE_SHARE)
        assertTrue(Limits.COVER_TILE_MAX_CELLS.toLong() * Limits.COVER_TILE_MAX_CELLS * 4 <= Limits.COVER_TILE_STORE_BYTES)
    }

    @Test fun presetsAreDecimal() {
        assertEquals(500_000L, Limits.TARGET_PRESETS_BYTES.first())
    }
}
