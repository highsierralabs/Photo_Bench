package com.highsierralabs.photobench.imaging

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.contracts.ExportPhase
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.CellPlacement
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.NativeHeapProbe
import com.highsierralabs.photobench.testing.RecordingStripper
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.TestReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * PF-1 inside the real export (plans/T04-imaging.md §6, 1 of 3), on Fixtures' 8160x6120 JPEG. Bounds: native peak above
 * the baseline under [bound]; when the encode starts, under 1.1 x output bytes + 32 MB (the source is gone before the
 * encode, §5); within 32 MB of the baseline after release and a GC.
 * Planted fault: release the decoded source after encoding instead of before.
 */
@RunWith(AndroidJUnit4::class)
class LargeExportTest {
    private val ctx get() = T04.ctx
    private val held = ArrayList<ExportResult.Encoded>()
    private val slack = 32L * 1024 * 1024

    @After
    fun clean() {
        held.forEach { it.file.delete() }
        FixtureUris.clear(ctx)
    }

    /**
     * 1.25 x the larger of the draw's (source decode + output) and the encode's (output + the encoder's own copy, observed at
     * 0.73 x the output for a 64 MP JPEG, so 1.75 x output), + 32 MB. See the plan's Decision log (2026-12-17, encoder buffer).
     */
    private fun bound(sourceBytes: Long, outBytes: Long): Long = (1.25 * maxOf(sourceBytes + outBytes, (1.75 * outBytes).toLong())).toLong() + slack

    private fun metric(name: String, v: Double, unit: String) = TestReport.metric("pf1.$name", v, unit)

    private class Run(val result: ExportResult, val peakDelta: Long, val encodeDelta: Long, val ms: Long, val phases: String)

    private suspend fun measured(parts: ImagingParts, doc: EditDoc, req: ExportRequest): Run {
        T04.gc()
        val probe = NativeHeapProbe.start()
        val t0 = SystemClock.elapsedRealtime()
        var encodeAt = -1L
        val phaseAt = LinkedHashMap<ExportPhase, Long>()
        val r = parts.imaging.export(doc, req) { p ->
            phaseAt.putIfAbsent(p.phase, SystemClock.elapsedRealtime() - t0)
            if ((p.phase == ExportPhase.ENCODING || p.phase == ExportPhase.SEARCHING) && encodeAt < 0) encodeAt = T04.native()
        }
        val ms = SystemClock.elapsedRealtime() - t0
        probe.stop()
        return Run(r, probe.peak - probe.baseline, if (encodeAt < 0) -1 else encodeAt - probe.baseline, ms,
            phaseAt.entries.joinToString(" ") { "${it.key.name.lowercase()}@${it.value}ms" })
    }

