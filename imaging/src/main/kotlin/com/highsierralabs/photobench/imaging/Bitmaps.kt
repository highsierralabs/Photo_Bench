package com.highsierralabs.photobench.imaging

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.contracts.copyInto
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SourceRef
import java.io.File
import java.io.IOException

/** Bitmap helpers shared by the decode, the export and the join (Android only). */
internal object Bitmaps {
    val SRGB: ColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)

    /** The bitmap's colour space when it is RGB, else sRGB. */
    fun rgbSpace(b: Bitmap?): ColorSpace {
        val cs = b?.colorSpace ?: return SRGB
        return if (cs.model == ColorSpace.Model.RGB) cs else SRGB
    }

    /** ARGB_8888 in space, falling back to sRGB when the platform refuses the space for a bitmap. */
    fun create(width: Int, height: Int, hasAlpha: Boolean, space: ColorSpace): Bitmap = try {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888, hasAlpha, space)
    } catch (e: IllegalArgumentException) {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888, hasAlpha, SRGB)
    }

    /** API 34+: drop the gain map at once, or Bitmap.compress writes Ultra HDR (AGENTS.md §3). */
    fun dropGainmap(b: Bitmap) {
        if (Build.VERSION.SDK_INT >= 34 && b.hasGainmap()) b.gainmap = null
    }

    fun storedBounds(file: File): IntSize {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        return IntSize(maxOf(0, o.outWidth), maxOf(0, o.outHeight))
    }

    /**
     * One halving to floor(w/2) x floor(h/2) that maps the whole of src onto the whole of dst (scale dst/src on each axis:
     * exactly 0.5 and each pixel the mean of a 2x2 block for an even side; a hair under 0.5 for an odd one, so the last
     * row or column is not dropped, review R4). src px per dst px is src.width / dst.width; src is recycled unless told not to.
     */
    fun halve(src: Bitmap, recycleSource: Boolean = true): Bitmap {
        val dst = create(maxOf(1, src.width / 2), maxOf(1, src.height / 2), src.hasAlpha(), rgbSpace(src))
        val c = Canvas(dst)
        val m = Matrix().apply { setScale(dst.width.toFloat() / src.width, dst.height.toFloat() / src.height) }
        c.drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        c.setBitmap(null) // detach before the next large allocation (AGENTS.md §3)
        if (recycleSource) src.recycle()
        return dst
    }

    /**
     * Decodes ref's stored file by the reduction chain for scale: the decoder's sample, then exact halvings. Returns the
     * bitmap (gain map dropped, colour space as decoded) and its bitmap-px-to-upright-px map.
     */
    fun decodeReduced(file: File, ref: SourceRef.File, scale: Double, purposeMipMap: Boolean, check: () -> Unit): BitmapPicture {
        val stored = OrientationMatrix.storedSize(ref.orientation, ref.size)
        val plan = ReductionPlan.plan(stored, ref.format, scale)
        val o = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inSampleSize = plan.sampleSize
        }
        check()
        var b = BitmapFactory.decodeFile(file.path, o) ?: throw IOException("the picture could not be decoded")
        dropGainmap(b)
        var fx = if (b.width == ceilDiv(stored.width, plan.sampleSize)) plan.sampleSize.toDouble() else stored.width.toDouble() / b.width
        var fy = if (b.height == ceilDiv(stored.height, plan.sampleSize)) plan.sampleSize.toDouble() else stored.height.toDouble() / b.height
        try {
            repeat(plan.halvings) {
                check()
                if (b.width >= 2 && b.height >= 2) {
                    val w0 = b.width
                    val h0 = b.height
                    b = halve(b)
                    // The real ratio, so bitmapToUpright maps the bitmap's full extent to the picture's (review R4).
                    fx *= w0.toDouble() / b.width
                    fy *= h0.toDouble() / b.height
                }
            }
        } catch (e: Throwable) {
            b.recycle()
            throw e
        }
        if (purposeMipMap) b.setHasMipMap(true)
        val toUpright = Affine.scale(fx, fy) then OrientationMatrix.storedToUpright(ref.orientation, stored)
        return BitmapPicture(ref.size, b, toUpright)
    }

    /** A full decode allocates a full-size bitmap: in the heavy lane. JPEG and HEIF sampled by 2 or more do not. */
    fun needsLane(format: PictureFormat, stored: IntSize, scale: Double): Boolean =
        ReductionPlan.plan(stored, format, scale).sampleSize == 1 && stored.pixels > LANE_FREE_PX

    /** Below this many pixels a decode is small enough to run beside a heavy one (16 MP, 64 MB). */
    const val LANE_FREE_PX: Long = 16_000_000

    private fun ceilDiv(a: Int, b: Int) = (a + b - 1) / b

    val drawPaint: Paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    val scratch: ThreadLocal<Matrix> = ThreadLocal.withInitial { Matrix() }
    val scratch2: ThreadLocal<Matrix> = ThreadLocal.withInitial { Matrix() }
}

/**
 * A decoded picture: [bitmap] and the map from its px to upright source px. draw composes that map with sourceToCanvas and
 * draws once, filtered (the reduction chain's last step), with no allocation after a thread's first call.
 */
internal class BitmapPicture(
    override val sourceSize: IntSize,
    bitmap: Bitmap,
    val bitmapToUpright: Affine,
) : Preview {
    @Volatile private var bmp: Bitmap? = bitmap

    val bitmap: Bitmap? get() = bmp

    val hasAlpha: Boolean get() = bmp?.hasAlpha() ?: false

    val colorSpace: ColorSpace get() = Bitmaps.rgbSpace(bmp)

    override fun draw(canvas: Canvas, sourceToCanvas: Affine) {
        val b = bmp ?: return
        if (b.isRecycled) return
        val m = Bitmaps.scratch.get()!!
        val m2 = Bitmaps.scratch2.get()!!
        bitmapToUpright.copyInto(m)
        sourceToCanvas.copyInto(m2)
        m.postConcat(m2)
        canvas.drawBitmap(b, m, Bitmaps.drawPaint)
    }

    override fun release() {
        val b = bmp
        bmp = null
        b?.recycle()
    }
}
