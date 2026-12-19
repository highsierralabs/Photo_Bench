package com.highsierralabs.photobench.contracts

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Where a region's bitmap sits in its frame (ED-10, ED-11): [size] in bitmap px, [scale] bitmap px per frame unit, and
 * [frameRect], the frame rectangle the bitmap covers. Bitmap pixel (0, 0)'s top-left corner is frame point
 * (frameRect.left, frameRect.top), and frameRect.width * scale == size.width (likewise the height) up to a double's
 * rounding. Made by [RenderedRegion.layout], which every implementation uses so they agree to the pixel.
 */
data class RegionLayout(val size: IntSize, val scale: Double, val frameRect: RectD) {
    /** frame units -> bitmap px: translate(-left, -top) then scale(scale). */
    val frameToBitmap: Affine get() = Affine.translate(-frameRect.left, -frameRect.top) then Affine.scale(scale)

    /** bitmap px -> frame units. */
    val bitmapToFrame: Affine get() = Affine.scale(1.0 / scale) then Affine.translate(frameRect.left, frameRect.top)
}

/**
 * A rectangle of a document's frame rendered into a bitmap by [Imaging.renderRegion]: the caller draws it over its own
 * picture with [draw] and must [release] it when it is replaced or no longer shown. [frame], [frameRect] and [scale] say
 * what it covers (a [RegionLayout]); where the frame has nothing (outside the output rectangle in OUTPUT, outside the
 * turned picture in TURNED) the bitmap is transparent.
 *
 * @param bitmap ARGB_8888, of [RegionLayout.size]; owned by this object from now on.
 */
class RenderedRegion(bitmap: android.graphics.Bitmap, val frame: ToolFrame, val frameRect: RectD, val scale: Double) {
    private var bmp: android.graphics.Bitmap? = bitmap

    /** The pixels; recycled after [release] (do not keep a reference past it). */
    val bitmap: android.graphics.Bitmap = bitmap

    val size: IntSize = IntSize(bitmap.width, bitmap.height)

    init {
        require(scale.isFinite() && scale > 0.0) { "scale must be finite and > 0, got $scale" }
        require(!frameRect.isEmpty) { "frameRect must not be empty, got $frameRect" }
        val ew = frameRect.width * scale
        val eh = frameRect.height * scale
        require(kotlin.math.abs(ew - size.width) <= 1e-6 * max(1.0, ew) && kotlin.math.abs(eh - size.height) <= 1e-6 * max(1.0, eh)) {
            "a $size bitmap does not cover $frameRect at scale $scale"
        }
    }

    /** The layout this region was rendered for. */
    val layout: RegionLayout = RegionLayout(size, scale, frameRect)

    /** frame units -> bitmap px. */
    val frameToBitmap: Affine = layout.frameToBitmap

    /** bitmap px -> frame units. */
    val bitmapToFrame: Affine = layout.bitmapToFrame

    private val matrix = android.graphics.Matrix()
    private val values = FloatArray(9)   // draw's scratch; only used under the lock
    private val filtered = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    private val unfiltered = android.graphics.Paint().apply { isFilterBitmap = false; isAntiAlias = false }

    val isReleased: Boolean get() = synchronized(this) { bmp == null }

    /**
     * Draws the bitmap where its frame rectangle lands under [frameToCanvas] (the same frame-to-canvas map the caller gives
     * [Imaging.paint]), so it lies exactly over the painted picture. [filter] false samples the nearest pixel: past actual
     * size the saved picture's pixels show as squares (ED-10). Any thread that owns the canvas; no allocation per call; a
     * draw after [release] draws nothing.
     */
    fun draw(canvas: android.graphics.Canvas, frameToCanvas: Affine, filter: Boolean) {
        synchronized(this) {
            val b = bmp ?: return
            // (bitmapToFrame then frameToCanvas), composed in doubles into the scratch array: no Affine is built per call.
            val p = bitmapToFrame
            val q = frameToCanvas
            val v = values
            v[android.graphics.Matrix.MSCALE_X] = (q.sx * p.sx + q.kx * p.ky).toFloat()
            v[android.graphics.Matrix.MSKEW_X] = (q.sx * p.kx + q.kx * p.sy).toFloat()
            v[android.graphics.Matrix.MTRANS_X] = (q.sx * p.tx + q.kx * p.ty + q.tx).toFloat()
            v[android.graphics.Matrix.MSKEW_Y] = (q.ky * p.sx + q.sy * p.ky).toFloat()
            v[android.graphics.Matrix.MSCALE_Y] = (q.ky * p.kx + q.sy * p.sy).toFloat()
            v[android.graphics.Matrix.MTRANS_Y] = (q.ky * p.tx + q.sy * p.ty + q.ty).toFloat()
            v[android.graphics.Matrix.MPERSP_0] = 0f
            v[android.graphics.Matrix.MPERSP_1] = 0f
            v[android.graphics.Matrix.MPERSP_2] = 1f
            matrix.setValues(v)
            canvas.drawBitmap(b, matrix, if (filter) filtered else unfiltered)
        }
    }