    @Test
    fun fiftyMegapixelExport() = runBlocking {
        val large = Fixtures.large8160x6120Jpeg()
        val stripper = RecordingStripper()
        val parts = T04.parts(stripper)
        val session = parts.sessions.create()
        try {
            val ref = T04.openFile(parts, session, "large.jpg", large, "image/jpeg")
            large.delete()
            assertEquals(IntSize(8160, 6120), ref.size)
            val sourceBytes = 8160L * 6120 * 4

            // (a) Quality(JPEG, 92) of M1's document.
            val doc = T04.m1Doc(ref)
            val plan = parts.imaging.plan(doc)
            T04.gc()
            val base0 = T04.native()
            val a = measured(parts, doc, ExportRequest.Quality(OutputFormat.JPEG, 92))
            val ea = T04.encoded(a.result).also { held += it }
            assertEquals(plan.size, ea.file.size)
            assertEquals(plan.size, SavedFiles.sizeOf(ea.file.file))
            SavedFiles.decode(ea.file.file, 1024).recycle()
            val outBytes = plan.size.pixels * 4
            val boundA = bound(sourceBytes, outBytes)
            val boundEncode = (1.1 * outBytes).toLong() + slack
            metric("a.peakDeltaMB", a.peakDelta / T04.MB, "MB")
            metric("a.atEncodeDeltaMB", a.encodeDelta / T04.MB, "MB")
            metric("a.boundMB", boundA / T04.MB, "MB")
            metric("a.ms", a.ms.toDouble(), "ms")
            TestReport.line("PF1 a ${plan.size} bytes=${ea.file.bytes} phases ${a.phases}")
            assertTrue("(a) native peak ${a.peakDelta / T04.MB} MB over the bound ${boundA / T04.MB} MB", a.peakDelta < boundA)
            assertTrue("(a) native at the encode ${a.encodeDelta / T04.MB} MB over ${boundEncode / T04.MB} MB: the source was not released before encoding",
                a.encodeDelta in 0 until boundEncode)
            val aBytes = ea.file.bytes
            ea.file.delete(); held.clear()
            T04.gc()
            val afterDelta = T04.native() - base0
            metric("a.afterReleaseDeltaMB", afterDelta / T04.MB, "MB")
            assertTrue("(a) ${afterDelta / T04.MB} MB still held after release and a GC", afterDelta < slack)

            // (b) JpegTarget: 10% over (a)'s size (the flat card is under 2 MB even at 100), so the search climbs above 92 and
            // must separate a quality that fits from one that does not.
            val target = aBytes * 11 / 10
            val callsBefore = stripper.calls.size
            val b = measured(parts, doc, ExportRequest.JpegTarget(target))
            val eb = T04.encoded(b.result).also { held += it }
            val encodes = stripper.calls.size - callsBefore
            metric("b.encodes", encodes.toDouble(), "")
            metric("b.peakDeltaMB", b.peakDelta / T04.MB, "MB")
            metric("b.ms", b.ms.toDouble(), "ms")
            TestReport.line("PF1 b target=$target bytes=${eb.file.bytes} quality=${eb.file.quality} encodes=$encodes")
            assertTrue("(b) ${eb.file.bytes} bytes over the target $target", eb.file.bytes <= target)
            assertTrue("(b) $encodes encodes", encodes in 1..7)
            assertTrue("(b) native peak ${b.peakDelta / T04.MB} MB over ${boundA / T04.MB} MB", b.peakDelta < boundA)
            eb.file.delete(); held.clear()

            // (b2) A JPEG target the floor cannot meet: Unreachable, with an offer at quality 80 that fits, smaller than the plan.
            val small = 100_000L
            val b2 = measured(parts, doc, ExportRequest.JpegTarget(small))
            assertTrue("(b2) expected Unreachable, got ${b2.result}", b2.result is ExportResult.Unreachable)
            val un = b2.result as ExportResult.Unreachable
            val offer = un.offer?.file
            un.offer?.let { held += it }
            TestReport.line("PF1 b2 target=$small floorBytes=${un.floorBytes} offer=${offer?.size} bytes=${offer?.bytes} quality=${offer?.quality} ms=${b2.ms}")
            assertTrue("(b2) the floor ${un.floorBytes} fits $small", un.floorBytes > small)
            assertTrue("(b2) no offer", offer != null)
            assertTrue("(b2) the offer ${offer!!.bytes} is over $small", offer.bytes <= small)
            assertEquals(Limits.DOWNSCALE_OFFER_QUALITY, offer.quality)
            assertEquals(offer.size, SavedFiles.sizeOf(offer.file))
            assertTrue("(b2) offer ${offer.size} not below ${plan.size}", offer.size.width < plan.size.width)
            assertTrue("(b2) native peak ${b2.peakDelta / T04.MB} MB over ${boundA / T04.MB} MB", b2.peakDelta < boundA)
            offer.delete(); held.clear()
            assertTrue("(b2) the export cache holds files", ImagingFactory.exportCache(ctx).listFiles().isNullOrEmpty())

            // (b3) A PNG target below the full PNG's size: the downscaled PNG that fits.
            val pngTarget = 500_000L
            val b3 = measured(parts, doc, ExportRequest.PngTarget(pngTarget))
            val e3 = T04.encoded(b3.result).also { held += it }
            TestReport.line("PF1 b3 png target=$pngTarget ${e3.file.size} bytes=${e3.file.bytes} ms=${b3.ms}")
            assertTrue("(b3) ${e3.file.bytes} over $pngTarget", e3.file.bytes <= pngTarget)
            assertEquals(OutputFormat.PNG, e3.file.format)
            assertEquals(e3.file.size, SavedFiles.sizeOf(e3.file.file))
            assertTrue("(b3) native peak ${b3.peakDelta / T04.MB} MB over ${boundA / T04.MB} MB", b3.peakDelta < boundA)
            e3.file.delete(); held.clear()

            // (c) A 3x3 join of nine cells of the same file, at the cap.
            val natural = IntSize(8160 * 3, 6120 * 3)
            val canvas = Limits.capToPixels(natural)
            val cw = canvas.width / 3
            val ch = canvas.height / 3
            val cells = (0 until 9).map { JoinCell("c$it", ref) }
            val placements = (0 until 9).map { i ->
                val r = IntRect((i % 3) * cw, (i / 3) * ch, (i % 3 + 1) * cw, (i / 3 + 1) * ch)
                CellPlacement(i, "c$i", r, r, RectD.of(ref.size))
            }
            val layout = JoinLayout(canvas, natural, canvas.width.toDouble() / natural.width, true, placements, emptyList())
            val joinDoc = EditDoc.unedited(SourceRef.Join(JoinDoc(cells, JoinGrid(3, 3)), layout))
            val c = measured(parts, joinDoc, ExportRequest.Quality(OutputFormat.JPEG, 92))
            val ec = T04.encoded(c.result).also { held += it }
            assertEquals(canvas, ec.file.size)
            assertEquals(canvas, SavedFiles.sizeOf(ec.file.file))
            val cellDecode = 4080L * 3060 * 4 // sample 2 for a 0.38 scale
            val boundC = bound(cellDecode, canvas.pixels * 4)
            metric("c.peakDeltaMB", c.peakDelta / T04.MB, "MB")
            metric("c.boundMB", boundC / T04.MB, "MB")
            metric("c.ms", c.ms.toDouble(), "ms")
            TestReport.line("PF1 c $canvas bytes=${ec.file.bytes} phases ${c.phases}")
            assertTrue("(c) native peak ${c.peakDelta / T04.MB} MB over ${boundC / T04.MB} MB", c.peakDelta < boundC)
            ec.file.delete(); held.clear()

            // (d) PNG: one complete run (the Java heap peak beside the limit, D-27), then one cancelled after the encode starts.
            val heap = JavaHeapProbe()
            val dFull = measured(parts, doc, ExportRequest.Quality(OutputFormat.PNG))
            heap.stop()
            val ed = T04.encoded(dFull.result).also { held += it }
            metric("d.pngMs", dFull.ms.toDouble(), "ms")
            metric("d.pngMB", ed.file.bytes / T04.MB, "MB")
            metric("d.javaHeapPeakMB", heap.peak / T04.MB, "MB")
            metric("d.javaHeapMaxMB", Runtime.getRuntime().maxMemory() / T04.MB, "MB")
            metric("d.peakDeltaMB", dFull.peakDelta / T04.MB, "MB")
            assertTrue("(d) Java heap peak ${heap.peak / T04.MB} MB over three quarters of ${Runtime.getRuntime().maxMemory() / T04.MB} MB",
                heap.peak < Runtime.getRuntime().maxMemory() * 3 / 4)
            ed.file.delete(); held.clear()

            val started = CompletableDeferred<Long>()
            val job = async(Dispatchers.Default) {
                parts.imaging.export(doc, ExportRequest.Quality(OutputFormat.PNG)) { p ->
                    if (p.phase == ExportPhase.ENCODING && p.fraction > 0f) started.complete(SystemClock.elapsedRealtime())
                }
            }
            val startedAt = withTimeout(120_000) { started.await() }
            job.cancel()
            var cancelledOk = false
            try { job.await() } catch (e: CancellationException) { cancelledOk = true }
            val endMs = SystemClock.elapsedRealtime() - startedAt
            metric("d.cancelMs", endMs.toDouble(), "ms")
            assertTrue("(d) the cancelled export returned a result", cancelledOk)
            assertTrue("(d) the cancelled export took $endMs ms to end", endMs < 3000)
            val left = ImagingFactory.exportCache(ctx).listFiles()?.map { it.name } ?: emptyList()
            assertTrue("(d) the export cache holds $left", left.isEmpty())
        } finally {
            parts.sessions.delete(session)
            ImagingFactory.exportCache(ctx).listFiles()?.forEach { it.delete() }
            File(ctx.cacheDir, "pbtest_large-v1-8160x6120.jpg").delete()
        }
    }
}
