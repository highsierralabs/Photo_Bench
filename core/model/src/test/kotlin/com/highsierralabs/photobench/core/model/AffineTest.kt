package com.highsierralabs.photobench.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AffineTest {
    private fun near(e: Vec2, a: Vec2, eps: Double = 1e-9) {
        assertEquals("x", e.x, a.x, eps)
        assertEquals("y", e.y, a.y, eps)
    }

    @Test fun thenAppliesThisFirst() {
        val a = Affine.translate(10.0, 0.0)
        val b = Affine.scale(2.0)
        near(Vec2(22.0, 2.0), (a then b).mapPoint(Vec2(1.0, 1.0)))   // (1+10)*2, 1*2
        near(Vec2(12.0, 2.0), (b then a).mapPoint(Vec2(1.0, 1.0)))   // 1*2+10
        val p = Vec2(3.0, -4.0)
        val r = Affine.rotateDegrees(33.0, 5.0, 6.0)
        near(r.mapPoint(a.mapPoint(p)), (a then r).mapPoint(p))
    }

    @Test fun inverseUndoesAndSingularIsNull() {
        val m = Affine.rotateDegrees(17.0, 3.0, 4.0) then Affine.scale(2.0, 0.5) then Affine.translate(-7.0, 9.0)
        val inv = m.inverse()!!
        assertTrue((m then inv).approxEquals(Affine.IDENTITY))
        assertNull(Affine.scale(1.0, 0.0).inverse())
        assertNull(Affine(1.0, 2.0, 0.0, 2.0, 4.0, 0.0).inverse())
    }

    @Test fun rotate90SendsXToY() {
        near(Vec2(0.0, 1.0), Affine.rotateDegrees(90.0).mapPoint(Vec2(1.0, 0.0)), 0.0)
        near(Vec2(-1.0, 0.0), Affine.rotateDegrees(90.0).mapPoint(Vec2(0.0, 1.0)), 0.0)
        // About a pivot: (2, 1) turned 90 degrees about (1, 1) is (1, 2).
        near(Vec2(1.0, 2.0), Affine.rotateDegrees(90.0, 1.0, 1.0).mapPoint(Vec2(2.0, 1.0)), 0.0)
    }

    @Test fun mapRectOfARotatedRectangleIsItsBoundingBox() {
        val r = Affine.rotateDegrees(45.0).mapRect(RectD(0.0, 0.0, 2.0, 2.0))
        val h = Math.sqrt(2.0)
        assertEquals(-h, r.left, 1e-12); assertEquals(0.0, r.top, 1e-12)
        assertEquals(h, r.right, 1e-12); assertEquals(2 * h, r.bottom, 1e-12)
    }

    @Test fun mapXAndMapYEqualMapPoint() {
        val m = Affine(1.5, -0.25, 3.0, 0.75, 2.0, -1.0)
        for (p in listOf(Vec2(0.0, 0.0), Vec2(3.5, -2.0), Vec2(-100.0, 7.25))) {
            val q = m.mapPoint(p)
            assertEquals(q.x, m.mapX(p.x, p.y), 0.0)
            assertEquals(q.y, m.mapY(p.x, p.y), 0.0)
        }
        near(Vec2(1.5 * 2 - 0.25 * 4, 0.75 * 2 + 2.0 * 4), m.mapVector(Vec2(2.0, 4.0)))
    }

    @Test fun meanScaleAndDet() {
        assertEquals(6.0, Affine.scale(2.0, 3.0).det, 0.0)
        assertEquals(Math.sqrt(6.0), Affine.scale(2.0, 3.0).meanScale, 1e-12)
        assertEquals(1.0, Affine.rotateDegrees(30.0).meanScale, 1e-12)
        assertEquals(-1.0, Affine.mirrorX(10.0).det, 0.0)
        assertEquals(1.0, Affine.mirrorX(10.0).meanScale, 0.0)
    }

    @Test fun mirrorAndRectToRect() {
        near(Vec2(7.0, 5.0), Affine.mirrorX(10.0).mapPoint(Vec2(3.0, 5.0)))
        val m = Affine.rectToRect(RectD(10.0, 20.0, 30.0, 60.0), RectD(0.0, 0.0, 100.0, 100.0))
        near(Vec2(0.0, 0.0), m.mapPoint(Vec2(10.0, 20.0)))
        near(Vec2(100.0, 100.0), m.mapPoint(Vec2(30.0, 60.0)))
    }
}
