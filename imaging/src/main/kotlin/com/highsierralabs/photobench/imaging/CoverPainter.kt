package com.highsierralabs.photobench.imaging

import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import com.highsierralabs.photobench.contracts.copyInto
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverGeometry
import com.highsierralabs.photobench.core.model.EditDoc

/**
 * Draws a document's areas (v1.6, M13, D-43): those with a strength from their tiles, then the Solid ones, each its one
 * outline ([CoverGeometry.sourceOutline], non-zero winding) filled. Any thread that owns the canvas.
 */
internal class CoverPainter {
    /** Source px outlines (x, y, x, y, ...) of the areas last drawn. */
    private val outlines = CoverStore<Cover, DoubleArray>(MAX_OUTLINES, Long.MAX_VALUE) { 0L }
    private val replace = PorterDuffXfermode(PorterDuff.Mode.SRC)

    /**
     * [replacing]: a tile takes the place of what is under it, see-through parts included, so nothing of the picture is left
     * inside the outline; the canvas must then hold the picture alone (a transparent bitmap or a layer). Otherwise it is
     * drawn over, which is the same thing for an opaque tile.
     */
    fun drawGraded(canvas: Canvas, doc: EditDoc, tiles: TileSet, sourceToCanvas: Affine, replacing: Boolean) {
        if (doc.covers.isEmpty()) return
        val covers = CoverGeometry.paintOrder(doc.covers).filter { it.effect is CoverEffect.Graded }
        check(tiles.tiles.size == covers.size) { "${tiles.tiles.size} tiles for ${covers.size} areas" }
        val solids = Solids.of(doc)
        for ((i, cover) in covers.withIndex()) {
            val tile = tiles.tiles[i] ?: continue
            check(tile.cover == cover) { "a tile of another area" }
            check(tile.solids == solids) { "a tile made with other Solid areas" }
            val m = Matrix()
            (tile.toSource then sourceToCanvas).copyInto(m)
            val paint = Paint(if (tile.smooth) Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG else Paint.ANTI_ALIAS_FLAG)
            paint.isFilterBitmap = tile.smooth
            paint.shader = BitmapShader(tile.bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(m) }
            if (replacing) paint.xfermode = replace
            canvas.drawPath(path(cover, sourceToCanvas), paint)
        }
    }

    /**
     * The Solid areas (M13.7): all of them smooth, for the edge on the px outside, then all of them again in whole px, so that a px
     * whose centre is inside any is one's colour exactly, even where two each cover only a part of it. The whole px come last: a
     * smooth draw over px that already hold the colour can move them by a level. Both passes go [reach] canvas px past the outline: 0
     * on the screen; in a file whose picture was drawn resampled, how far beside it a px may hold some of what is hidden ([Resampled]).
     */
    fun drawSolid(canvas: Canvas, doc: EditDoc, sourceToCanvas: Affine, reach: Double) {
        val solids = doc.covers.mapNotNull { c -> (c.effect as? CoverEffect.Solid)?.let { path(c, sourceToCanvas) to it.colour } }
        if (solids.isEmpty()) return
        val fill = Paint()
        val rim = Paint().apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
        }
        for (smooth in listOf(true, false)) {
            // Said outright both times: a bare Paint() is anti-aliased from Android 12 and not before.
            fill.isAntiAlias = smooth
            rim.isAntiAlias = smooth
            rim.strokeWidth = (2 * (if (smooth) reach else reach + WHOLE)).toFloat()
            for ((p, colour) in solids) {
                canvas.drawPath(p, fill.apply { color = colour })
                if (rim.strokeWidth > 0) canvas.drawPath(p, rim.apply { color = colour })
            }
        }
    }

    private fun path(cover: Cover, sourceToCanvas: Affine): Path {
        val o = outlines.get(cover) ?: CoverGeometry.sourceOutline(cover).let { points ->
            DoubleArray(points.size * 2) { if (it % 2 == 0) points[it / 2].x else points[it / 2].y }
        }.also {
            outlines.put(cover, it)
            outlines.trim(emptySet())
        }
        val p = Path() // fill type WINDING, CoverGeometry's rule
        for (i in o.indices step 2) {
            val x = sourceToCanvas.mapX(o[i], o[i + 1]).toFloat()
            val y = sourceToCanvas.mapY(o[i], o[i + 1]).toFloat()
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        return p
    }

    private companion object {
        const val MAX_OUTLINES = 64

        /** Canvas px: a px whose centre is this near the outline counts as inside; the canvas rounds an outline by about a quarter of it. */
        const val WHOLE = 1.0 / 16
    }
}
