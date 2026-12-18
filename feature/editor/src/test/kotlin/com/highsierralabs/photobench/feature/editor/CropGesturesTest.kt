package com.highsierralabs.photobench.feature.editor

import com.highsierralabs.photobench.core.geometry.AspectPreset
import com.highsierralabs.photobench.core.geometry.CropHandle
import com.highsierralabs.photobench.core.geometry.GeometryOps
import com.highsierralabs.photobench.core.geometry.Inscribed
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val SRC = IntSize(3000, 2000)

/** Screen = frame / 3 + (24, 100): a viewport at fit. */
private val FRAME_TO_SCREEN = Affine.scale(1.0 / 3.0) then Affine.translate(24.0, 100.0)
private val SCREEN_TO_FRAME = FRAME_TO_SCREEN.inverse()!!

private fun screenOf(p: Vec2) = FRAME_TO_SCREEN.mapPoint(p)

private fun session(g: Geometry, h: CropHandle, at: Vec2, preset: AspectPreset = AspectPreset.FREE) =
    CropDragSession(g, SRC, h, screenOf(at), SCREEN_TO_FRAME, preset)

class CropDragSessionTest {
    private val start = Geometry(0, false, 0.0, RectD(300.0, 200.0, 2700.0, 1800.0), cropAuto = false)
    private val br = Vec2(2700.0, 1800.0)

    @Test
    fun followsTotalDeltaFromStart() {
        val s = session(start, CropHandle.BOTTOM_RIGHT, br)
        s.move(screenOf(br) + Vec2(-10.0, -5.0))
        val g = s.move(screenOf(br) + Vec2(-30.0, -20.0))
        // Total delta 30 x 20 screen px = 90 x 60 frame px, from the start, not the sum of the steps.
        assertEquals(2610.0, g.crop.right, 1e-9)
        assertEquals(1740.0, g.crop.bottom, 1e-9)
        assertEquals(GeometryOps.dragCrop(start, SRC, CropHandle.BOTTOM_RIGHT, Vec2(-90.0, -60.0), AspectPreset.FREE), g)
    }

    @Test
    fun reversalAnswersAtOnce() {
        val s = session(start, CropHandle.BOTTOM_RIGHT, br)
        s.move(screenOf(br) + Vec2(-100.0, 0.0))
        val back = s.move(screenOf(br) + Vec2(-99.0, 0.0))
        assertEquals(2700.0 - 297.0, back.crop.right, 1e-9)
    }

    @Test
    fun limitReachedThenLeftFollowsWhenFingerReturns() {
        val s = session(start, CropHandle.BOTTOM_RIGHT, br)
        // Far past the picture's right edge: the box stops at it.
        val atLimit = s.move(screenOf(br) + Vec2(400.0, 0.0))
        assertEquals(3000.0, atLimit.crop.right, 1e-9)
        // Back, still past the edge: still at the edge.
        assertEquals(3000.0, s.move(screenOf(br) + Vec2(150.0, 0.0)).crop.right, 1e-9)
        // Back inside: the box is under the finger again, exactly.
        assertEquals(2700.0 + 30.0, s.move(screenOf(br) + Vec2(10.0, 0.0)).crop.right, 1e-9)
    }

    @Test
    fun presetAspectKeptDuringCornerDrag() {
        val sq = GeometryOps.applyPreset(start, SRC, AspectPreset.R1_1)
        val s = session(sq, CropHandle.BOTTOM_RIGHT, Vec2(sq.crop.right, sq.crop.bottom), AspectPreset.R1_1)
        for (d in listOf(Vec2(-50.0, -10.0), Vec2(-120.0, -200.0), Vec2(30.0, 5.0))) {
            val g = s.move(screenOf(Vec2(sq.crop.right, sq.crop.bottom)) + d)
            assertEquals("aspect at $d", 1.0, g.crop.width / g.crop.height, 1e-9)
        }
    }

