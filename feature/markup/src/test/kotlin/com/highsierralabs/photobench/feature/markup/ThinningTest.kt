package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class ThinningTest {
    @Test
    fun closePointsDropped() {
        val pts = listOf(Vec2(0.0, 0.0), Vec2(0.5, 0.0), Vec2(1.0, 0.0), Vec2(1.6, 0.0), Vec2(2.0, 0.0), Vec2(3.2, 0.0))
        assertEquals(listOf(Vec2(0.0, 0.0), Vec2(1.6, 0.0), Vec2(3.2, 0.0)), Thinning.spaced(pts, 1.5))
    }

    @Test
    fun rdpKeepsCorners() {
        val leg1 = (0..50).map { Vec2(it * 2.0, 0.0) }
        val leg2 = (1..50).map { Vec2(100.0, it * 2.0) }
        val r = Thinning.rdp(leg1 + leg2, 0.5)
        assertEquals(listOf(Vec2(0.0, 0.0), Vec2(100.0, 0.0), Vec2(100.0, 100.0)), r)
    }

    /** The same screen stroke at two zooms keeps the same points (the tolerance is in screen px, not source px). */
    @Test
    fun toleranceIsInScreenUnits() {
        val path = (0..400).map { i -> val t = i / 400.0 * 6.0; Vec2(200 + 150 * cos(t), 300 + 150 * sin(t) + 3 * sin(t * 37)) }
        fun drawAt(scale: Double): Mark.Freehand {
            val host = FakeHost(doc(), Affine.scale(scale))
            val ix = interaction(host)
            ix.setKind(MarkKind.FREEHAND)
            ix.dragStart(path[0])
            for (p in path.drop(1)) ix.drag(p)
            ix.dragEnd()
            return host.committed.marks.single() as Mark.Freehand
        }
        val a = drawAt(0.25)
        val b = drawAt(1.0)
        assertEquals(a.points.size, b.points.size)
        // Local units are source px: 4x apart at these zooms.
        assertEquals(a.points.last().x, b.points.last().x * 4, 1e-6)
        assertTrue("simplified ${a.points.size}", a.points.size in 20..400)
    }

    @Test
    fun capAt2000Points() {
        val zig = (0 until 10_000).map { Vec2(it * 1.0, if (it % 2 == 0) 0.0 else 5.0) }
        val r = Thinning.simplify(zig, 0.5)
        assertTrue("kept ${r.size}", r.size <= 2000)
        assertEquals(zig.first(), r.first())
        assertEquals(zig.last(), r.last())
    }

    @Test
    fun twoPointStrokeKept() {
        val two = listOf(Vec2(0.0, 0.0), Vec2(5.0, 5.0))
        assertEquals(two, Thinning.simplify(two, 0.5))
        // A straight run of many points becomes its two ends.
        assertEquals(listOf(Vec2(0.0, 0.0), Vec2(99.0, 0.0)), Thinning.simplify((0..99).map { Vec2(it.toDouble(), 0.0) }, 0.5))
    }
}
