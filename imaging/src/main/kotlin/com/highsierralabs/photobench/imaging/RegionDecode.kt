package com.highsierralabs.photobench.imaging

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.os.Build
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.SourceRef
import java.io.File
import java.io.IOException

/** What one region decode read (M11): a test sets [RegionDecodeLog.sink] to assert on it. Names no pixel or metadata. */
internal data class RegionDecodeRecord(
    val key: String,
    val plan: RegionPlan,
    /** Decoded px of the largest strip as the decoder returned it, before halving. */
    val largestStripPx: Long,
    /** Decoded px over every strip. */
    val totalPx: Long,
)

/** A test hook (M11): null in production. */
internal object RegionDecodeLog {
    @Volatile var sink: ((RegionDecodeRecord) -> Unit)? = null

    /** Each region the renderer built, the moment it is built (review 7, finding 11's case). */
    @Volatile var built: ((com.highsierralabs.photobench.contracts.RenderedRegion) -> Unit)? = null
}

/** Thrown when BitmapRegionDecoder cannot open a file (a format the platform's region decoder lacks). */
internal class RegionUnsupported(cause: Throwable) : IOException("the region decoder cannot open this picture", cause)

/**
 * Thrown by renderRegion when the region decoder cannot open the picture and the preview the fallback would load passes
 * [RegionPlanner.FALLBACK_PX] (review 7, finding 10): the caller keeps the picture it already shows.
 */
internal class RegionRefused(cause: Throwable) : IOException("this picture cannot be rendered in detail at this size", cause)

/**
 * Decodes a [RegionPlan] (M11): each strip by BitmapRegionDecoder at the plan's sample, the gain map dropped, halved by
 * [Bitmaps.halve] (the export's own exact 2x2 means) and copied into one reduced bitmap. Only one strip is decoded at a
 * time; the result is a [BitmapPicture] whose map is the export's ([Bitmaps.decodeReduced]'s) for this rectangle, so its
 * filtered draw and its clip to the picture are the export's too.
 */
internal object RegionDecode {
    fun decode(file: File, ref: SourceRef.File, plan: RegionPlan, check: () -> Unit): BitmapPicture {
        check()
        val decoder = try {
            if (Build.VERSION.SDK_INT >= 31) BitmapRegionDecoder.newInstance(file.path)
            else @Suppress("DEPRECATION") BitmapRegionDecoder.newInstance(file.path, false)
        } catch (e: IOException) {
            throw RegionUnsupported(e)
        }
        var out: Bitmap? = null
        var largest = 0L
        var total = 0L
        var decodedW = 0
        var lastDecodedH = 0
        try {
            val n = plan.stripCount
            val unitRows = plan.stripRows / plan.reduction // reduced rows of every strip but the last (exact)
            val copy = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC); isFilterBitmap = false }
            // The last strip first: it is the only one whose reduced height is not exact, so the output can be sized.
            for (k in 0 until n) {
                val i = if (k == 0) n - 1 else k - 1
                check()
                val s = plan.strip(i)
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inSampleSize = plan.sampleSize
                }
                var b = decoder.decodeRegion(Rect(s.left, s.top, s.right, s.bottom), opts)
                    ?: throw IOException("the region could not be decoded")
                try {
                    Bitmaps.dropGainmap(b)
                    val px = b.width.toLong() * b.height
                    largest = maxOf(largest, px)
                    total += px
                    if (i == n - 1) {
                        decodedW = b.width
                        lastDecodedH = b.height
                    }
                    // Every strip is halved, a thin last one too (halve makes ceil sides, so it never empties), so all
                    // strips share one factor of exactly 2 per halving.
                    repeat(plan.halvings) {
                        check()
                        b = Bitmaps.halve(b)
                    }
                    val o = out ?: Bitmaps.create(b.width, (n - 1) * unitRows + b.height, b.hasAlpha(), Bitmaps.rgbSpace(b)).also { out = it }
                    val y = i * unitRows
                    val c = Canvas(o)
                    if (b.width == o.width && (i == n - 1 || b.height == unitRows)) {
                        c.drawBitmap(b, 0f, y.toFloat(), copy)
                    } else {
                        // Not expected (the decoder's sampled size differs from the plan's); keeps the rows in place.
                        val h = if (i == n - 1) o.height - y else unitRows
                        c.drawBitmap(b, null, android.graphics.RectF(0f, y.toFloat(), o.width.toFloat(), (y + h).toFloat()), Bitmaps.drawPaint)
                    }
                    c.setBitmap(null)
                } finally {
                    b.recycle()
                }
            }
        } catch (t: Throwable) {
            out?.recycle()
            throw t
        } finally {
            decoder.recycle()
        }
        val o = out!!
        RegionDecodeLog.sink?.invoke(RegionDecodeRecord(ref.key, plan, largest, total))
        // Stored px per bitmap px, as decodeReduced has it: the decoder's sample when it gave ceil(w / sample), else the
        // real ratio; then exactly 2 per halving.
        val rw = plan.rect.width
        val rh = plan.rect.height
        val lastRows = plan.strip(plan.stripCount - 1).height
        var fx = if (decodedW == ceilDiv(rw, plan.sampleSize)) plan.sampleSize.toDouble() else rw.toDouble() / decodedW
        var fy = if (lastDecodedH == ceilDiv(lastRows, plan.sampleSize)) plan.sampleSize.toDouble()
        else rh.toDouble() / ((plan.stripCount - 1) * (plan.stripRows / plan.sampleSize) + lastDecodedH)
        repeat(plan.halvings) {
            fx *= 2.0
            fy *= 2.0
        }
        val toUpright = Affine.scale(fx, fy) then Affine.translate(plan.rect.left.toDouble(), plan.rect.top.toDouble()) then
            OrientationMatrix.storedToUpright(ref.orientation, plan.stored)
        return BitmapPicture(ref.size, o, toUpright, Resampling.held(plan.reduction))
    }

    private fun ceilDiv(a: Int, b: Int) = (a + b - 1) / b
}
