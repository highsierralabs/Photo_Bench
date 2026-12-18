package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrientationMatrixTest {
    private val stored = IntSize(600, 400)

    /**
     * Where the stored picture's top-left pixel corner region shows upright, by EXIF's own definition of each value
     * (0th row / 0th column): 1 top-left, 2 top-right, 3 bottom-right, 4 bottom-left, 5 top-left (transposed),
     * 6 top-right, 7 bottom-right, 8 bottom-left.
     */
    private val storedOriginShowsAt = mapOf(1 to "tl", 2 to "tr", 3 to "br", 4 to "bl", 5 to "tl", 6 to "tr", 7 to "br", 8 to "bl")

    private fun corner(p: Vec2, size: IntSize): String {
        val x = if (p.x < size.width / 2.0) "l" else "r"
        val y = if (p.y < size.height / 2.0) "t" else "b"
        return y + x
    }

    @Test
    fun eachValueGivesTheUprightSizeAndCorners() {
        for (n in 1..8) {
            val up = OrientationMatrix.uprightSize(n, stored)
            val ref = SourceRef.File("s/x.jpg", PictureFormat.JPEG, up, n, null, "image/jpeg")
            assertEquals("upright size for $n", if (n >= 5) IntSize(400, 600) else stored, ref.size)
            val m = OrientationMatrix.storedToUpright(n, stored)
            // A point just inside the stored top-left corner.
            assertEquals("orientation $n", storedOriginShowsAt[n], corner(m.mapPoint(Vec2(5.0, 5.0)), up))
            // The stored rectangle maps exactly onto the upright one.
            val r = m.mapRect(com.highsierralabs.photobench.core.model.RectD.of(stored))
            assertEquals(0.0, r.left, 1e-9); assertEquals(0.0, r.top, 1e-9)
            assertEquals(up.width.toDouble(), r.right, 1e-9); assertEquals(up.height.toDouble(), r.bottom, 1e-9)
            // 6 is a clockwise quarter turn: the stored top edge becomes the right edge.
            if (n == 6) assertEquals(Vec2(400.0, 0.0), m.mapPoint(Vec2(0.0, 0.0)))
            if (n == 8) assertEquals(Vec2(0.0, 600.0), m.mapPoint(Vec2(0.0, 0.0)))
            if (n == 5) assertEquals(Vec2(30.0, 10.0), m.mapPoint(Vec2(10.0, 30.0)))
            if (n == 7) assertEquals(Vec2(400.0 - 30.0, 600.0 - 10.0), m.mapPoint(Vec2(10.0, 30.0)))
            assertTrue(OrientationMatrix.uprightToStored(n, stored).then(m).approxEquals(Affine.IDENTITY))
        }
    }

    @Test
    fun undefinedAndOutOfRangeAreOne() {
        for (v in listOf(null, 0, -1, 9, 255)) assertEquals(1, OrientationMatrix.normalize(v))
        for (v in 1..8) assertEquals(v, OrientationMatrix.normalize(v))
        assertEquals(Affine.IDENTITY, OrientationMatrix.storedToUpright(0, stored))
        assertEquals(stored, OrientationMatrix.uprightSize(9, stored))
    }

    @Test
    fun composesWithReductionScale() {
        // A bitmap reduced 4x of a stored 6-oriented picture: bitmap px -> stored px -> upright px.
        val m = Affine.scale(4.0) then OrientationMatrix.storedToUpright(6, stored)
        assertEquals(Vec2(400.0, 0.0), m.mapPoint(Vec2(0.0, 0.0)))
        assertEquals(Vec2(0.0, 600.0), m.mapPoint(Vec2(150.0, 100.0)))
    }
}
