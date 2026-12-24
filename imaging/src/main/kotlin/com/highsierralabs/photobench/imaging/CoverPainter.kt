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
 * outline ([CoverGeometry.sourceOutline], non-zero winding) filled with anti-aliasing. Any thread that owns the canvas.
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
     * Each Solid filled smooth. [forFile] (M13.7): then all of them again in whole px, so that in a saved file a px whose centre is
     * inside one holds its colour and nothing of the picture, even where two Solids each cover only a part of the px. (Inside by more
     * than about 0.02 px: the canvas rounds an outline by as much.) Not on the screen: seen from afar, two Solids a little apart would
     * close up there, and look to cover what the file leaves in sight.
     */
    fun drawSolid(canvas: Canvas, doc: EditDoc, sourceToCanvas: Affine, forFile: Boolean) {
        for (smooth in if (forFile) listOf(true, false) else listOf(true)) {
            for (cover in doc.covers) {
                val solid = cover.effect as? CoverEffect.Solid ?: continue
                val paint = Paint().apply {
                    isAntiAlias = smooth // said outright: a bare Paint() is anti-aliased from Android 12 and not before
                    color = solid.colour
                }
                canvas.drawPath(path(cover, sourceToCanvas), paint)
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
    }
}
