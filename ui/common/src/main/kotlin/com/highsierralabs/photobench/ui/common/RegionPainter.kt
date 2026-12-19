package com.highsierralabs.photobench.ui.common

import com.highsierralabs.photobench.contracts.RenderedRegion
import com.highsierralabs.photobench.core.model.Affine

/**
 * Draws a [RenderedRegion] in place of the host's base picture where it covers it (ED-10, ED-7; review finding 3): first
 * the region's rectangle is filled with the opaque backdrop the base was drawn on, then the region, both under the same
 * frame-to-canvas map. A translucent pixel is then composited once, over the backdrop, as in the saved file, and not a
 * second time over the base; where the frame has nothing (the region is transparent there) the backdrop shows, as under
 * the base. Use it right after drawing the base and before anything drawn over the picture (a shade, handles), inside the
 * same clip as the base.
 *
 * One instance per host, made once; no allocation per draw. Main thread (or the thread that owns the canvas).
 */
class RegionPainter {
    private val matrix = android.graphics.Matrix()
    private val values = FloatArray(9)
    private val fill = android.graphics.Paint().apply {
        style = android.graphics.Paint.Style.FILL
        isAntiAlias = false
    }

    /**
     * [region] under [frameToCanvas] (the map the base was painted with), filtered when [filter], replacing what is below it
     * with [backdropArgb] (opaque) first. Nothing when [region] is null or released.
     */
    fun draw(canvas: android.graphics.Canvas, region: RenderedRegion?, frameToCanvas: Affine, filter: Boolean, backdropArgb: Int) {
        if (region == null || region.isReleased) return
        // The bitmap's own corners, through the same composition RenderedRegion.draw makes (bitmap px -> frame -> canvas),
        // so the fill covers exactly the pixels the bitmap's quad covers.
        val k = 1.0 / region.scale
        val l = region.frameRect.left
        val t = region.frameRect.top
        val n = frameToCanvas
        values[android.graphics.Matrix.MSCALE_X] = (n.sx * k).toFloat()
        values[android.graphics.Matrix.MSKEW_X] = (n.kx * k).toFloat()
        values[android.graphics.Matrix.MTRANS_X] = (n.sx * l + n.kx * t + n.tx).toFloat()
        values[android.graphics.Matrix.MSKEW_Y] = (n.ky * k).toFloat()
        values[android.graphics.Matrix.MSCALE_Y] = (n.sy * k).toFloat()
        values[android.graphics.Matrix.MTRANS_Y] = (n.ky * l + n.sy * t + n.ty).toFloat()
        values[android.graphics.Matrix.MPERSP_0] = 0f
        values[android.graphics.Matrix.MPERSP_1] = 0f
        values[android.graphics.Matrix.MPERSP_2] = 1f
        matrix.setValues(values)
        fill.color = backdropArgb or OPAQUE
        val saved = canvas.save()
        canvas.concat(matrix)
        canvas.drawRect(0f, 0f, region.size.width.toFloat(), region.size.height.toFloat(), fill)
        canvas.restoreToCount(saved)
        region.draw(canvas, frameToCanvas, filter)
    }

    private companion object {
        const val OPAQUE: Int = 0xFF shl 24
    }
}