    @Test
    fun edgeDragUnderPresetMovesBothNeighbours() {
        val g0 = GeometryOps.applyPreset(start, SRC, AspectPreset.R4_3)
        val right = Vec2(g0.crop.right, g0.crop.centerY)
        val g = session(g0, CropHandle.RIGHT, right, AspectPreset.R4_3).move(screenOf(right) + Vec2(-60.0, 0.0))
        assertEquals(g0.crop.left, g.crop.left, 1e-9)
        assertEquals(g0.crop.centerY, g.crop.centerY, 1e-9)
        assertTrue("the top did not move", g.crop.top > g0.crop.top)
        assertTrue("the bottom did not move", g.crop.bottom < g0.crop.bottom)
        assertEquals(4.0 / 3.0, g.crop.width / g.crop.height, 1e-9)
    }

    @Test
    fun moveClampedInsideStraightenedPicture() {
        val tilted = GeometryOps.dragCrop(
            GeometryOps.straighten(Geometry.identity(SRC), SRC, 10.0, AspectPreset.FREE), SRC, CropHandle.BOTTOM_RIGHT,
            Vec2(-600.0, -400.0), AspectPreset.FREE,
        )
        val c = Vec2(tilted.crop.centerX, tilted.crop.centerY)
        val g = session(tilted, CropHandle.MOVE, c).move(screenOf(c) + Vec2(2000.0, 2000.0))
        assertTrue("the moved box left the straightened picture", Inscribed.fits(3000.0, 2000.0, 10.0, g.crop))
        assertEquals(tilted.crop.width, g.crop.width, 1e-6)
        assertEquals(tilted.crop.height, g.crop.height, 1e-6)
    }

    @Test
    fun minSideRespected() {
        val s = session(start, CropHandle.BOTTOM_RIGHT, br)
        val g = s.move(screenOf(br) + Vec2(-5000.0, -5000.0))
        assertEquals(Limits.MIN_CROP_PX, g.crop.width, 1e-9)
        assertEquals(Limits.MIN_CROP_PX, g.crop.height, 1e-9)
    }

    @Test
    fun cancelRestoresStartGeometry() {
        val s = session(start, CropHandle.TOP_LEFT, Vec2(300.0, 200.0))
        s.move(screenOf(Vec2(300.0, 200.0)) + Vec2(40.0, 40.0))
        assertEquals(start, s.cancel())
        // A release with no move commits the start unchanged.
        assertEquals(start, session(start, CropHandle.TOP_LEFT, Vec2(300.0, 200.0)).release())
        // A release after moves is whole pixels.
        val r = session(start, CropHandle.TOP_LEFT, Vec2(300.0, 200.0)).apply { move(screenOf(Vec2(300.0, 200.0)) + Vec2(10.3, 7.7)) }.release()
        assertEquals(Math.floor(r.crop.left), r.crop.left, 0.0)
        assertEquals(Math.floor(r.crop.top), r.crop.top, 0.0)
        assertTrue(!r.cropAuto)
    }
}

class CropHitTestTest {
    private val box = RectD(100.0, 200.0, 700.0, 600.0)
    private val target = 132.0 // 48 dp at 2.75

    @Test
    fun cornerBeatsEdge() {
        assertEquals(CropHandle.TOP_LEFT, CropHitTest.hit(Vec2(110.0, 230.0), box, target))
        assertEquals(CropHandle.BOTTOM_RIGHT, CropHitTest.hit(Vec2(720.0, 610.0), box, target))
        assertEquals(CropHandle.TOP_RIGHT, CropHitTest.hit(Vec2(680.0, 150.0), box, target))
        assertEquals(CropHandle.BOTTOM_LEFT, CropHitTest.hit(Vec2(50.0, 640.0), box, target))
    }

    @Test
    fun edgeBeatsInterior() {
        assertEquals(CropHandle.LEFT, CropHitTest.hit(Vec2(130.0, 400.0), box, target))
        assertEquals(CropHandle.RIGHT, CropHitTest.hit(Vec2(650.0, 400.0), box, target))
        assertEquals(CropHandle.TOP, CropHitTest.hit(Vec2(400.0, 160.0), box, target))
        assertEquals(CropHandle.BOTTOM, CropHitTest.hit(Vec2(400.0, 580.0), box, target))
    }

    @Test
    fun interiorIsMove() {
        assertEquals(CropHandle.MOVE, CropHitTest.hit(Vec2(400.0, 400.0), box, target))
    }

