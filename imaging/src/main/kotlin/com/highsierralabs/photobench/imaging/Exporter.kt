package com.highsierralabs.photobench.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import com.highsierralabs.photobench.contracts.EncodedFile
import com.highsierralabs.photobench.contracts.ExportPhase
import com.highsierralabs.photobench.contracts.ExportProgress
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.PreparedPicture
import com.highsierralabs.photobench.contracts.Purpose
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.MetadataStripper
import com.highsierralabs.photobench.core.model.StripPolicy
import com.highsierralabs.photobench.core.model.StripResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The full-resolution export (M1, M4, M6). Under the heavy lane: the source prepared for the output's scale, one output
 * bitmap in the source's colour space (JPEG flattened on white), drawn by the same painter as the screen, the canvas
 * detached and the source released before any encode; each encode written to a file in the export cache (never a growing
 * array, D-27), then the stripper as the last step (D-05); the size compared with a target is the stripped file's and that
 * very file is the result (D-06). Every unstripped or partial file is deleted.
 */
internal class Exporter(private val imaging: AndroidImaging, private val stripper: MetadataStripper, private val dir: File) {

    private class StripRefused(message: String) : Exception(message)

    suspend fun export(doc: EditDoc, request: ExportRequest, onProgress: (ExportProgress) -> Unit): ExportResult =
        withContext(Dispatchers.Default) { HeavyLane.run { exportLocked(doc, request, onProgress) } }

