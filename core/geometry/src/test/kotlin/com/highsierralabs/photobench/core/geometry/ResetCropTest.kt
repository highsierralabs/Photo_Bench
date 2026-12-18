package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** M4: Reset crop makes the crop automatic again. */
class ResetCropTest {
    private val src = IntSize(1200, 900)

    @Test fun aHandMadeCropResetIsTheAutomaticOne() {
        for (a in listOf(0.0, 6.4, -33.0)) for (p in AspectPreset.values()) {
            val g = GeometryOps.dragCrop(GeometryOps.straighten(Geometry.identity(src), src, a, p), src, CropHandle.TOP_LEFT, Vec2(80.0, 50.0), p)
            assertFalse(g.cropAuto)
            val r = GeometryOps.resetCrop(g, src, p)
            assertTrue(r.cropAuto)
            assertEquals(a, r.angleDeg, 0.0)
            val want = p.ratio(src)?.let { Inscribed.largestOfAspect(1200.0, 900.0, a, it) } ?: Inscribed.largestArea(1200.0, 900.0, a)
            assertEquals("$a $p", want, r.crop)
        }
        val g = Geometry(0, false, 0.0, RectD(5.0, 5.0, 100.0, 100.0), cropAuto = false)
        assertTrue(GeometryOps.resetCrop(g, src, AspectPreset.FREE).isIdentity(src))
    }
}
