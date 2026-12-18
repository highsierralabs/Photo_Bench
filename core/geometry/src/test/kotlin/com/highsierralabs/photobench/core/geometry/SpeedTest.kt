package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M6: a regression tripwire for the per-frame paths (PF-3's own measurement is T05's, on the phone): a million calls of
 * dragCrop and of straighten each under 2 s on this PC after a warm-up of 100,000.
 */
class SpeedTest {
    private val src = IntSize(8160, 6120)
    private val presets = AspectPreset.values()
    private val handles = CropHandle.values()
    private val deltas = Array(64) { i -> Vec2((i * 37 % 64 - 32) * 40.0, (i * 23 % 64 - 32) * 30.0) }

    private fun drags(start: Geometry, n: Int): Double {
        var sink = 0.0
        for (i in 0 until n) {
            val r = GeometryOps.dragCrop(start, src, handles[i % handles.size], deltas[i and 63], presets[(i / 9) % presets.size])
            sink += r.crop.right
        }
        return sink
    }

    private fun straightens(start: Geometry, n: Int): Double {
        var sink = 0.0
        for (i in 0 until n) {
            val r = GeometryOps.straighten(start, src, (i % 901 - 450) / 10.0, presets[i % presets.size])
            sink += r.crop.left
        }
        return sink
    }

    @Test fun aMillionCallsEachUnderTwoSeconds() {
        val start = Geometry(0, false, 12.5, Brute.scaled(Inscribed.largestArea(8160.0, 6120.0, 12.5), 0.7), cropAuto = false)
        val auto = Geometry.identity(src)
        drags(start, 100_000); straightens(auto, 50_000); straightens(start, 50_000)
        val t0 = System.nanoTime()
        val s1 = drags(start, 1_000_000)
        val t1 = System.nanoTime()
        val s2 = straightens(auto, 500_000) + straightens(start, 500_000)
        val t2 = System.nanoTime()
        val dragS = (t1 - t0) / 1e9
        val straightenS = (t2 - t1) / 1e9
        println("SpeedTest: 1,000,000 dragCrop in %.3f s; 1,000,000 straighten in %.3f s (sinks %.1f %.1f)".format(dragS, straightenS, s1, s2))
        assertTrue("dragCrop took $dragS s", dragS < 2.0)
        assertTrue("straighten took $straightenS s", straightenS < 2.0)
    }
}
