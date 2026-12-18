package com.highsierralabs.photobench.imaging

import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.core.model.CellPlacement
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.testing.CleanCheck
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.NativeHeapProbe
import com.highsierralabs.photobench.testing.PassThroughStripper
import com.highsierralabs.photobench.testing.PhonePhotos
import com.highsierralabs.photobench.testing.PhoneSuite
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.TestReport
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.min

/**
 * The operator's photos, run only by `node scripts/device-suite.mjs --phone` (which passes photoDir). Output only through
 * TestReport lines naming a photo by file name and pixel size: never a metadata value or a pixel. Nothing is written to
 * MediaStore. PF-1 (2 of 3) and OUT-4 (1 of 3, the export itself, before the stripper).
 */
@PhoneSuite
@RunWith(AndroidJUnit4::class)
class PhonePhotosTest {
    private val ctx get() = T04.ctx
    private val mb = T04.MB
    private val slack = 32L * 1024 * 1024

    @After
    fun clean() {
        ImagingFactory.exportCache(ctx).listFiles()?.forEach { it.delete() }
        FixtureUris.clear(ctx)
    }

    private fun bound(sourceBytes: Long, outBytes: Long): Long = (1.25 * maxOf(sourceBytes + outBytes, (1.75 * outBytes).toLong())).toLong() + slack

    /** Runs op under the native probe; prints "PF1 <photo> <operation> <ms> peak=<MB>"; returns its peak above the baseline. */
    private suspend fun <T> pf1(photo: String, operation: String, op: suspend () -> T): Pair<T, Long> {
        T04.gc()
        val probe = NativeHeapProbe.start()
        val t0 = SystemClock.elapsedRealtime()
        val r = op()
        val ms = SystemClock.elapsedRealtime() - t0
        probe.stop()
        val peak = probe.peak - probe.baseline
        TestReport.line("PF1 $photo $operation ${ms}ms peak=%.0fMB".format(peak / mb))
        return r to peak
    }

    private fun encodedOrFail(r: ExportResult, what: String): ExportResult.Encoded {
        assertTrue("$what: $r", r is ExportResult.Encoded)
        return r as ExportResult.Encoded
    }

    private fun gridJoin(refs: List<SourceRef.File>): SourceRef.Join {
        val nine = (0 until 9).map { refs[it % refs.size] }
        val slotW = nine.maxOf { it.size.width }
        val slotH = nine.maxOf { it.size.height }
        val natural = IntSize(slotW * 3, slotH * 3)
        val canvas = Limits.capToPixels(natural)
        val k = canvas.width.toDouble() / natural.width
        val cw = canvas.width / 3
        val ch = canvas.height / 3
        val placements = nine.mapIndexed { i, r ->
            val slot = IntRect((i % 3) * cw, (i / 3) * ch, (i % 3 + 1) * cw, (i / 3 + 1) * ch)
            val f = min(cw.toDouble() / r.size.width, ch.toDouble() / r.size.height)
            val w = (r.size.width * f).toInt(); val h = (r.size.height * f).toInt()
            val dst = IntRect(slot.left + (cw - w) / 2, slot.top + (ch - h) / 2, slot.left + (cw - w) / 2 + w, slot.top + (ch - h) / 2 + h)
            CellPlacement(i, "c$i", slot, dst, RectD.of(r.size))
        }
        val doc = JoinDoc(nine.mapIndexed { i, r -> JoinCell("c$i", r) }, JoinGrid(3, 3), com.highsierralabs.photobench.core.model.GridMode.FIT)
        return SourceRef.Join(doc, JoinLayout(canvas, natural, k, canvas != natural, placements, emptyList()))
    }

