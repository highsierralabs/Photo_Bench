package com.highsierralabs.photobench.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GeometryTest {
    private val src = IntSize(400, 300)
    private val corners = listOf(Vec2(0.0, 0.0), Vec2(400.0, 0.0), Vec2(400.0, 300.0), Vec2(0.0, 300.0)) // TL TR BR BL

    private fun geo(k: Int, flip: Boolean) =
        Geometry(k, flip, 0.0, RectD.of(if (k % 2 == 1) src.swapped() else src))

    /** Hand-written: where TL, TR, BR, BL of the 400 x 300 source land in the turned frame. */
    private val expected = mapOf(
        (0 to false) to listOf(0 to 0, 400 to 0, 400 to 300, 0 to 300),
        (1 to false) to listOf(300 to 0, 300 to 400, 0 to 400, 0 to 0),
        (2 to false) to listOf(400 to 300, 0 to 300, 0 to 0, 400 to 0),
        (3 to false) to listOf(0 to 400, 0 to 0, 300 to 0, 300 to 400),
        (0 to true) to listOf(400 to 0, 0 to 0, 0 to 300, 400 to 300),
        (1 to true) to listOf(300 to 400, 300 to 0, 0 to 0, 0 to 400),
        (2 to true) to listOf(0 to 300, 400 to 300, 400 to 0, 0 to 0),
        (3 to true) to listOf(0 to 0, 0 to 400, 300 to 400, 300 to 0),
    )

    @Test fun allEightTurnsAndFlipsMapTheCornersByHand() {
        for ((key, want) in expected) {
            val (k, flip) = key
            val m = geo(k, flip).sourceToOriented(src)
            for (i in 0 until 4) {
                val p = m.mapPoint(corners[i])
                assertEquals("k=$k flip=$flip corner $i x", want[i].first.toDouble(), p.x, 1e-9)
                assertEquals("k=$k flip=$flip corner $i y", want[i].second.toDouble(), p.y, 1e-9)
            }
        }
    }

    @Test fun turnedFrameSize() {
        assertEquals(IntSize(400, 300), geo(0, false).turnedFrameSize(src))
        assertEquals(IntSize(300, 400), geo(1, true).turnedFrameSize(src))
        assertEquals(IntSize(400, 300), geo(2, false).turnedFrameSize(src))
        assertEquals(IntSize(300, 400), geo(3, false).turnedFrameSize(src))
    }

    @Test fun identityMapsTheSourceOntoTheOutput() {
        val g = Geometry.identity(src)
        assertTrue(g.sourceToOutput(src).approxEquals(Affine.IDENTITY))
        assertEquals(src, g.outputSize(src))
        assertTrue(g.isIdentity(src))
        assertTrue(g.cropAuto)
        assertFalse(geo(1, false).isIdentity(src))
    }

    @Test fun straightenTurnsAboutTheFrameCentre() {
        val sq = IntSize(200, 200)
        val g = Geometry(0, false, 10.0, RectD.of(sq))
        val m = g.sourceToTurned(sq)
        val c = m.mapPoint(Vec2(100.0, 100.0))
        assertEquals(100.0, c.x, 1e-9); assertEquals(100.0, c.y, 1e-9)
        // (200, 100) is 100 px right of the centre; 10 degrees clockwise on screen (y down): (100 cos 10, 100 sin 10).
        val p = m.mapPoint(Vec2(200.0, 100.0))
        assertEquals(198.4807753012208, p.x, 1e-9)
        assertEquals(117.36481776669304, p.y, 1e-9)
    }

    @Test fun cropTranslatesToTheOutputOrigin() {
        val g = Geometry(0, false, 0.0, RectD(50.0, 40.0, 250.0, 190.0), cropAuto = false)
        val p = g.sourceToOutput(src).mapPoint(Vec2(50.0, 40.0))
        assertEquals(0.0, p.x, 0.0); assertEquals(0.0, p.y, 0.0)
        assertEquals(IntSize(200, 150), g.outputSize(src))
    }

    @Test fun outputSizeRoundsAndNeverGoesBelowOne() {
        assertEquals(200, Geometry(0, false, 0.0, RectD(0.0, 0.0, 199.5, 10.0)).outputSize(src).width)
        assertEquals(199, Geometry(0, false, 0.0, RectD(0.0, 0.0, 199.49, 10.0)).outputSize(src).width)
        assertEquals(IntSize(1, 1), Geometry(0, false, 0.0, RectD(0.0, 0.0, 0.2, 0.3)).outputSize(src))
    }

    @Test fun constructorRefusesBadValues() {
        assertThrows(IllegalArgumentException::class.java) { Geometry(4, false, 0.0, RectD.of(src)) }
        assertThrows(IllegalArgumentException::class.java) { Geometry(-1, false, 0.0, RectD.of(src)) }
        assertThrows(IllegalArgumentException::class.java) { Geometry(0, false, 50.0, RectD.of(src)) }
        assertThrows(IllegalArgumentException::class.java) { Geometry(0, false, Double.NaN, RectD.of(src)) }
        assertThrows(IllegalArgumentException::class.java) { Geometry(0, false, 0.0, RectD(10.0, 10.0, 10.0, 20.0)) }
        Geometry(0, false, 45.0, RectD.of(src))
        Geometry(0, false, -45.0, RectD.of(src))
    }
}
