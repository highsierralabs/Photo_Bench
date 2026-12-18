package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.Seam
import com.highsierralabs.photobench.core.join.bandToOriginal
import com.highsierralabs.photobench.core.join.detectBands
import com.highsierralabs.photobench.core.join.facingEdges
import com.highsierralabs.photobench.core.join.isBlankAxis
import com.highsierralabs.photobench.core.join.refineBand
import com.highsierralabs.photobench.core.join.refineWindow
import com.highsierralabs.photobench.core.join.seams
import com.highsierralabs.photobench.core.join.widenWindow
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.PixelGrid
import com.highsierralabs.photobench.core.model.Pixels
import com.highsierralabs.photobench.core.model.SourceRef
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** A band found on a reduced copy: cell index, edge, its depth there (reduced px), the factor, and the depth in source px. */
internal data class FoundBand(val cell: Int, val edge: Edge, val coarse: Int, val factor: Double, val sourcePx: Int)

/** JN-7 on this screen (plan §5 M4): T03's detection on reduced copies, then refinement on full-resolution strips. Pure but for the loader. */
internal object EmptySpaceFinder {
    /** The cell's upright source rectangle after its trim (the same clamp as core/join's layout: 1 px remains on each axis). */
    fun trimmedRect(cell: JoinCell): IntRect {
        val w = max(1, cell.source.size.width)
        val h = max(1, cell.source.size.height)
        val t = cell.trim
        val l = min(t.left, w - 1)
        val r = min(t.right, w - 1 - l)
        val tp = min(t.top, h - 1)
        val b = min(t.bottom, h - 1 - tp)
        return IntRect(l, tp, w - r, h - b)
    }

    /** The reduction factor of a grid against its source (reduced / original), 1 when unknown. */
    fun factorOf(p: Pixels): Double =
        if (p.sourceSize.width > 0 && p.width > 0) p.width.toDouble() / p.sourceSize.width else 1.0

    /** A source rectangle on the reduced copy, rounded inward (no line that was trimmed away is examined). */
    fun scaled(r: IntRect, f: Double, gridW: Int, gridH: Int): IntRect {
        val l = ceil(r.left * f - 1e-9).toInt().coerceIn(0, gridW)
        val t = ceil(r.top * f - 1e-9).toInt().coerceIn(0, gridH)
        val rr = floor(r.right * f + 1e-9).toInt().coerceIn(l, gridW)
        val b = floor(r.bottom * f + 1e-9).toInt().coerceIn(t, gridH)
        return IntRect(l, t, rr, b)
    }

    /**
     * Every band on a seam-facing edge of every cell whose reduced copy is in grids (by cell id), less the bands wholly outside
     * the part of the picture the cell shows (the layout's src: in fill mode a window of the trimmed source). Such a band is not
     * drawn, and trimming it would only move the fill window (R6); a band partly shown is kept whole.
     */
    fun detect(doc: JoinDoc, layout: JoinLayout, grids: Map<String, Pixels>, tolerance: Int): List<FoundBand> {
        val out = ArrayList<FoundBand>()
        for ((i, c) in doc.cells.withIndex()) {
            val g = grids[c.id] ?: continue
            val f = factorOf(g)
            val edges = facingEdges(doc, layout, i)
            if (edges.isEmpty()) continue
            val region = scaled(trimmedRect(c), f, g.width, g.height)
            val b = detectBands(g, region, edges, tolerance)
            val shown = layout.cells.firstOrNull { it.index == i }?.src
            for ((e, v) in listOf(Edge.LEFT to b.left, Edge.TOP to b.top, Edge.RIGHT to b.right, Edge.BOTTOM to b.bottom)) {
                if (v <= 0 || e !in edges) continue
                val band = FoundBand(i, e, v, f, bandToOriginal(v, f))
                if (shown != null && band.sourceStrip(doc)?.intersect(shown) == null) continue
                out += band
            }
        }
        return out
    }

    /** The seams of the layout with a band on either side. */
    fun seamsWithBands(doc: JoinDoc, layout: JoinLayout, bands: List<FoundBand>): List<Seam> {
        val keys = bands.map { it.cell to it.edge }.toSet()
        return seams(doc, layout).filter { (it.a.cell to it.a.edge) in keys || (it.b.cell to it.b.edge) in keys }
    }

    /**
     * What a person sees, in their words (J-5): "Blank margins found at 2 joins." or "No blank margins found at
     * sensitivity 12." A join is where two pictures meet (the code's seam); the count is of joins with a margin on either side.
     */
    fun summary(doc: JoinDoc, layout: JoinLayout, bands: List<FoundBand>, tolerance: Int): String {
        if (bands.isEmpty()) return "No blank margins found at sensitivity $tolerance."
        val s = seamsWithBands(doc, layout, bands).size
        return "Blank margins found at $s join${if (s == 1) "" else "s"}."
    }

    /** Said once in the panel: what is and is not trimmed. */
    const val SCOPE_NOTE: String = "Only margins between pictures are trimmed, not the outer edges."

    /** The line under the sensitivity slider. */
    fun seamHint(chosen: Boolean): String = if (chosen) "One join chosen." else "Tap a join to trim only that one."

    /**
     * Each band refined to the pixel on strips of the original (T03's refineWindow, widened with widenWindow while the band
     * reaches the strip's end), then T03's blank-axis rule per cell and axis. load reads a full-resolution strip; progress(k, n)
     * is called before each band. Returns cell index -> edge -> band in source px (only bands > 0).
     */
    suspend fun refine(
        doc: JoinDoc,
        bands: List<FoundBand>,
        tolerance: Int,
        load: suspend (SourceRef.File, IntRect) -> PixelGrid,
        progress: (Int, Int) -> Unit = { _, _ -> },
    ): Map<Int, Map<Edge, Int>> {
        val found = HashMap<Int, MutableMap<Edge, Int>>()
        for ((k, band) in bands.withIndex()) {
            progress(k, bands.size)
            val cell = doc.cells.getOrNull(band.cell) ?: continue
            val region = trimmedRect(cell)
            val side = if (band.edge == Edge.LEFT || band.edge == Edge.RIGHT) region.width else region.height
            var window = refineWindow(region, band.edge, band.coarse, band.factor)
            var px: Int
            while (true) {
                val strip = load(cell.source, window)
                val r = refineBand(strip, band.edge, tolerance)
                val depth = if (band.edge == Edge.LEFT || band.edge == Edge.RIGHT) window.width else window.height
                if (r.reachedEnd && depth < side) {
                    window = widenWindow(region, band.edge, window)
                    continue
                }
                px = if (r.reachedEnd) 0 else r.band
                break
            }
            if (px > 0) found.getOrPut(band.cell) { HashMap() }[band.edge] = px
        }
        // A blank axis is left alone, as detectBands does.
        for ((i, edges) in found) {
            val region = trimmedRect(doc.cells[i])
            if (isBlankAxis(region.width, edges[Edge.LEFT] ?: 0, edges[Edge.RIGHT] ?: 0)) {
                edges.remove(Edge.LEFT); edges.remove(Edge.RIGHT)
            }
            if (isBlankAxis(region.height, edges[Edge.TOP] ?: 0, edges[Edge.BOTTOM] ?: 0)) {
                edges.remove(Edge.TOP); edges.remove(Edge.BOTTOM)
            }
        }
        return found.filterValues { it.isNotEmpty() }
    }
}