    /** Frees the bitmap. Any thread, more than once is harmless. */
    fun release() {
        val b = synchronized(this) { bmp.also { bmp = null } } ?: return
        b.recycle()
    }

    override fun toString(): String = "RenderedRegion($frame, $frameRect, scale=$scale, $size${if (isReleased) ", released" else ""})"

    companion object {
        /**
         * The longest side a region's bitmap may have, in px (4096: 64 MiB at ARGB_8888, under every GPU's texture limit).
         * A request that would exceed it is rendered at a lower scale (the result's [scale] says which). A screen-sized
         * request (a phone's 1080 x 2400, a tablet's 2560 x 1600) never meets it.
         */
        const val MAX_SIDE: Int = 4096

        /**
         * The bitmap a request needs: sides ceil(frameRect side * scale), at least 1 (a part pixel counts as one, so the
         * bitmap covers at least the request, from its top-left corner); the scale lowered, never raised, until both sides
         * are at most [MAX_SIDE]. Requires a finite, non-empty [frameRect] and a finite [scale] > 0.
         */
        fun layout(frameRect: RectD, scale: Double): RegionLayout {
            require(frameRect.left.isFinite() && frameRect.top.isFinite() && frameRect.right.isFinite() && frameRect.bottom.isFinite()) {
                "frameRect must be finite, got $frameRect"
            }
            require(!frameRect.isEmpty) { "frameRect must not be empty, got $frameRect" }
            require(scale.isFinite() && scale > 0.0) { "scale must be finite and > 0, got $scale" }
            var s = min(scale, MAX_SIDE / max(frameRect.width, frameRect.height))
            var size = sizeAt(frameRect, s)
            while (size.width > MAX_SIDE || size.height > MAX_SIDE) {
                s *= 0.999
                size = sizeAt(frameRect, s)
            }
            val covered = RectD(frameRect.left, frameRect.top, frameRect.left + size.width / s, frameRect.top + size.height / s)
            return RegionLayout(size, s, covered)
        }

        private fun sizeAt(r: RectD, s: Double): IntSize = IntSize(side(r.width * s), side(r.height * s))

        // 1e-6 so a side that is whole up to a double's rounding (299.99999999 for 300) is not rounded up a pixel.
        private fun side(v: Double): Int = max(1, ceil(v - 1e-6).toInt())
    }
}

/**
 * [Imaging.renderRegion]'s default body, public so a fake or a test can name it: the region's [RenderedRegion.layout],
 * then [Imaging.loadPreview] at the long side the scale needs (capped at the source's own), then a fresh bitmap painted
 * through this instance's own [Imaging.paint] under the layout's frame-to-bitmap map, on [Dispatchers.Default]; the
 * preview is released. A caller cancelled after the region was finished and before it resumed gets the cancellation and
 * the region is released here, never dropped unreleased. Its pixels are right (the same painter), but its memory is **not** bounded as
 * [Imaging.renderRegion] promises: it decodes the whole source at the needed sample. The real implementation (T04's
 * AndroidImaging) overrides it with region decodes; it exists so implementations written before version 1.2 compile
 * unchanged, and fakes may keep it.
 */
suspend fun Imaging.renderRegionByPainting(doc: EditDoc, frame: ToolFrame, frameRect: RectD, scale: Double): RenderedRegion {
    val layout = RenderedRegion.layout(frameRect, scale)
    val sourceToFrame = if (frame == ToolFrame.OUTPUT) doc.sourceToOutput() else doc.geometry.sourceToTurned(doc.sourceSize)
    val sourceLong = doc.sourceSize.longSide
    val needed = ceil(sourceLong * sourceToFrame.meanScale * layout.scale - 1e-6)
    val longSide = if (needed.isFinite()) needed.toInt().coerceIn(1, max(1, sourceLong)) else max(1, sourceLong)
    val preview = loadPreview(doc.source, longSide)
    // Set inside the block the moment the region exists, cleared when the caller has it. withContext drops its result when
    // the caller is cancelled after the block finished and before the caller resumed; whatever is still here then is ours.
    var undelivered: RenderedRegion? = null
    try {
        val region = withContext(Dispatchers.Default) {
            val bitmap = android.graphics.Bitmap.createBitmap(layout.size.width, layout.size.height, android.graphics.Bitmap.Config.ARGB_8888)
            try {
                val canvas = android.graphics.Canvas(bitmap)
                paint(canvas, doc, preview, frame, layout.frameToBitmap)
                canvas.setBitmap(null)
                ensureActive()
                RenderedRegion(bitmap, frame, layout.frameRect, layout.scale).also { undelivered = it }
            } catch (t: Throwable) {
                bitmap.recycle()
                throw t
            }
        }
        undelivered = null
        return region
    } catch (t: Throwable) {
        undelivered?.release()
        throw t
    } finally {
        preview.release()
    }
}
