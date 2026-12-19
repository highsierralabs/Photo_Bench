package com.highsierralabs.photobench.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.RenderedRegion
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.renderRegionByPainting
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.CellPlacement
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.NativeHeapProbe
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/**
 * ED-10, ED-11 (architecture.md §12.3): the region renderer (plan M11). A region rendered at the export's scale equals the
 * same rectangle of the export, at a lower scale it equals the export reduced, for a turned, straightened, cropped picture
 * with a mark of each kind and for a join; and what it decodes is bounded (read from [RegionDecodeLog], not a timing).
 * Planted faults: an off-by-one stored offset in the region decode; the whole picture decoded instead of the region.
 */
@RunWith(AndroidJUnit4::class)
class RenderRegionTest {
    private val ctx get() = T04.ctx
    private val records: MutableList<RegionDecodeRecord> = Collections.synchronizedList(ArrayList())

    /** Holds every dispatched task until the test runs it (finding 11's case). */
    private class HeldDispatcher : kotlinx.coroutines.CoroutineDispatcher() {
        val queue = java.util.concurrent.LinkedBlockingQueue<Runnable>()
        override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
            queue.add(block)
        }
    }

    @After
    fun clean() {
        RegionDecodeLog.sink = null
        RegionDecodeLog.built = null
        FixtureUris.clear(ctx)
        ImagingFactory.exportCache(ctx).listFiles()?.forEach { it.delete() }
    }

    private fun record() {
        records.clear()
        RegionDecodeLog.sink = { records += it }
    }

    /** The test card under 30% noise: a one-pixel shift changes nearly every pixel, a reduction averages it away. */
    private fun textured(w: Int, h: Int, seed: Long): Bitmap {
        val card = TestPictures.card(w, h)
        val noise = TestPictures.noise(w, h, seed)
        Canvas(card).drawBitmap(noise, 0f, 0f, Paint().apply { alpha = 77 })
        noise.recycle()
        return card
    }

    private suspend fun open(parts: ImagingParts, session: SessionId, name: String, b: Bitmap): SourceRef.File {
        val r = parts.imaging.open(FixtureUris.png(ctx, name, b).uri, session)
        b.recycle()
        assertTrue("$name: $r", r is OpenResult.Opened)
        return (r as OpenResult.Opened).ref
    }

    private suspend fun exportPng(parts: ImagingParts, doc: EditDoc): Bitmap {
        val e = T04.encoded(parts.imaging.export(doc, ExportRequest.Quality(OutputFormat.PNG)))
        val b = SavedFiles.decode(e.file.file)
        e.file.delete()
        assertEquals(parts.imaging.plan(doc).size, IntSize(b.width, b.height))
        return b
    }

    /** Per pixel, the largest channel difference (alpha included); its mean and 99th percentile over the compared pixels. */
    private class Diff(val mean: Double, val p99: Int, val max: Int, val n: Int) {
        override fun toString() = "mean %.2f p99 %d max %d over %d px".format(mean, p99, max, n)
    }

    private fun diff(n: Int, at: (Int) -> Pair<Int, Int>): Diff {
        val hist = IntArray(256)
        var sum = 0L
        var mx = 0
        for (i in 0 until n) {
            val (a, b) = at(i)
            var d = 0
            for (shift in intArrayOf(24, 16, 8, 0)) d = max(d, abs(((a ushr shift) and 0xff) - ((b ushr shift) and 0xff)))
            hist[d]++; sum += d; if (d > mx) mx = d
        }
        var acc = 0; var p99 = 0
        for (v in 0 until 256) { acc += hist[v]; if (acc >= 0.99 * n) { p99 = v; break } }
        return Diff(sum.toDouble() / max(1, n), p99, mx, n)
    }

    /** The region against the same rectangle of [export], from export px (x0, y0), skipping [inset] px round the edge. */
    private fun sameRect(region: RenderedRegion, export: Bitmap, x0: Int, y0: Int, inset: Int = 1): Diff {
        val b = region.bitmap
        val w = minOf(b.width, export.width - x0) - 2 * inset
        val h = minOf(b.height, export.height - y0) - 2 * inset
        val rp = IntArray(w * h); val ep = IntArray(w * h)
        b.getPixels(rp, 0, w, inset, inset, w, h)
        export.getPixels(ep, 0, w, x0 + inset, y0 + inset, w, h)
        return diff(w * h) { rp[it] to ep[it] }
    }

    /**
     * The region (at 1/k of the export's scale, from the frame's origin) against the export's k x k block means; [dx] shifts
     * the region by whole reduced px, as a control that the comparison sees a one-pixel misplacement.
     */
    private fun reduced(region: RenderedRegion, export: Bitmap, k: Int, dx: Int = 0): Diff {
        val bw = minOf(export.width / k, region.bitmap.width) - 1 - dx
        val bh = minOf(export.height / k, region.bitmap.height) - 1
        val row = IntArray(export.width * k)
        val means = IntArray(bw * bh)
        for (by in 0 until bh) {
            export.getPixels(row, 0, export.width, 0, by * k, export.width, k)
            for (bx in 0 until bw) {
                val acc = IntArray(4)
                for (yy in 0 until k) for (xx in 0 until k) {
                    val p = row[yy * export.width + bx * k + xx]
                    acc[0] += p ushr 24; acc[1] += (p shr 16) and 0xff; acc[2] += (p shr 8) and 0xff; acc[3] += p and 0xff
                }
                val q = k * k
                means[by * bw + bx] = ((acc[0] + q / 2) / q shl 24) or ((acc[1] + q / 2) / q shl 16) or ((acc[2] + q / 2) / q shl 8) or ((acc[3] + q / 2) / q)
            }
        }
        val rp = IntArray(bw * bh)
        region.bitmap.getPixels(rp, 0, bw, dx, 0, bw, bh)
        // Skip a one-pixel border, where the export's edge and the region's partial last pixel differ by construction.
        val idx = ArrayList<Int>()
        for (y in 1 until bh) for (x in 1 until bw) idx += y * bw + x
        return diff(idx.size) { rp[idx[it]] to means[idx[it]] }
    }

    private fun countColour(b: Bitmap, colour: Int, tol: Int): Int {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return px.count { p -> intArrayOf(16, 8, 0).all { s -> abs(((p shr s) and 0xff) - ((colour shr s) and 0xff)) <= tol } && (p ushr 24) == 255 }
    }

    // Margins (starting values, plan §10): the same rectangle at the same scale is the same chain and the same draw, so
    // all but rounding agree; the reduced comparison sets one filtered chain against a box mean of the full-size export.
    private val sameMean = 1.0
    private val sameP99 = 8
    private val reducedMean = 6.0
    private val reducedP99 = 20

    private fun assertSame(what: String, d: Diff) {
        TestReport.line("ED10 $what: $d")
        assertTrue("$what differs from the export: $d", d.mean <= sameMean && d.p99 <= sameP99)
    }

    private fun assertReduced(what: String, d: Diff) {
        TestReport.line("ED10 $what: $d")
        assertTrue("$what differs from the export reduced: $d", d.mean <= reducedMean && d.p99 <= reducedP99)
    }

    /** The comparison itself: the same region one reduced px to the side must fail the margins. */
    private fun assertControlFails(what: String, d: Diff) {
        TestReport.line("ED10 $what, control shifted 1 px: $d")
        assertTrue("$what: a one-pixel shift passes the margins ($d), so they prove nothing", d.mean > reducedMean || d.p99 > reducedP99)
    }

    @Test
    fun regionsMatchTheExport() = runBlocking {
        val parts = T04.parts()
        val session = parts.sessions.create()
        try {
            // (a) One picture, a quarter turn, +7.3 degrees, the inscribed crop, a mark of each kind inside the region.
            val ref = open(parts, session, "tex.png", textured(2400, 1600, 7))
            val g0 = Geometry(1, false, 7.3, RectD(0.0, 0.0, 1.0, 1.0), false)
            val g = g0.copy(crop = T04.inscribedCrop(g0.turnedFrameSize(ref.size), 7.3))
            val bare = EditDoc(ref, g)
            val toSource = bare.sourceToOutput().inverse()!!
            fun at(x: Double, y: Double) = Affine.translate(toSource.mapX(x, y), toSource.mapY(x, y))
            val magenta = 0xFFFF00FF.toInt(); val cyan = 0xFF00FFFF.toInt(); val orange = 0xFFFF8000.toInt()
            val purple = 0xFF8000FF.toInt(); val lime = 0xFF80FF00.toInt()
            val marks = listOf(
                Mark.Line(1, at(260.0, 500.0), magenta, 10.0, Vec2(-20.0, 0.0), Vec2(20.0, 0.0)),
                Mark.Arrow(2, at(355.0, 500.0), cyan, 10.0, Vec2(-20.0, -10.0), Vec2(20.0, 10.0)),
                Mark.Freehand(3, at(450.0, 500.0), orange, 8.0, listOf(Vec2(-15.0, -15.0), Vec2(0.0, 10.0), Vec2(15.0, -15.0))),
                Mark.Text(4, at(545.0, 500.0), purple, 1.0, "Ab", 30.0, Backing.NONE),
                Mark.Circle(5, at(640.0, 500.0), lime, 6.0, 18.0, false),
            )
            val doc = bare.copy(marks = marks)
            val out = doc.outputPixelSize()
            val export = exportPng(parts, doc)
            try {
                record()
                val r1 = parts.imaging.renderRegion(doc, ToolFrame.OUTPUT, RectD(200.0, 300.0, 700.0, 700.0), 1.0)
                assertEquals(IntSize(500, 400), r1.size)
                for ((m, c) in marks.zip(listOf(magenta, cyan, orange, purple, lime))) {
                    assertTrue("mark ${m.id} not in the region", countColour(r1.bitmap, c, 4) >= 30)
                }
                assertSame("picture at 1, 500x400 of $out", sameRect(r1, export, 200, 300))
                // Bounded: only the region's part of the source (its rotated footprint plus the margin) was decoded.
                val footprint = toSource.mapRect(RectD(200.0, 300.0, 700.0, 700.0)).let { it.width * it.height }
                val decoded = records.sumOf { it.totalPx }
                TestReport.line("ED10 picture at 1 decoded $decoded px for a footprint of ${footprint.toLong()} px of ${ref.size.pixels}")
                assertTrue("decoded $decoded px for a ${footprint.toLong()} px footprint", decoded <= 1.3 * footprint)
                r1.release()

                val r4 = parts.imaging.renderRegion(doc, ToolFrame.OUTPUT, RectD.of(out), 0.25)
                assertEquals(IntSize(ceil(out.width / 4.0).toInt(), ceil(out.height / 4.0).toInt()), r4.size)
                assertReduced("picture at 0.25 against the export reduced 4x", reduced(r4, export, 4))
                assertControlFails("picture at 0.25", reduced(r4, export, 4, dx = 1))
                r4.release()
            } finally {
                export.recycle()
            }

            // The TURNED frame (unclipped, transparent outside the picture), against the contract's default body.
            val rect = RectD(-300.0, -300.0, 500.0, 500.0)
            val t = parts.imaging.renderRegion(doc, ToolFrame.TURNED, rect, 0.5)
            val d = parts.imaging.renderRegionByPainting(doc, ToolFrame.TURNED, rect, 0.5)
            val n = t.size.width * t.size.height
            val tp = IntArray(n); val dp = IntArray(n)
            t.bitmap.getPixels(tp, 0, t.size.width, 0, 0, t.size.width, t.size.height)
            d.bitmap.getPixels(dp, 0, t.size.width, 0, 0, t.size.width, t.size.height)
            assertTrue("TURNED region has no transparent part", tp.any { it ushr 24 == 0 })
            assertTrue("TURNED region has no picture", tp.count { it ushr 24 == 255 } > n / 4)
            assertReduced("TURNED at 0.5 against the default body", diff(n) { tp[it] to dp[it] })
            t.release(); d.release()

            // (b) A join: a row of three textured cards with a 20 px gap and border, scaled to a common height of 400.
            val cards = listOf(open(parts, session, "c0.png", textured(900, 600, 11)), open(parts, session, "c1.png", textured(600, 900, 12)),
                open(parts, session, "c2.png", textured(800, 800, 13)))
            val dsts = listOf(IntRect(20, 20, 620, 420), IntRect(640, 20, 907, 420), IntRect(927, 20, 1327, 420))
            val cells = cards.mapIndexed { i, c -> JoinCell("c$i", c) }
            val placements = cards.mapIndexed { i, c -> CellPlacement(i, "c$i", dsts[i], dsts[i], RectD.of(c.size)) }
            val jd = JoinDoc(cells, JoinGrid(1, 3), GridMode.FILL, gap = 20, background = 0xFF203040.toInt(), border = true)
            val layout = JoinLayout(IntSize(1347, 440), IntSize(1347, 440), 1.0, false, placements, emptyList())
            val join = EditDoc.unedited(SourceRef.Join(jd, layout))
            val je = exportPng(parts, join)
            try {
                record()
                // Over cell 0's right part, the gap and most of cell 1; cell 2 (from x 927) is outside.
                val j1 = parts.imaging.renderRegion(join, ToolFrame.OUTPUT, RectD(500.0, 0.0, 900.0, 440.0), 1.0)
                assertSame("join at 1, 400x440 of ${layout.canvas}", sameRect(j1, je, 500, 0, inset = 0))
                val keys = records.map { it.key }
                assertFalse("cell 2 was decoded though it is outside the region", keys.any { it == cards[2].key })
                val c0 = records.filter { it.key == cards[0].key }
                assertEquals("cell 0 decoded once", 1, c0.size)
                TestReport.line("ED10 join at 1 decoded cell 0: ${c0[0].totalPx} px of ${cards[0].size.pixels}; cells decoded: ${keys.size}")
                assertTrue("cell 0 decoded ${c0[0].totalPx} px of ${cards[0].size.pixels}", c0[0].totalPx <= 0.4 * cards[0].size.pixels)
                j1.release()

                val j4 = parts.imaging.renderRegion(join, ToolFrame.OUTPUT, RectD.of(layout.canvas), 0.25)
                assertReduced("join at 0.25 against the export reduced 4x", reduced(j4, je, 4))
                assertControlFails("join at 0.25", reduced(j4, je, 4, dx = 1))
                j4.release()
            } finally {
                je.recycle()
            }
        } finally {
            parts.sessions.delete(session)
        }
    }

    @Test
    fun largeRegionIsBoundedAndCancellable() = runBlocking {
        val large = Fixtures.large8160x6120Jpeg()
        val parts = T04.parts()
        val session = parts.sessions.create()
        try {
            val ref = T04.openFile(parts, session, "large.jpg", large, "image/jpeg")
            large.delete()
            val doc = T04.m1Doc(ref)
            val out = doc.outputPixelSize()
            val picturePx = ref.size.pixels

            // A phone screen's worth (1080 x 2400) at actual size, mid-picture.
            val rect = RectD(1500.0, 2000.0, 2580.0, 4400.0)
            parts.imaging.renderRegion(doc, ToolFrame.OUTPUT, rect, 1.0).release() // warm the code paths
            record()
            T04.gc()
            val probe = NativeHeapProbe.start()
            val t0 = SystemClock.elapsedRealtime()
            val r = parts.imaging.renderRegion(doc, ToolFrame.OUTPUT, rect, 1.0)
            val ms = SystemClock.elapsedRealtime() - t0
            probe.stop()
            val peak = (probe.peak - probe.baseline) / T04.MB
            val decoded = records.sumOf { it.totalPx }
            val held = records.maxOf { it.largestStripPx }
            val resultMB = r.size.pixels * 4 / T04.MB
            r.release()
            TestReport.metric("ed10.screenRegion.ms", ms.toDouble(), "ms")
            TestReport.metric("ed10.screenRegion.peakDeltaMB", peak, "MB")
            TestReport.line("ED10 50 MP, 1080x2400 at 1: $ms ms, native peak +%.1f MB (result %.1f MB), decoded $decoded px of $picturePx".format(peak, resultMB))
            assertTrue("decoded $decoded px for a 2.6 MP region", decoded <= 2.0 * 1080 * 2400)
            assertTrue("held $held px at once", held <= 2.0 * 1080 * 2400)
            // One result bitmap plus the decoded part (4 bytes a px), with a quarter's slack and 32 MB.
            val bound = 1.25 * (1080.0 * 2400 + decoded) * 4 / T04.MB + 32
            assertTrue("native peak +%.1f MB over the bound %.1f MB".format(peak, bound), peak <= bound)

            // The whole picture at a phone's fit (long side 2400): sampled by the decoder, never full size.
            records.clear()
            T04.gc()
            val probe2 = NativeHeapProbe.start()
            val t1 = SystemClock.elapsedRealtime()
            val fit = parts.imaging.renderRegion(doc, ToolFrame.OUTPUT, RectD.of(out), 2400.0 / out.height)
            val ms2 = SystemClock.elapsedRealtime() - t1
            probe2.stop()
            val fitDecoded = records.sumOf { it.totalPx }
            val fitHeld = records.maxOf { it.largestStripPx }
            TestReport.line("ED10 50 MP whole at fit ${fit.size}: $ms2 ms, native peak +%.1f MB, ${records.size} bands at sample %d, decoded $fitDecoded px, at once $fitHeld px".format(
                (probe2.peak - probe2.baseline) / T04.MB, records.minOf { it.plan.sampleSize }))
            fit.release()
            assertTrue("fit decoded at sample 1", records.all { it.plan.sampleSize >= 2 })
            assertTrue("fit held $fitHeld px at once", fitHeld <= RegionPlan.BAND_PX)

            // Preview's largest request: the whole output at MAX_SIDE (scale about 0.58, no halving): cut into bands.
            records.clear()
            T04.gc()
            val probe3 = NativeHeapProbe.start()
            val big = parts.imaging.renderRegion(doc, ToolFrame.OUTPUT, RectD.of(out), 1.0)
            probe3.stop()
            val bigHeld = records.maxOf { it.largestStripPx }
            TestReport.line("ED10 50 MP whole at MAX_SIDE ${big.size} (scale %.3f): ${records.size} bands, largest decode $bigHeld px, native peak +%.1f MB".format(
                big.scale, (probe3.peak - probe3.baseline) / T04.MB))
            assertTrue(big.size.width <= RenderedRegion.MAX_SIDE && big.size.height <= RenderedRegion.MAX_SIDE)
            assertTrue("one band decoded $bigHeld px at once", bigHeld <= RegionPlan.BAND_PX)
            big.release()

            // Cancelled while it runs: CancellationException, and the native heap comes back.
            T04.gc()
            val base = T04.native()
            val started = CompletableDeferred<Unit>()
            RegionDecodeLog.sink = { started.complete(Unit) }
            val job = async(Dispatchers.Default) { parts.imaging.renderRegion(doc, ToolFrame.OUTPUT, RectD.of(out), 1.0) }
            started.await() // the first band decoded
            job.cancel()
            try {
                job.await().release()
                fail("a cancelled render returned a region")
            } catch (e: CancellationException) {
                // expected
            }
            T04.gc()
            val after = (T04.native() - base) / T04.MB
            TestReport.line("ED10 cancelled render: native +%.1f MB after a GC".format(after))
            assertTrue("native +%.1f MB after a cancelled render".format(after), after <= 32)

            // Review 7, finding 11: a region built for a caller that is cancelled after it is built and before it resumes
            // (the result discarded at a dispatcher boundary) is released, not left to a GC. The caller runs on a
            // dispatcher this test pumps by hand, so its resumption waits until the cancel has happened.
            RegionDecodeLog.sink = null
            val pump = HeldDispatcher()
            val builtLatch = java.util.concurrent.CountDownLatch(1)
            var built: RenderedRegion? = null
            RegionDecodeLog.built = { built = it; builtLatch.countDown() }
            val caller = kotlinx.coroutines.CoroutineScope(pump + kotlinx.coroutines.Job()).async {
                parts.imaging.renderRegion(doc, ToolFrame.OUTPUT, RectD(100.0, 100.0, 400.0, 400.0), 1.0)
            }
            pump.queue.poll(10, java.util.concurrent.TimeUnit.SECONDS)!!.run() // the caller starts and calls renderRegion
            assertTrue("the region was built", builtLatch.await(20, java.util.concurrent.TimeUnit.SECONDS))
            val resume = pump.queue.poll(20, java.util.concurrent.TimeUnit.SECONDS)
            assertTrue("the caller's resumption was dispatched", resume != null)
            caller.cancel() // after the region is built, before the caller receives it
            resume!!.run()
            val until = SystemClock.elapsedRealtime() + 10_000
            while (!caller.isCompleted && SystemClock.elapsedRealtime() < until) pump.queue.poll(100, java.util.concurrent.TimeUnit.MILLISECONDS)?.run()
            RegionDecodeLog.built = null
            assertTrue("the caller completed", caller.isCompleted)
            assertTrue("the caller was cancelled: ${caller.getCompletionExceptionOrNull()}", caller.getCompletionExceptionOrNull() is CancellationException)
            val lost = built!!
            TestReport.line("ED11 a region finished as its caller was cancelled: released=${lost.isReleased}, recycled=${lost.bitmap.isRecycled}")
            assertTrue("a region built for a cancelled caller was not released", lost.isReleased && lost.bitmap.isRecycled)
        } finally {
            parts.sessions.delete(session)
        }
    }
}