    private suspend fun exportLocked(doc: EditDoc, request: ExportRequest, onProgress: (ExportProgress) -> Unit): ExportResult {
        val job = coroutineContext[Job]
        val format = when (request) {
            is ExportRequest.Quality -> request.format
            is ExportRequest.JpegTarget -> OutputFormat.JPEG
            is ExportRequest.PngTarget -> OutputFormat.PNG
        }
        val plan = imaging.plan(doc)
        val size = plan.size
        val base = doc.outputPixelSize()
        val capScale = Affine.scale(size.width.toDouble() / base.width, size.height.toDouble() / base.height)
        val sourceScale = ReductionPlan.axisScale(doc.sourceToOutput() then capScale)
        var picture: PreparedPicture? = null
        var out: Bitmap? = null
        try {
            dir.mkdirs()
            onProgress(ExportProgress(ExportPhase.DECODING, 0f))
            // The areas' tiles before the full-size decode: what they may decode is released by then (PF-1).
            val tiles = imaging.ensureTiles(doc)
            val pic = imaging.sourceOf(doc.source).prepare(sourceScale, Purpose.EXPORT)
            picture = pic
            coroutineContext.ensureActive()
            val ep = pic as? ExportablePicture
            val alpha = format == OutputFormat.PNG && ((ep?.hasAlpha ?: true) || imaging.leavesBlank(doc))
            onProgress(ExportProgress(ExportPhase.DRAWING, 0f))
            // A see-through tile replaces the picture under it, so a JPEG then gets its white after the painting, not before.
            val whiteLast = format == OutputFormat.JPEG && !tiles.allOpaque
            val o = Bitmaps.create(size.width, size.height, alpha || whiteLast, ep?.colorSpace ?: Bitmaps.SRGB)
            out = o
            if (format == OutputFormat.JPEG && !whiteLast) o.eraseColor(Color.WHITE) else o.eraseColor(Color.TRANSPARENT)
            val canvas = Canvas(o)
            imaging.paintDoc(canvas, doc, pic, tiles, ToolFrame.OUTPUT, capScale, transparentCanvas = true, forFile = true)
            if (whiteLast) canvas.drawColor(Color.WHITE, PorterDuff.Mode.DST_OVER)
            if (whiteLast) o.setHasAlpha(false)
            canvas.setBitmap(null) // detach, so the source's memory goes now (AGENTS.md §3)
            pic.release()
            picture = null
            coroutineContext.ensureActive()
            onProgress(ExportProgress(ExportPhase.DRAWING, 1f))
            return when (request) {
                is ExportRequest.Quality -> {
                    val q = if (format == OutputFormat.JPEG) request.quality.coerceIn(1, 100) else null
                    val estimate = if (format == OutputFormat.PNG) pngBandEstimate(o, job) else 0L
                    ExportResult.Encoded(encodeStripped(o, format, q, size, job, onProgress, estimate))
                }
                is ExportRequest.JpegTarget -> jpegTarget(o, size, request.maxBytes, job, onProgress)
                is ExportRequest.PngTarget -> pngTarget(o, size, request.maxBytes, job, onProgress)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: OutOfMemoryError) {
            return ExportResult.Failed("There is not enough memory to save this picture at this size.")
        } catch (e: StripRefused) {
            return ExportResult.Failed(e.message ?: "The metadata stripper refused the encoded file.")
        } catch (e: IOException) {
            coroutineContext.ensureActive()
            return ExportResult.Failed("The picture could not be written (${e.javaClass.simpleName}).")
        } finally {
            picture?.release()
            out?.recycle()
        }
    }

    // ------------------------------------------------------------------ encoding

    private val counter = AtomicLong()

    private fun newFile(tag: String, format: OutputFormat): File =
        File(dir, "pb-$tag-${System.nanoTime()}-${counter.incrementAndGet()}.${format.extension}")

    /** Throws IOException on the next write once the job is cancelled, so a long PNG encode stops; counts bytes. */
    private class GuardedStream(out: OutputStream, private val job: Job?, private val onBytes: ((Long) -> Unit)?) : OutputStream() {
        private val inner = BufferedOutputStream(out, 1 shl 16)
        var count: Long = 0
            private set

        private fun guard() {
            if (job != null && !job.isActive) throw IOException("cancelled")
        }

        override fun write(b: Int) {
            guard(); inner.write(b); count++; onBytes?.invoke(count)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            guard(); inner.write(b, off, len); count += len; onBytes?.invoke(count)
        }

        override fun flush() = inner.flush()
        override fun close() = inner.close()
    }

    private fun compressFormat(f: OutputFormat) = if (f == OutputFormat.JPEG) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG

    /** Encodes into a file; cancellation deletes it and throws CancellationException. */
    private fun encodeTo(b: Bitmap, format: OutputFormat, quality: Int?, file: File, job: Job?, onBytes: ((Long) -> Unit)?) {
        var ok = false
        try {
            GuardedStream(FileOutputStream(file), job, onBytes).use { s ->
                ok = b.compress(compressFormat(format), quality ?: 100, s)
            }
        } catch (e: IOException) {
            ok = false
        } finally {
            if (!ok) file.delete()
        }
        job?.ensureActive()
        if (!ok) throw IOException("the encoder failed")
    }

    /** Encode, strip (the last step, D-05), delete the unstripped file. The result's bytes are the stripped file's. */
    private fun encodeStripped(
        b: Bitmap, format: OutputFormat, quality: Int?, size: IntSize, job: Job?, onProgress: ((ExportProgress) -> Unit)?,
        pngEstimate: Long = 0,
    ): EncodedFile {
        val enc = newFile("enc", format)
        val stripped = newFile("out", format)
        try {
            onProgress?.invoke(ExportProgress(ExportPhase.ENCODING, 0f))
            val onBytes: ((Long) -> Unit)? = if (onProgress != null && format == OutputFormat.PNG && pngEstimate > 0) {
                var last = -1f
                { n ->
                    val f = PngProgressEstimate.fraction(n, pngEstimate, false)
                    if (f - last >= 0.01f) { last = f; onProgress(ExportProgress(ExportPhase.ENCODING, f)) }
                }
            } else null
            encodeTo(b, format, quality, enc, job, onBytes)
            onProgress?.invoke(ExportProgress(ExportPhase.ENCODING, 1f))
            onProgress?.invoke(ExportProgress(ExportPhase.WRITING, 0f))
            val r = stripper.strip(enc, stripped, StripPolicy.EXPORT)
            if (r is StripResult.Refused) {
                stripped.delete()
                throw StripRefused("The metadata stripper refused the encoded file (${r.blocker}).")
            }
            job?.ensureActive()
            onProgress?.invoke(ExportProgress(ExportPhase.WRITING, 1f))
            return EncodedFile(stripped, format, size, quality)
        } catch (e: Throwable) {
            stripped.delete()
            throw e
        } finally {
            enc.delete()
        }
    }

    /** A PNG encode of one sixteenth of the rows (copied into a small bitmap) times sixteen. */
    private fun pngBandEstimate(b: Bitmap, job: Job?): Long {
        val bandH = max(1, b.height / PngProgressEstimate.BANDS)
        val band = Bitmap.createBitmap(b, 0, (b.height - bandH) / 2, b.width, bandH)
        try {
            val counter = CountingSink(job)
            if (!band.compress(Bitmap.CompressFormat.PNG, 100, counter)) job?.ensureActive()
            job?.ensureActive()
            return PngProgressEstimate.total(counter.count)
        } finally {
            band.recycle()
        }
    }

    private class CountingSink(private val job: Job?) : OutputStream() {
        var count = 0L
        override fun write(b: Int) { if (job != null && !job.isActive) throw IOException("cancelled"); count++ }
        override fun write(b: ByteArray, off: Int, len: Int) { if (job != null && !job.isActive) throw IOException("cancelled"); count += len }
    }

    /** out reduced by the chain (halvings, one filtered step) to the long side l; the caller recycles it. */
    private fun scaled(o: Bitmap, l: Int, job: Job?): Bitmap {
        val k = l.toDouble() / max(o.width, o.height)
        val w = max(1, (o.width * k).roundToInt())
        val h = max(1, (o.height * k).roundToInt())
        var cur = o
        var f = 1.0 // o px per cur px: exactly 2 per halving (an odd side's last cur px reaches past o, see Bitmaps.halve)
        try {
            while (cur.width / 2 >= w && cur.height / 2 >= h) {
                job?.ensureActive()
                cur = Bitmaps.halve(cur, recycleSource = cur !== o)
                f *= 2.0
            }
            val dst = Bitmaps.create(w, h, o.hasAlpha(), Bitmaps.rgbSpace(o))
            val c = Canvas(dst)
            // o onto dst exactly (o.width -> w); the sliver past o lands past dst's edge, outside the bitmap.
            val m = Matrix().apply { setScale((f * w / o.width).toFloat(), (f * h / o.height).toFloat()) }
            c.drawBitmap(cur, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            c.setBitmap(null)
            return dst
        } finally {
            if (cur !== o) cur.recycle()
        }
    }

    // ------------------------------------------------------------------ the size searches (M6)

    private suspend fun jpegTarget(o: Bitmap, size: IntSize, target: Long, job: Job?, onProgress: (ExportProgress) -> Unit): ExportResult {
        val r = SizeSearch.run(
            target = target,
            measure = { q -> encodeStripped(o, OutputFormat.JPEG, q, size, job, null).let { Measured(it.bytes, it) } },
            discard = { it.delete() },
            onStep = { step, of, q, bytes -> onProgress(ExportProgress(ExportPhase.SEARCHING, step.toFloat() / of, step, of, q, bytes)) },
        )
        return when (r) {
            is SizeSearch.Result.Fit -> ExportResult.Encoded(r.measured.encode)
            is SizeSearch.Result.Unreachable -> {
                val q = Limits.DOWNSCALE_OFFER_QUALITY
                val at80 = r.measuredAt[q] ?: encodeStripped(o, OutputFormat.JPEG, q, size, job, null).let { f -> f.bytes.also { f.delete() } }
                val fit = ScaleSearch.run(
                    fullLong = size.longSide,
                    target = target,
                    bytesAtFull = at80,
                    measure = { l ->
                        val s = scaled(o, l, job)
                        try {
                            encodeStripped(s, OutputFormat.JPEG, q, IntSize(s.width, s.height), job, null).let { Measured(it.bytes, it) }
                        } finally {
                            s.recycle()
                        }
                    },
                    discard = { it.delete() },
                    maxRenders = 6,
                    onStep = { step, of, _, bytes -> onProgress(ExportProgress(ExportPhase.SEARCHING, step.toFloat() / of, step, of, q, bytes)) },
                )
                ExportResult.Unreachable(r.floorBytes, fit?.let { ExportResult.Encoded(it.measured.encode) })
            }
        }
    }

    private suspend fun pngTarget(o: Bitmap, size: IntSize, target: Long, job: Job?, onProgress: (ExportProgress) -> Unit): ExportResult {
        val estimate = pngBandEstimate(o, job)
        var bytesFull = estimate
        var smallest = Long.MAX_VALUE
        var tried = 0
        if (PngProgressEstimate.tryFullSize(estimate, target)) {
            tried = 1
            val f = encodeStripped(o, OutputFormat.PNG, null, size, job, onProgress, estimate)
            if (f.bytes <= target) return ExportResult.Encoded(f)
            bytesFull = f.bytes
            smallest = f.bytes
            f.delete()
        }
        val fit = ScaleSearch.run(
            fullLong = size.longSide,
            target = target,
            bytesAtFull = bytesFull,
            measure = { l ->
                val s = scaled(o, l, job)
                try {
                    encodeStripped(s, OutputFormat.PNG, null, IntSize(s.width, s.height), job, null).let {
                        smallest = minOf(smallest, it.bytes)
                        Measured(it.bytes, it)
                    }
                } finally {
                    s.recycle()
                }
            },
            discard = { it.delete() },
            maxRenders = 5 - tried,
            onStep = { step, of, _, bytes -> onProgress(ExportProgress(ExportPhase.SEARCHING, step.toFloat() / of, step, of, null, bytes)) },
        )
        if (fit != null) return ExportResult.Encoded(fit.measured.encode)
        return ExportResult.Unreachable(if (smallest == Long.MAX_VALUE) estimate else smallest, null)
    }
}
