package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.model.CleanBlocker
import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.MetaReport
import com.highsierralabs.photobench.core.model.PictureFormat
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.CancellationException

/**
 * The metadata report and the lossless stripper for JPEG, PNG and WebP (OUT-4, OUT-5). Pure container surgery: the
 * stripper copies container bytes and never decodes a pixel (D-05). Every call reads through one 64 KiB buffer of its
 * own, so a 25 MB photo costs that buffer plus one segment at a time; no shared mutable state, safe from any thread.
 *
 * No exception escapes but [OutOfMemoryError] and [CancellationException]: an [IOException] becomes [MetaFailure.IO],
 * any other runtime exception inside a walk [MetaFailure.MALFORMED].
 */
object Meta {
    private const val BUFFER = 1 shl 16

    /** `PictureFormat.sniff` of the first 32 bytes (the one sniff rule). IO on a read failure. */
    fun sniff(source: ByteSource): MetaResult<PictureFormat> = guard {
        source.open().use { s ->
            val h = ByteArray(32)
            var n = 0
            while (n < h.size) {
                val k = s.read(h, n, h.size - n)
                if (k < 0) break
                n += k
            }
            MetaResult.Ok(PictureFormat.sniff(h.copyOf(n)))
        }
    }

    /**
     * What the picture carries, by kind. HEIF gives Ok with cleanable false and blocker NOT_LOSSLESS (T09 words HEIC
     * from ExifInterface); any other unrecognised file is Failed(UNRECOGNISED). A file that cannot be walked to its end
     * (truncated, malformed, an unsupported feature) gives Ok with cleanable false, its blocker, and the kinds seen
     * before the fault; so does an EXIF block whose orientation cannot be read (MALFORMED).
     */
    fun report(source: ByteSource): MetaResult<MetaReport> = when (val d = detailedReport(source)) {
        is MetaResult.Ok -> MetaResult.Ok(d.value.report)
        is MetaResult.Failed -> d
    }

    /**
     * (v1.1 fixes, M8) [report] with the [KindDetail]s the same walk found: whether CAMERA is the model, the settings, a
     * serial number or a maker note, and whether an XMP packet holds anything. One walk, the same results as [report].
     */
    fun detailedReport(source: ByteSource): MetaResult<DetailedReport> = guard {
        when (val p = pass1(source, headersOnly = false)) {
            is Pass1.Unrecognised -> notJpegPngWebp(p.format)
            is Pass1.Heif -> MetaResult.Ok(DetailedReport(MetaReport(PictureFormat.HEIF, emptySet(), 1, false, 0, false, CleanBlocker.NOT_LOSSLESS), emptySet()))
            is Pass1.Broken -> {
                val f = p.found
                MetaResult.Ok(DetailedReport(MetaReport(f.format, f.kinds.toSet(), f.orientation, f.colourProfile, f.dropped, false, blockerOf(p.error.failure)), f.detailSet()))
            }
            is Pass1.Done -> {
                val f = p.found
                val readable = f.exif != ExifState.UNREADABLE
                MetaResult.Ok(DetailedReport(MetaReport(f.format, f.kinds.toSet(), f.orientation, f.colourProfile, f.dropped, readable, if (readable) null else CleanBlocker.MALFORMED), f.detailSet()))
            }
        }
    }

    /**
     * The EXIF orientation, 1..8 (1 when absent, 0 or above 8). JPEG reads only the segments before the first scan.
     * An EXIF block whose IFD0 cannot be read is Failed(MALFORMED). HEIF and other formats are Failed(UNRECOGNISED).
     */
    fun orientation(source: ByteSource): MetaResult<Int> = guard {
        when (val p = pass1(source, headersOnly = true)) {
            is Pass1.Unrecognised -> notJpegPngWebp(p.format)
            is Pass1.Heif -> MetaResult.Failed(MetaFailure.UNRECOGNISED, "HEIF orientation is not read here")
            is Pass1.Broken -> when (p.found.exif) {
                ExifState.READ -> MetaResult.Ok(p.found.orientation)
                ExifState.UNREADABLE -> MetaResult.Failed(MetaFailure.MALFORMED, "EXIF block unreadable")
                ExifState.NONE -> MetaResult.Failed(p.error.failure, p.error.detail)
            }
            is Pass1.Done -> when (p.found.exif) {
                ExifState.UNREADABLE -> MetaResult.Failed(MetaFailure.MALFORMED, "EXIF block unreadable")
                else -> MetaResult.Ok(p.found.orientation)
            }
        }
    }

