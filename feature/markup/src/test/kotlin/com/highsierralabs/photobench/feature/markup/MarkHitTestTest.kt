package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MarkHitTestTest {
    private val tol = 16.0
    private val textTol = 8.0

    private fun hit(marks: List<Mark>, s: Affine, x: Double, y: Double) =
        MarkHitTest.topmost(marks, s, x, y, tol, textTol, FakeMeasure, FAKE_BASELINE)

    private fun line(id: Long, w: Double, a: Vec2, b: Vec2, affine: Affine = Affine.IDENTITY) = Mark.Line(id, affine, -1, w, a, b)

    @Test
    fun lineInsideTolerance() {
        val m = listOf(line(1, 2.0, Vec2(0.0, 0.0), Vec2(100.0, 0.0)))
        assertEquals(1L, hit(m, Affine.IDENTITY, 50.0, 16.9))
        assertEquals(1L, hit(m, Affine.IDENTITY, 50.0, -16.9))
        assertEquals("beyond the end, inside the tolerance", 1L, hit(m, Affine.IDENTITY, 112.0, 0.0))
    }

    @Test
    fun lineOutsideTolerance() {
        val m = listOf(line(1, 2.0, Vec2(0.0, 0.0), Vec2(100.0, 0.0)))
        assertNull(hit(m, Affine.IDENTITY, 50.0, 17.1))
        assertNull(hit(m, Affine.IDENTITY, 117.5, 0.0))
    }

    @Test
    fun thickStrokeAddsHalfWidth() {
        val m = listOf(line(1, 20.0, Vec2(0.0, 0.0), Vec2(100.0, 0.0)))
        assertEquals(1L, hit(m, Affine.IDENTITY, 50.0, 25.9))
        assertNull(hit(m, Affine.IDENTITY, 50.0, 26.1))
        // The half width is on screen: the same mark under a 0.5x matrix.
        assertEquals(1L, hit(m, Affine.scale(0.5), 25.0, 20.9))
        assertNull(hit(m, Affine.scale(0.5), 25.0, 21.1))
    }

    @Test
    fun arrowHeadHit() {
        val m = listOf(Mark.Arrow(1, Affine.IDENTITY, -1, 4.0, Vec2(0.0, 0.0), Vec2(100.0, 0.0)))
        assertEquals("inside the head", 1L, hit(m, Affine.IDENTITY, 92.0, 0.0))
        // Beside the head's corner: 20.4 px from the shaft, about 13 px from the head's edge.
        assertEquals("near the head", 1L, hit(m, Affine.IDENTITY, 90.0, 20.0))
        assertNull("past the tip", hit(m, Affine.IDENTITY, 117.0, 0.0))
    }

    @Test
    fun textBoxHit() {
        // "Hi" at 100: block 120 x 125, box grown 35 across and 20 down.
        val m = listOf(Mark.Text(1, Affine.translate(500.0, 500.0), -1, 1.0, "Hi", 100.0, Backing.BOX))
        assertEquals(1L, hit(m, Affine.IDENTITY, 500.0 + 95 + 7.9, 500.0))
        assertNull(hit(m, Affine.IDENTITY, 500.0 + 95 + 8.1, 500.0))
        assertEquals(1L, hit(m, Affine.IDENTITY, 500.0, 500.0 - 82.5 - 7.9))
        // Without a box only the block counts.
        val plain = listOf(Mark.Text(1, Affine.translate(500.0, 500.0), -1, 1.0, "Hi", 100.0, Backing.NONE))
        assertNull(hit(plain, Affine.IDENTITY, 500.0 + 60 + 8.1, 500.0))
        assertEquals(1L, hit(plain, Affine.IDENTITY, 500.0 + 60 + 7.9, 500.0))
    }

    @Test
    fun topmostWins() {
        val a = line(1, 4.0, Vec2(0.0, 0.0), Vec2(100.0, 100.0))
        val b = Mark.Arrow(2, Affine.IDENTITY, -1, 4.0, Vec2(100.0, 0.0), Vec2(0.0, 100.0))
        assertEquals(2L, hit(listOf(a, b), Affine.IDENTITY, 50.0, 50.0))
        assertEquals(1L, hit(listOf(b, a), Affine.IDENTITY, 50.0, 50.0))
        assertEquals("only the first is there", 1L, hit(listOf(a, b), Affine.IDENTITY, 10.0, 10.0))
    }

    @Test
    fun toleranceConstantInScreenPxAtAnyZoom() {
        val m = listOf(line(1, 0.001, Vec2(0.0, 0.0), Vec2(400.0, 0.0), Affine.translate(100.0, 100.0)))
        for (zoom in listOf(0.25, 1.0, 4.0)) {
            val s = Affine.scale(zoom)
            val y = 100.0 * zoom
            assertEquals("x$zoom inside", 1L, hit(m, s, 150.0 * zoom, y + 15.9))
            assertNull("x$zoom outside", hit(m, s, 150.0 * zoom, y + 16.2))
        }
    }
}
