package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.PixelGrid
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToLong

// Empty-space detection (JN-7, plans/T03-join-layout.md §2.1 and M5). A line parallel to an edge is empty when at least
// `fraction` of its pixels are within `tolerance` of the edge colour (every channel of A, R, G, B; two fully transparent
// pixels always match). The edge colour is the per-channel median of the outermost line. A band is the run of empty
// lines from the edge inward.

/** Bands to trim on each edge, in the grid's pixels; uniformX/Y: that axis is blank and was left alone. */
data class Bands(val left: Int, val top: Int, val right: Int, val bottom: Int, val uniformX: Boolean, val uniformY: Boolean)

/** A band found in a strip; reachedEnd: every line of the strip was empty. */
data class Refined(val band: Int, val reachedEnd: Boolean)

/**
 * Bands to trim inside [region] (grid pixels, clamped to the grid), examining only [edges]. Reads lines from each edge
 * inward and stops at the first non-empty one. If an axis has no non-empty line, or its two bands would leave less than
 * max(1, 1% of the side), both bands on it are 0 and uniformX/Y is true (a blank picture is not trimmed away).
 */
fun detectBands(
    grid: PixelGrid,
    region: IntRect,
    edges: Set<Edge>,
    tolerance: Int = Limits.EMPTY_TOLERANCE,
    fraction: Double = Limits.EMPTY_FRACTION,
): Bands {
    val r = IntRect(
        region.left.coerceIn(0, grid.width), region.top.coerceIn(0, grid.height),
        region.right.coerceIn(0, grid.width), region.bottom.coerceIn(0, grid.height),
    )
    if (r.isEmpty) return Bands(0, 0, 0, 0, uniformX = false, uniformY = false)
    val scanner = LineScanner(grid, r, tolerance, fraction)
    val l = if (Edge.LEFT in edges) scanner.band(Edge.LEFT, r.width) else 0
    val rt = if (Edge.RIGHT in edges) scanner.band(Edge.RIGHT, r.width) else 0
    val t = if (Edge.TOP in edges) scanner.band(Edge.TOP, r.height) else 0
    val b = if (Edge.BOTTOM in edges) scanner.band(Edge.BOTTOM, r.height) else 0
    val blankX = (Edge.LEFT in edges || Edge.RIGHT in edges) && isBlankAxis(r.width, l, rt)
    val blankY = (Edge.TOP in edges || Edge.BOTTOM in edges) && isBlankAxis(r.height, t, b)
    return Bands(
        left = if (blankX) 0 else l,
        top = if (blankY) 0 else t,
        right = if (blankX) 0 else rt,
        bottom = if (blankY) 0 else b,
        uniformX = blankX,
        uniformY = blankY,
    )
}

/**
 * [detectBands]' blank-axis rule, for bands found another way (refined on strips): true when the two bands on one axis
 * of a region [side] px long would leave less than max(1, 1% of the side). Then neither is trimmed. Pass 0 for an edge
 * not examined.
 */
fun isBlankAxis(side: Int, nearBand: Int, farBand: Int): Boolean = side - nearBand - farBand < max(1, side / 100)

/** The coarse band on a reduced copy (factor f = reduced / original on that axis) shown as original pixels. */
fun bandToOriginal(coarseBand: Int, factor: Double): Int {
    val f = safeFactor(factor)
    val v = max(0, coarseBand) / f
    return if (v >= Int.MAX_VALUE) Int.MAX_VALUE else v.roundToLong().toInt()
}

/**
 * The strip of the original to decode to refine one edge (original pixels): from the region's edge inward, depth
 * min(side, ceil((coarseBand + 2) / f) + 1), the region's full length along the edge. The depth covers the coarse band's
 * uncertainty (one reduced pixel mixes 1 / f original lines, and a reduced copy may be misaligned with the far edge by
 * up to one reduced pixel) and the first non-empty line beyond it. Lines nearer the edge are re-read too: a hairline
 * averaged away in the reduced copy is content in the original.
 */
fun refineWindow(region: IntRect, edge: Edge, coarseBand: Int, factor: Double): IntRect {
    val f = safeFactor(factor)
    val side = sideOf(region, edge)
    val want = ceil((max(0, coarseBand).toDouble() + 2.0) / f - 1e-9) + 1.0
    val depth = if (want >= side) side else max(1, want.toInt()).coerceAtMost(side)
    return strip(region, edge, depth)
}

/** The same strip with its depth doubled, capped at the region. */
fun widenWindow(region: IntRect, edge: Edge, window: IntRect): IntRect {
    val side = sideOf(region, edge)
    val depth = when (edge) {
        Edge.LEFT, Edge.RIGHT -> window.width
        Edge.TOP, Edge.BOTTOM -> window.height
    }
    val next = if (depth >= side / 2) side else max(1, depth * 2)
    return strip(region, edge, next)
}