    @Test
    fun outsideIsUnclaimed() {
        assertNull(CropHitTest.hit(Vec2(400.0, 50.0), box, target))
        assertNull(CropHitTest.hit(Vec2(900.0, 400.0), box, target))
        assertNull(CropHitTest.hit(Vec2(0.0, 0.0), box, target))
    }

    @Test
    fun smallBoxKeepsCornersReachable() {
        val small = RectD(300.0, 300.0, 400.0, 380.0) // under 96 dp a side
        assertEquals(CropHandle.TOP_LEFT, CropHitTest.hit(Vec2(305.0, 305.0), small, target))
        assertEquals(CropHandle.TOP_RIGHT, CropHitTest.hit(Vec2(395.0, 305.0), small, target))
        assertEquals(CropHandle.BOTTOM_RIGHT, CropHitTest.hit(Vec2(395.0, 375.0), small, target))
        assertEquals(CropHandle.BOTTOM_LEFT, CropHitTest.hit(Vec2(305.0, 375.0), small, target))
        // From outside, too, each corner is the nearest one.
        assertEquals(CropHandle.BOTTOM_RIGHT, CropHitTest.hit(Vec2(440.0, 420.0), small, target))
        // The middle stays a move.
        assertEquals(CropHandle.MOVE, CropHitTest.hit(Vec2(350.0, 340.0), small, target))
    }
}

class StraightenDialTest {
    private val px = 8f * 2.75f

    @Test
    fun dragMapsToAngleAt8dpPerDegree() {
        assertEquals(100, StraightenDial.dragToTenths(0, -10 * px, px))
        assertEquals(-35, StraightenDial.dragToTenths(0, 3.5f * px, px))
        assertEquals(53, StraightenDial.dragToTenths(23, -3f * px, px))
    }

    @Test
    fun quantisedToTenths() {
        assertEquals(1, StraightenDial.dragToTenths(0, -0.12f * px, px))
        assertEquals(0, StraightenDial.dragToTenths(0, -0.04f * px, px))
        assertEquals(34, StraightenDial.tenthsOf(3.4000001))
        assertEquals("+3.4 deg", StraightenDial.label(34))
        assertEquals("-10.0 deg", StraightenDial.label(-100))
        assertEquals("0.0 deg", StraightenDial.label(0))
    }

    @Test
    fun clampedAtPlusMinus45() {
        assertEquals(450, StraightenDial.dragToTenths(0, -100 * px, px))
        assertEquals(-450, StraightenDial.dragToTenths(0, 100 * px, px))
        assertEquals(450, StraightenDial.nudge(450, 1))
        assertEquals(45.0, StraightenDial.degrees(999), 0.0)
    }

    @Test
    fun tenNudgesMakeExactlyOneDegree() {
        var t = StraightenDial.tenthsOf(9.3)
        repeat(10) { t = StraightenDial.nudge(t, 1) }
        assertEquals(103, t)
        assertEquals(10.3, StraightenDial.degrees(t), 0.0)
        repeat(10) { t = StraightenDial.nudge(t, -1) }
        assertEquals(9.3, StraightenDial.degrees(t), 0.0)
    }

    @Test
    fun resetReturnsZero() {
        assertEquals(0, StraightenDial.reset())
        assertEquals(0.0, StraightenDial.degrees(StraightenDial.reset()), 0.0)
    }

    /** E-3: the nudges sit beside the ruler only where -15 and +15 stay in view; else the ruler takes the whole width. */
    @Test
    fun fifteenLabelsStayInView() {
        fun half(rulerDp: Float) = rulerDp / 2
        val need = StraightenDial.LABELLED_DEGREES * StraightenDial.DP_PER_DEGREE + StraightenDial.LABEL_ROOM_DP
        // Phone portrait: the controls row is about 403 dp.
        assertTrue(StraightenDial.nudgesBeside(403f))
        assertTrue(half(403f - 2 * StraightenDial.NUDGE_SLOT_DP) >= need)
        // Phone landscape's side panel: about 352 dp; beside the nudges the ruler would end at about +/-14 degrees.
        assertFalse(StraightenDial.nudgesBeside(352f))
        assertTrue("the ruler alone shows +/-15", half(352f) >= need)
    }
}
