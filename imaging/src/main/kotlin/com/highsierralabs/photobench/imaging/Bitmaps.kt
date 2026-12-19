package com.highsierralabs.photobench.imaging

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Path
import android.graphics.Shader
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
import com.highsierralabs.photobench.core.model.RectD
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

    /** The colour space a decode of file gives (a bounds decode), when it is RGB, else sRGB. */
    fun storedColorSpace(file: File): ColorSpace {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        return o.outColorSpace?.takeIf { it.model == ColorSpace.Model.RGB } ?: SRGB
    }

    fun storedBounds(file: File): IntSize {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        return IntSize(maxOf(0, o.outWidth), maxOf(0, o.outHeight))
    }

    /**
     * One exact halving to ceil(w/2) x ceil(h/2): each dst pixel is the mean of its 2x2 src block, sampled bilinearly at
     * scale exactly 0.5 (the sample point is the corner the four pixels share); where a block reaches past an odd side, the
     * shader's CLAMP repeats the edge pixel. So 2 src px per dst px on both axes, always: the dst covers 2 * ceil(w/2) src
     * px, of which the picture is the first w (review R4, reserve repair; [BitmapPicture] clips the sliver). src is
     * recycled unless told not to.
     */
    fun halve(src: Bitmap, recycleSource: Boolean = true): Bitmap {
        val dw = (src.width + 1) / 2
        val dh = (src.height + 1) / 2
        val dst = create(dw, dh, src.hasAlpha(), rgbSpace(src))
        val c = Canvas(dst)
        val shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setLocalMatrix(Matrix().apply { setScale(0.5f, 0.5f) })
        val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
        c.drawRect(0f, 0f, dw.toFloat(), dh.toFloat(), p)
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
                    b = halve(b)
                    // Exactly 2 per halving: an odd side's last bitmap px reaches one px past the picture, holding the
                    // repeated edge; BitmapPicture.draw clips it (review R4, reserve repair).
                    fx *= 2.0
                    fy *= 2.0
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

    /**
     * The picture's own rectangle in upright source px, when the bitmap reaches past it (an odd side halved, a JPEG side
     * not a multiple of its sample): draw clips to it so the repeated-edge sliver never shows. Null when the bitmap maps
     * exactly onto the picture. Built once, so draw still allocates nothing.
     */
    private val pictureClip: Path? = run {
        val e = bitmapToUpright.mapRect(RectD(0.0, 0.0, bitmap.width.toDouble(), bitmap.height.toDouble()))
        val w = sourceSize.width.toDouble()
        val h = sourceSize.height.toDouble()
        val eps = 1e-6
        if (e.left >= -eps && e.top >= -eps && e.right <= w + eps && e.bottom <= h + eps) null
        else Path().apply { addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW) }
    }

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
        val clip = pictureClip
        if (clip == null) {
            m.postConcat(m2)
            canvas.drawBitmap(b, m, Bitmaps.drawPaint)
            return
        }
        val saved = canvas.save()
        canvas.concat(m2)
        canvas.clipPath(clip)
        canvas.drawBitmap(b, m, Bitmaps.drawPaint)
        canvas.restoreToCount(saved)
    }

    override fun release() {
        val b = bmp
        bmp = null
        b?.recycle()
    }
}
