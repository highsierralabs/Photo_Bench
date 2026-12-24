package com.highsierralabs.photobench.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.NativeHeapProbe
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.TestReport
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * BL-8 (v1.6, plans/T04-imaging.md M13), 1 of 3: the 8160x6120 picture with areas over all of it exports within the
 * memory of its source and its output, the tiles worked out from nothing by the export itself. Prints what a tile and a
 * painted frame cost (no assertion on a time). Planted fault: the tiles' preview kept until the export ends.
 */
@RunWith(AndroidJUnit4::class)
class LargeCoverTest {
    private val ctx get() = T04.ctx

    @After
    fun clean() {
        FixtureUris.clear(ctx)
        ImagingFactory.exportCache(ctx).listFiles()?.forEach { it.delete() }
    }

    private fun ms(block: () -> Unit): Double {
        val t = SystemClock.elapsedRealtimeNanos()
        block()
        return (SystemClock.elapsedRealtimeNanos() - t) / 1e6
    }

    private fun report(what: String, times: List<Double>) {
        val later = times.drop(times.size / 2).sorted()
        TestReport.line("BL8 $what: first %.1f ms, then median %.1f, worst %.1f".format(times.first(), later[later.size / 2], later.last()))
    }

    @Test
    fun fiftyMegapixelsWithAreas() = runBlocking {
        val large = Fixtures.large8160x6120Jpeg()
        val parts = T04.parts()
        val session = parts.sessions.create()
        try {
            val ref = T04.openFile(parts, session, "large.jpg", large, "image/jpeg")
            large.delete()
            val centre = Vec2(4080.0, 3060.0)
            fun whole(e: CoverEffect, id: Long = 1) = Cover(id, CoverKind.BAR, centre, 4080.0, 3060.0, 0.0, emptyList(), e)
            fun quarter(e: CoverEffect) = Cover(1, CoverKind.CIRCLE, centre, 1020.0, 1020.0, 0.0, emptyList(), e)

            // The export first, on an instance that has made no tile: a blur over everything, a turned frost, a bar.
            val doc = T04.m1Doc(ref).copy(
                covers = listOf(
                    whole(CoverEffect.Gaussian(1)),
                    Cover(2, CoverKind.OVAL, Vec2(5000.0, 2000.0), 1800.0, 900.0, 30.0, emptyList(), CoverEffect.Frosted(1)),
                    Cover(3, CoverKind.BAR, Vec2(3000.0, 4000.0), 1200.0, 300.0, -12.0, emptyList(), CoverEffect.Solid(-0x1000000)),
                ),
            )
            T04.gc()
            val probe = NativeHeapProbe.start()
            val t0 = SystemClock.elapsedRealtime()
            val e = T04.encoded(parts.imaging.export(doc, ExportRequest.Quality(OutputFormat.JPEG, 92)))
            val exportMs = SystemClock.elapsedRealtime() - t0
            probe.stop()
            val plan = parts.imaging.plan(doc).size
            assertEquals(plan, SavedFiles.sizeOf(e.file.file))
            val bytes = e.file.bytes
            e.file.delete()
            val peak = (probe.peak - probe.baseline) / T04.MB
            val out = plan.pixels * 4.0
            // The source and the output, and room for the tiles; the preview the tiles come from (48 MB) must be gone by then.
            val bound = (8160.0 * 6120 * 4 + out) / T04.MB + 24
            TestReport.metric("bl8.peakDeltaMB", peak, "MB")
            TestReport.metric("bl8.exportMs", exportMs.toDouble(), "ms")
            TestReport.line("BL8 export $plan with three areas: $bytes bytes, peak %.1f MB of %.1f allowed".format(peak, bound))
            assertTrue("native peak $peak MB over $bound MB", peak < bound)

            // What a frame of a drag costs, in the painter, on a screen-sized software canvas.
            val preview = parts.imaging.loadPreview(ref, Limits.PREVIEW_LONG_SIDE)
            val screen = Bitmap.createBitmap(1080, 810, Bitmap.Config.ARGB_8888)
            try {
                report("base from the preview", List(6) { ms { CoverTiles.baseOf(ref, preview) } })
                val base = CoverTiles.baseOf(ref, preview)!!
                val c = Canvas(screen)
                val fit = Affine.scale(1080.0 / 8160)
                val bare = EditDoc.unedited(ref)
                report("paint with no area", List(20) { ms { parts.imaging.paint(c, bare, preview, ToolFrame.OUTPUT, fit) } })
                for ((name, cover) in listOf(
                    "gaussian 1, whole" to whole(CoverEffect.Gaussian(1)), "gaussian 1, quarter" to quarter(CoverEffect.Gaussian(1)),
                    "gaussian 50, quarter" to quarter(CoverEffect.Gaussian(50)),
                    "pixelate 1, whole" to whole(CoverEffect.Pixelate(1)), "pixelate 1, quarter" to quarter(CoverEffect.Pixelate(1)),
                    "frosted 1, whole" to whole(CoverEffect.Frosted(1)), "frosted 100, whole" to whole(CoverEffect.Frosted(100)),
                    "frosted 1, quarter" to quarter(CoverEffect.Frosted(1)),
                )) {
                    var tile: CoverTile? = null
                    report("$name: tile", List(20) { ms { tile = CoverTiles.tileOf(cover, ref.size, base, Solids(emptyList())) } })
                    // Another place each time, as a drag gives: tile and painting together; then the same place again.
                    report("$name (${tile!!.bitmap.width}x${tile!!.bitmap.height}): paint, moved", List(20) { i ->
                        val d = bare.copy(covers = listOf(cover.copy(centre = Vec2(centre.x + i, centre.y))))
                        ms { parts.imaging.paint(c, d, preview, ToolFrame.OUTPUT, fit) }
                    })
                    val still = bare.copy(covers = listOf(cover))
                    report("$name: paint, still", List(20) { ms { parts.imaging.paint(c, still, preview, ToolFrame.OUTPUT, fit) } })
                }
                // M13.4: a blur a quarter of the picture across, over the edge of a Solid; one is dragged, then the other.
                val solid = Cover(9, CoverKind.CIRCLE, Vec2(centre.x + 1300, centre.y), 1020.0, 1020.0, 0.0, emptyList(), CoverEffect.Solid(-0x1000000))
                report("the Solid painted into the base", List(20) { ms { CoverTiles.paintedBase(base, Solids(listOf(solid))) } })
                for (e in listOf(CoverEffect.Gaussian(1), CoverEffect.Gaussian(50), CoverEffect.Pixelate(1), CoverEffect.Frosted(1), CoverEffect.Frosted(50))) {
                    fun frame(blur: Cover, over: Cover) = ms { parts.imaging.paint(c, bare.copy(covers = listOf(blur, over)), preview, ToolFrame.OUTPUT, fit) }
                    val blur = quarter(e)
                    report("$e beside a Solid: paint, the blur dragged", List(40) { frame(blur.copy(centre = Vec2(centre.x + it, centre.y)), solid) })
                    report("$e beside a Solid: paint, the Solid dragged", List(40) { frame(blur, solid.copy(centre = Vec2(solid.centre.x + 1 + it, centre.y))) })
                }
                // The worst: a Solid over half the picture dragged beside four frosts.
                val half = Cover(9, CoverKind.BAR, centre, 4080.0, 1530.0, 0.0, emptyList(), CoverEffect.Solid(-0x1000000))
                val four = List(4) { Cover(1L + it, CoverKind.CIRCLE, Vec2(1500.0 + 1700 * it, 1500.0), 1020.0, 1020.0, 0.0, emptyList(), CoverEffect.Frosted(1)) }
                report("four Frosted 1 beside a Solid half the picture: paint, the Solid dragged", List(40) {
                    val d = bare.copy(covers = four + half.copy(centre = Vec2(centre.x + it, centre.y)))
                    ms { parts.imaging.paint(c, d, preview, ToolFrame.OUTPUT, fit) }
                })
                c.setBitmap(null)
            } finally {
                preview.release()
                screen.recycle()
            }
        } finally {
            parts.sessions.delete(session)
            File(ctx.cacheDir, "pbtest_large-v1-8160x6120.jpg").delete()
        }
    }
}
