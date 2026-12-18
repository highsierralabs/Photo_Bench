package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SizeConversionTest {
    private val eps = 1e-9

    /** sourceToScreen for a document under a viewport that fits it at a zoom. */
    private fun screenOf(d: EditDoc, zoom: Double = 1.0): Affine {
        val out = d.outputPixelSize()
        val k = 1000.0 / maxOf(out.width, out.height) * zoom
        return d.sourceToOutput() then Affine.scale(k) then Affine.translate(40.0, 60.0)
    }

    private fun docs(): List<Pair<String, EditDoc>> {
        val base = doc()
        val s = base.sourceSize
        fun g(turns: Int, flip: Boolean, angle: Double): Geometry {
            val f = Geometry(turns, flip, angle, RectD(0.0, 0.0, 1.0, 1.0)).turnedFrameSize(s)
            return Geometry(turns, flip, angle, RectD(200.0, 150.0, f.width - 300.0, f.height - 250.0), false)
        }
        return listOf(
            "identity" to base,
            "turn 1" to base.copy(geometry = g(1, false, 0.0)),
            "turn 2" to base.copy(geometry = g(2, false, 0.0)),
            "turn 3" to base.copy(geometry = g(3, false, 0.0)),
            "flip" to base.copy(geometry = g(0, true, 0.0)),
            "+7 degrees" to base.copy(geometry = g(1, false, 7.0)),
            "non-uniform scale" to base.copy(geometry = g(0, false, 0.0), scaleX = 0.5, scaleY = 0.8),
        )
    }

    @Test
    fun placementIsUprightOnScreen() {
        for ((name, d) in docs()) for (zoom in listOf(1.0, 3.0)) {
            val s = screenOf(d, zoom)
            val q = Vec2(321.0, 456.0)
            val a = SizeConversion.placement(s, q)!!
            val k = a then s
            val inv = 1.0 / SizeConversion.sourcePerScreen(s)
            assertEquals("$name x$zoom sx", inv, k.sx, 1e-9 * inv + eps)
            assertEquals("$name x$zoom sy", inv, k.sy, 1e-9 * inv + eps)
            assertEquals("$name x$zoom kx", 0.0, k.kx, 1e-9)
            assertEquals("$name x$zoom ky", 0.0, k.ky, 1e-9)
            assertTrue("$name x$zoom origin", near(k.mapPoint(Vec2.ZERO), q, 1e-6))
            // One local unit is one source px in size.
            assertEquals("$name x$zoom unit", 1.0, a.meanScale, 1e-9)
        }
    }

    @Test
    fun widthRoundTripsThroughDp() {
        val d = docs()[5].second
        val s = screenOf(d, 2.0)
        val a = SizeConversion.placement(s, Vec2(100.0, 100.0))!!
        for (dp in listOf(2.0, 4.0, 16.0, 24.0)) {
            val local = SizeConversion.dpToLocal(dp, DENSITY, a, s)
            assertEquals(dp, SizeConversion.localToDp(local, DENSITY, a, s), 1e-9)
            // At placement the two conversions agree.
            assertEquals(SizeConversion.dpToLocalAtPlacement(dp, DENSITY, s), local, 1e-9 * local)
        }
    }

    @Test
    fun restyleAtAnotherZoomGivesChosenScreenWidth() {
        val d = docs()[1].second
        val s1 = screenOf(d, 1.0)
        val a = SizeConversion.placement(s1, Vec2(300.0, 300.0))!!
        val s3 = screenOf(d, 3.0)
        val local = SizeConversion.dpToLocal(8.0, DENSITY, a, s3)
        assertEquals("8 dp on screen at 3x", 8.0 * DENSITY, local * (a then s3).meanScale, 1e-9)
        assertEquals("the same width reads 8/3 dp at fit", 8.0 / 3.0, SizeConversion.localToDp(local, DENSITY, a, s1), 1e-9)
    }

    @Test
    fun moveByScreenDeltaLandsUnderFinger() {
        for ((name, d) in docs()) {
            val s = screenOf(d, 2.0)
            val a = SizeConversion.placement(s, Vec2(200.0, 250.0))!!
            val delta = Vec2(73.0, -41.0)
            val moved = SizeConversion.moved(a, s, delta)
            val p0 = (a then s).mapPoint(Vec2(5.0, 7.0))
            val p1 = (moved then s).mapPoint(Vec2(5.0, 7.0))
            assertTrue("$name: $p0 -> $p1", near(p1, p0 + delta, 1e-6))
        }
    }

    @Test
    fun markFollowsLaterTurn() {
        val d = doc()
        val s = screenOf(d)
        val a = SizeConversion.placement(s, Vec2(250.0, 125.0))!!
        val m = Mark.Line(1, a, -1, 10.0, Vec2.ZERO, Vec2(400.0, 0.0))
        val withMark = d.copy(marks = listOf(m))
        val src = withMark.sourceSize
        val turned = withMark.copy(geometry = Geometry(1, false, 0.0, RectD.of(src.swapped())))
        val tm = turned.marks.single()
        assertEquals("the mark's matrix is untouched by a turn", m.affine, tm.affine)
        // Its source position is unchanged, so in the output it lands where the turn puts that source point.
        val sourcePt = tm.affine.mapPoint(Vec2.ZERO)
        val out = turned.sourceToOutput().mapPoint(sourcePt)
        assertEquals(src.height - sourcePt.y, out.x, 1e-9)
        assertEquals(sourcePt.x, out.y, 1e-9)
    }
}
