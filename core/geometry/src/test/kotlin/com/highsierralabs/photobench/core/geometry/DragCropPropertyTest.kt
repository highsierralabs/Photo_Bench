package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

/** M3: 20,000 seeded random drags; every result valid. */
class DragCropPropertyTest {

    @Test fun everyDragGivesAValidBox() {
        val presets = AspectPreset.values()
        val handles = CropHandle.values()
        for (seed in 1L..20000L) {
            val gen = Gen(seed)
            val src = gen.size(20, 5000)
            val q = gen.int(0, 3)
            val f = if (q % 2 == 1) src.swapped() else src
            val w = f.width.toDouble(); val h = f.height.toDouble()
            val angle = gen.angle()
            val preset = presets[gen.int(0, presets.size - 1)]
            val ratio = preset.ratio(f)
            val crop = if (ratio == null) gen.handMadeCrop(f, angle) else {
                val full = Inscribed.ofAspect(w, h, angle, ratio, gen.range(0.2, 0.8) * w, gen.range(0.2, 0.8) * h)
                if (full.isEmpty) Inscribed.largestOfAspect(w, h, angle, ratio) else Brute.scaled(full, gen.range(0.2, 1.0))
            }
            val start = Geometry(q, gen.bool(), angle, crop, gen.bool())
            val handle = handles[gen.int(0, handles.size - 1)]
            val k = gen.range(0.0, 2.0)
            val delta = Vec2(gen.range(-1.0, 1.0) * k * w, gen.range(-1.0, 1.0) * k * h)
            val minSide = gen.range(1.0, 64.0)
            val r = GeometryOps.dragCrop(start, src, handle, delta, preset, minSide)
            val b = r.crop
            val s = start.crop
            val ctx = "seed $seed: $start $handle $delta $preset min $minSide -> $b"
            assertTrue(ctx, Brute.finite(b))
            assertTrue("$ctx outside R", Brute.inside(r, src))
            assertFalse(ctx, r.cropAuto)
            assertEquals(ctx, start.angleDeg, r.angleDeg, 0.0)
            assertEquals(ctx, start.quarterTurns, r.quarterTurns)
            assertEquals(ctx, start.flip, r.flip)
            val mx = min(minSide, s.width); val my = min(minSide, s.height)
            assertTrue("$ctx width under min", b.width >= mx * (1 - 1e-9) - 1e-9)
            assertTrue("$ctx height under min", b.height >= my * (1 - 1e-9) - 1e-9)
            if (ratio != null) assertEquals("$ctx aspect", ratio, b.width / b.height, 1e-9 * max(ratio, 1.0 / ratio) * 10)
            val sx = handle.sx; val sy = handle.sy
            if (handle != CropHandle.MOVE) {
                // The anchor: the opposite corner, or the opposite edge (and under a preset, the centre line).
                if (sx > 0) assertEquals(ctx, s.left, b.left, 0.0)
                if (sx < 0) assertEquals(ctx, s.right, b.right, 0.0)
                if (sy > 0) assertEquals(ctx, s.top, b.top, 0.0)
                if (sy < 0) assertEquals(ctx, s.bottom, b.bottom, 0.0)
                if (ratio == null) {
                    if (sx == 0) { assertEquals(ctx, s.left, b.left, 0.0); assertEquals(ctx, s.right, b.right, 0.0) }
                    if (sy == 0) { assertEquals(ctx, s.top, b.top, 0.0); assertEquals(ctx, s.bottom, b.bottom, 0.0) }
                } else {
                    if (sx == 0) assertEquals(ctx, s.centerX, b.centerX, 1e-9 * max(1.0, w))
                    if (sy == 0) assertEquals(ctx, s.centerY, b.centerY, 1e-9 * max(1.0, h))
                }
            } else {
                assertEquals(ctx, s.width, b.width, 1e-9 * w)
                assertEquals(ctx, s.height, b.height, 1e-9 * h)
            }
            // Non-finite deltas count as zero.
            if (seed % 20 == 0L) {
                for (bad in listOf(Vec2(Double.NaN, Double.NaN), Vec2(Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY))) {
                    assertEquals(ctx, s, GeometryOps.dragCrop(start, src, handle, bad, preset, minSide).crop)
                }
            }
        }
    }
}