    /**
     * Writes to out a copy with the metadata removed and the image data byte for byte the input's. Two passes: pass 1
     * walks the whole input and writes nothing; pass 2 copies. On any Failed but IO and SOURCE_CHANGED nothing was
     * written; on those two the caller discards what was. In [StripMode.EXPORT] the output is never longer than the
     * input. In [StripMode.CLEAN] a picture with orientation 2..8 keeps a minimal block holding that one tag (not in a
     * simple WebP, which has no place for one), and an unreadable EXIF block fails with MALFORMED rather than guess.
     * out is flushed, not closed.
     */
    fun strip(source: ByteSource, out: OutputStream, mode: StripMode): MetaResult<StripSummary> = guard {
        when (val p = pass1(source, headersOnly = false)) {
            is Pass1.Unrecognised -> notJpegPngWebp(p.format)
            is Pass1.Heif -> MetaResult.Failed(MetaFailure.NOT_LOSSLESS, "HEIF cannot be cleaned without re-encoding")
            is Pass1.Broken -> MetaResult.Failed(p.error.failure, p.error.detail)
            is Pass1.Done -> {
                val w = p.walked
                val f = w.found
                if (mode == StripMode.CLEAN && f.exif == ExifState.UNREADABLE) {
                    MetaResult.Failed(MetaFailure.MALFORMED, "EXIF block unreadable: the orientation would be a guess")
                } else {
                    val keep = if (mode == StripMode.CLEAN && f.orientation in 2..8 && w.canKeepOrientation) f.orientation else null
                    val ops = w.plan(keep)
                    source.open().use { s -> execute(Reader(s, ByteArray(BUFFER)), out, ops, w.walkEnd, w.crc) }
                    out.flush()
                    val removed = if (keep != null) f.kinds - MetaKind.ORIENTATION else f.kinds.toSet()
                    MetaResult.Ok(StripSummary(f.format, w.bytesIn, ops.sumOf { it.length }, removed, keep))
                }
            }
        }
    }

    // ------------------------------------------------------------------ internals

    private sealed interface Pass1 {
        class Unrecognised(val format: PictureFormat) : Pass1
        object Heif : Pass1
        class Broken(val found: Found, val error: MetaException) : Pass1
        class Done(val found: Found, val walked: Walked) : Pass1 // walked is a placeholder for headersOnly JPEG
    }

    private fun pass1(source: ByteSource, headersOnly: Boolean): Pass1 = source.open().use { s ->
        val r = Reader(s, ByteArray(BUFFER))
        val format = PictureFormat.sniff(r.head(32))
        when (format) {
            PictureFormat.HEIF -> return Pass1.Heif
            PictureFormat.OTHER -> return Pass1.Unrecognised(format)
            else -> Unit
        }
        val found = Found(format)
        val scratch = ByteArray(BUFFER)
        try {
            val w = when (format) {
                PictureFormat.JPEG -> Jpeg.walk(r, found, scratch, headersOnly)
                PictureFormat.PNG -> Png.walk(r, found, scratch)
                else -> Webp.walk(r, found, scratch)
            }
            Pass1.Done(found, w ?: Walked(found, 0, 0, 0, false) { emptyList() })
        } catch (e: MetaException) {
            Pass1.Broken(found, e)
        }
    }

    private fun notJpegPngWebp(format: PictureFormat): MetaResult.Failed =
        MetaResult.Failed(MetaFailure.UNRECOGNISED, "not a JPEG, PNG, WebP or HEIF file ($format)")

    private fun blockerOf(f: MetaFailure): CleanBlocker = when (f) {
        MetaFailure.TRUNCATED -> CleanBlocker.TRUNCATED
        MetaFailure.UNSUPPORTED_FEATURE -> CleanBlocker.UNSUPPORTED_FEATURE
        MetaFailure.UNRECOGNISED, MetaFailure.NOT_LOSSLESS -> CleanBlocker.NOT_LOSSLESS
        else -> CleanBlocker.MALFORMED
    }

    private inline fun <T> guard(body: () -> MetaResult<T>): MetaResult<T> = try {
        body()
    } catch (e: MetaException) {
        MetaResult.Failed(e.failure, e.detail)
    } catch (e: IOException) {
        MetaResult.Failed(MetaFailure.IO, "io: ${e.javaClass.simpleName}")
    } catch (e: CancellationException) {
        throw e
    } catch (e: RuntimeException) {
        MetaResult.Failed(MetaFailure.MALFORMED, "internal: ${e.javaClass.simpleName}")
    }
}