/**
 * The exact band inside a decoded strip whose outer side is the region's [edge] (column 0 for LEFT, the last column for
 * RIGHT, row 0 for TOP, the last row for BOTTOM), with the reference colour from the strip's outermost line. If
 * reachedEnd and the window is shorter than the region, the caller widens and calls again; if the window already spans
 * the region, the axis is blank and the band is 0.
 */
fun refineBand(
    strip: PixelGrid,
    edge: Edge,
    tolerance: Int = Limits.EMPTY_TOLERANCE,
    fraction: Double = Limits.EMPTY_FRACTION,
): Refined {
    val r = IntRect(0, 0, strip.width, strip.height)
    if (r.isEmpty) return Refined(0, reachedEnd = true)
    val depth = sideOf(r, edge)
    val band = LineScanner(strip, r, tolerance, fraction).band(edge, depth)
    return Refined(band, band >= depth)
}

private fun safeFactor(factor: Double): Double = if (factor.isFinite() && factor > 0.0) factor else 1.0

private fun sideOf(region: IntRect, edge: Edge): Int = when (edge) {
    Edge.LEFT, Edge.RIGHT -> max(0, region.width)
    Edge.TOP, Edge.BOTTOM -> max(0, region.height)
}

private fun strip(region: IntRect, edge: Edge, depth: Int): IntRect = when (edge) {
    Edge.LEFT -> IntRect(region.left, region.top, region.left + depth, region.bottom)
    Edge.RIGHT -> IntRect(region.right - depth, region.top, region.right, region.bottom)
    Edge.TOP -> IntRect(region.left, region.top, region.right, region.top + depth)
    Edge.BOTTOM -> IntRect(region.left, region.bottom - depth, region.right, region.bottom)
}

/** Reads lines of one region with one reused buffer. */
private class LineScanner(val grid: PixelGrid, val r: IntRect, tolerance: Int, fraction: Double) {
    val tol = tolerance.coerceIn(0, 255)
    val frac = if (fraction.isFinite()) fraction.coerceIn(0.0, 1.0) else 1.0
    val buf = IntArray(max(r.width, r.height))
    val hist = IntArray(256)

    /** The number of empty lines from [edge] inward, at most [side]. */
    fun band(edge: Edge, side: Int): Int {
        val length = if (edge == Edge.LEFT || edge == Edge.RIGHT) r.height else r.width
        if (length <= 0 || side <= 0) return 0
        val allowedOff = floor((1.0 - frac) * length + 1e-9).toInt()
        read(edge, 0, length)
        val ref = median(length)
        for (k in 0 until side) {
            if (k > 0) read(edge, k, length)
            if (!empty(ref, length, allowedOff)) return k
        }
        return side
    }

    private fun read(edge: Edge, k: Int, length: Int) {
        when (edge) {
            Edge.LEFT -> grid.readColumn(r.left + k, r.top, length, buf)
            Edge.RIGHT -> grid.readColumn(r.right - 1 - k, r.top, length, buf)
            Edge.TOP -> grid.readRow(r.top + k, r.left, length, buf)
            Edge.BOTTOM -> grid.readRow(r.bottom - 1 - k, r.left, length, buf)
        }
    }

    private fun empty(ref: Int, length: Int, allowedOff: Int): Boolean {
        val ra = (ref ushr 24) and 0xFF
        val rr = (ref ushr 16) and 0xFF
        val rg = (ref ushr 8) and 0xFF
        val rb = ref and 0xFF
        var off = 0
        for (i in 0 until length) {
            val c = buf[i]
            val a = (c ushr 24) and 0xFF
            val match = if (a == 0 && ra == 0) {
                true
            } else {
                abs(a - ra) <= tol && abs(((c ushr 16) and 0xFF) - rr) <= tol &&
                    abs(((c ushr 8) and 0xFF) - rg) <= tol && abs((c and 0xFF) - rb) <= tol
            }
            if (!match) {
                off++
                if (off > allowedOff) return false
            }
        }
        return true
    }

    /** The per-channel median of buf[0 until length] (the lower median for an even count). */
    private fun median(length: Int): Int {
        var out = 0
        for (shift in intArrayOf(24, 16, 8, 0)) {
            hist.fill(0)
            for (i in 0 until length) hist[(buf[i] ushr shift) and 0xFF]++
            val target = (length - 1) / 2
            var acc = 0
            var v = 0
            while (v < 255) {
                acc += hist[v]
                if (acc > target) break
                v++
            }
            out = out or (v shl shift)
        }
        return out
    }
}
