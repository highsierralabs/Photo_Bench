package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.management.ManagementFactory

/**
 * v1.2 review finding 12 (PF-3): the join's draw paths allocate nothing per frame. [SceneFrame] holds the screen geometry
 * (the pictures, the loupe's focus, the shade) and [CutLabelText] the label; both are checked against the geometry they
 * replace and measured with the JVM's per-thread allocation counter.
 */
class SceneFrameTest {
    private val doc = TestDocs.doc(4, JoinGrid(2, 2))
    private val l = layout(doc)
    private val m = Affine(0.4, 0.0, 12.0, 0.0, 0.4, 30.0)

    private fun cut(edge: Edge, amount: Int) = PendingCut(doc.cells[0].id, 0, edge, HandleKind.SEAM, 0, amount, Vec2.ZERO, 20.0)

    @Test
    fun theFrameGivesTheSameGeometryAsTheShapesItReplaces() {
        val f = SceneFrame()
        f.update(l, Affine.IDENTITY, m)
        for (edge in Edge.values()) for (amount in listOf(0, 30, 200)) for (finger in listOf(Vec2(100.0, 150.0), Vec2(-1e4, 1e4))) {
            val c = cut(edge, amount)
            assertTrue(f.cut(c, finger.x, finger.y))
            val want = CutGeometry.focus(l, c, m, finger)!!
            assertEquals("$edge $amount focus x", want.x, f.focusX, 1e-6)
            assertEquals("$edge $amount focus y", want.y, f.focusY, 1e-6)
            val shade = CutGeometry.shade(l, c)
            if (shade == null) {
                assertFalse(f.hasShade)
            } else {
                val s = m.mapRect(shade)
                assertTrue(f.hasShade)
                assertEquals(s.left, f.shade[0].toDouble(), 1e-3)
                assertEquals(s.top, f.shade[1].toDouble(), 1e-3)
                assertEquals(s.right, f.shade[2].toDouble(), 1e-3)
                assertEquals(s.bottom, f.shade[3].toDouble(), 1e-3)
            }
        }
        for (k in 0 until f.count) {
            val p = l.cells[k]
            val r = m.mapRect(p.dst.toRectD())
            assertEquals(r.left, f.rects[4 * k].toDouble(), 1e-3)
            assertEquals(r.bottom, f.rects[4 * k + 3].toDouble(), 1e-3)
            val o = f.maps[k]!!.mapPoint(Vec2(p.src.right, p.src.bottom))
            assertEquals("source to screen", r.right, o.x, 1e-6)
        }
        val t = CutLabelText()
        for (v in listOf(0, 7, 120, 98765, -5)) {
            t.set(v)
            assertEquals("$v px", t.toString())
        }
    }

    @Test
    fun aDragFrameAllocatesNothing() {
        val bean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val id = Thread.currentThread().id
        val cuts = (0 until 64).map { cut(Edge.RIGHT, it * 3) }
        val f = SceneFrame()
        val t = CutLabelText()
        fun frames(n: Int) {
            for (i in 0 until n) {
                f.update(l, Affine.IDENTITY, m)
                f.cut(cuts[i and 63], 100.0 + i % 50, 150.0 + i % 70)
                t.set(i % 500)
            }
        }
        var sink = 0.0
        fun oldFrames(n: Int) {
            for (i in 0 until n) {
                val c = cuts[i and 63]
                val toScreen = Affine.IDENTITY then m
                sink += CutGeometry.focus(l, c, toScreen, Vec2(100.0, 150.0))!!.x
                sink += CutGeometry.shade(l, c)?.let { toScreen.mapRect(it).left } ?: 0.0
                sink += "${c.amount} px".length
            }
        }
        frames(20_000)
        oldFrames(20_000)
        val a0 = bean.getThreadAllocatedBytes(id)
        frames(10_000)
        val a1 = bean.getThreadAllocatedBytes(id)
        oldFrames(10_000)
        val a2 = bean.getThreadAllocatedBytes(id)
        assertTrue("the meter sees the old path's allocations: ${a2 - a1} bytes ($sink)", a2 - a1 > 100_000)
        assertTrue("10,000 drag frames allocate nothing: ${a1 - a0} bytes", a1 - a0 < 2_048)
    }
}