    @Test
    fun pf1RealPhotos() = runBlocking {
        assumeTrue("PF-1 phone check: no photoDir", PhonePhotos.available)
        val parts = T04.parts()
        val session = parts.sessions.create()
        val refs = ArrayList<SourceRef.File>()
        val failures = ArrayList<String>()
        var pngDone = false
        try {
            for (name in PhonePhotos.names()) {
                val desc = PhonePhotos.describe(name)
                val ref = PhonePhotos.copy(ctx, name).use { photo ->
                    val (r, _) = pf1(desc, "open") { parts.imaging.open(photo.uri, session) }
                    if (r !is OpenResult.Opened) { failures += "$desc open gave ${r.javaClass.simpleName}"; null } else r.ref
                } ?: continue
                refs += ref
                val sourceBytes = ref.size.pixels * 4
                val (preview, pp) = pf1(desc, "preview2048") { parts.imaging.loadPreview(ref, 2048) }
                preview.release()
                if (pp > bound(sourceBytes, 0)) failures += "$desc preview peak %.0f MB".format(pp / mb)
                val docs = listOf("unedited" to EditDoc.unedited(ref), "edited" to T04.m1Doc(ref))
                for ((label, doc) in docs) {
                    val plan = parts.imaging.plan(doc)
                    val (r, peak) = pf1(desc, "jpeg92-$label") { parts.imaging.export(doc, ExportRequest.Quality(OutputFormat.JPEG, 92)) }
                    val e = encodedOrFail(r, "$desc jpeg92-$label")
                    if (e.file.size != plan.size || SavedFiles.sizeOf(e.file.file) != plan.size) failures += "$desc jpeg92-$label size ${e.file.size}"
                    if (peak > bound(sourceBytes, plan.size.pixels * 4)) failures += "$desc jpeg92-$label peak %.0f MB".format(peak / mb)
                    e.file.delete()
                }
                val (t, tp) = pf1(desc, "target2MB") { parts.imaging.export(EditDoc.unedited(ref), ExportRequest.JpegTarget(2_000_000)) }
                when (t) {
                    is ExportResult.Encoded -> { if (t.file.bytes > 2_000_000) failures += "$desc target over"; t.file.delete() }
                    is ExportResult.Unreachable -> t.offer?.file?.delete()
                    is ExportResult.Failed -> failures += "$desc target failed"
                }
                if (tp > bound(sourceBytes, ref.size.pixels * 4)) failures += "$desc target peak %.0f MB".format(tp / mb)
                if (!pngDone && ref.size.pixels >= 40_000_000) {
                    pngDone = true
                    val (r, peak) = pf1(desc, "png") { parts.imaging.export(EditDoc.unedited(ref), ExportRequest.Quality(OutputFormat.PNG)) }
                    val e = encodedOrFail(r, "$desc png")
                    TestReport.line("PF1 $desc png bytes=%.1fMB".format(e.file.bytes / mb))
                    if (peak > bound(sourceBytes, ref.size.pixels * 4)) failures += "$desc png peak %.0f MB".format(peak / mb)
                    e.file.delete()
                }
            }
            assertTrue("no photo opened", refs.isNotEmpty())
            val join = gridJoin(refs)
            val (r, peak) = pf1("join3x3 of ${refs.size}", "jpeg92") { parts.imaging.export(EditDoc.unedited(join), ExportRequest.Quality(OutputFormat.JPEG, 92)) }
            val e = encodedOrFail(r, "join")
            assertEquals(join.layout.canvas, SavedFiles.sizeOf(e.file.file))
            e.file.delete()
            val cell = join.doc.cells.maxOf { it.source.size.pixels } // a full cell decode, the worst case
            if (peak > bound(cell * 4, join.layout.canvas.pixels * 4)) failures += "join peak %.0f MB".format(peak / mb)
            if (!pngDone) TestReport.line("PF1 png skipped: no photo of 40 MP or more")
            assertTrue("PF-1: $failures", failures.isEmpty())
        } finally {
            parts.sessions.delete(session)
        }
    }

    @Test
    fun exportCarriesNoMetadataOrGainMap() = runBlocking {
        assumeTrue("OUT-4 phone check: no photoDir", PhonePhotos.available)
        val parts = T04.parts(PassThroughStripper)
        val session: SessionId = parts.sessions.create()
        val failures = ArrayList<String>()
        try {
            for (name in PhonePhotos.names()) {
                val desc = PhonePhotos.describe(name)
                val ref = PhonePhotos.copy(ctx, name).use { photo -> (parts.imaging.open(photo.uri, session) as? OpenResult.Opened)?.ref }
                if (ref == null) { failures += "$desc did not open"; TestReport.line("OUT4 $desc FAIL open"); continue }
                for ((label, doc) in listOf("unedited" to EditDoc.unedited(ref), "edited" to T04.m1Doc(ref))) {
                    val e = encodedOrFail(parts.imaging.export(doc, ExportRequest.Quality(OutputFormat.JPEG, 92)), "$desc $label")
                    val clean = runCatching { CleanCheck.assertClean(e.file.file, expectIcc = true) }
                    TestReport.line("OUT4 $desc ${if (clean.isSuccess) "PASS" else "FAIL"} clean-$label")
                    clean.exceptionOrNull()?.let { failures += "$desc $label: ${it.message?.lines()?.drop(1)?.joinToString(";")?.trim()}" }
                    if (Build.VERSION.SDK_INT >= 34) {
                        val b = android.graphics.BitmapFactory.decodeFile(e.file.file.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 })
                        val gm = b?.hasGainmap() ?: true
                        b?.recycle()
                        TestReport.line("OUT4 $desc ${if (!gm) "PASS" else "FAIL"} no-gainmap-$label")
                        if (gm) failures += "$desc $label: gain map"
                    }
                    e.file.delete()
                }
            }
            assertTrue("OUT-4: $failures", failures.isEmpty())
        } finally {
            parts.sessions.delete(session)
        }
    }
}
