package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.max
import kotlin.math.min

/**
 * Measures one line of text at a size, in the same units as the size. The painter passes the platform's measurer (linear
 * text, so widths scale exactly with the size); JVM tests pass a fake.
 */
fun interface TextMeasure {
    fun width(line: String, size: Double): Double
}

/**
 * The shape of every mark kind in mark-local units (plans/T06-markup.md §5 M1). Pure: the painter draws what this computes,
 * and the hit-test and the selection outline read the same bounds.
 */
object MarkGeometry {
    /** Arrow head length in stroke widths. */
    const val HEAD_LENGTH_W: Double = 4.0

    /** Arrow head half base in stroke widths. */
    const val HEAD_HALF_BASE_W: Double = 2.0

    /** The shaft stops this many stroke widths inside the head's base. */
    const val SHAFT_OVERLAP_W: Double = 0.5

    const val LINE_HEIGHT: Double = 1.25
    const val BOX_PAD_X: Double = 0.35
    const val BOX_PAD_Y: Double = 0.2
    const val BOX_RADIUS: Double = 0.25
    const val OUTLINE_WIDTH: Double = 0.16

    // ------------------------------------------------------------------ arrows

    /** tip, the two base corners, and where the butt-capped shaft runs (start to shaftEnd). Null for a zero-length arrow. */
    data class ArrowShape(val tip: Vec2, val left: Vec2, val right: Vec2, val shaftStart: Vec2, val shaftEnd: Vec2, val headLength: Double, val halfBase: Double)

    fun arrow(start: Vec2, end: Vec2, w: Double): ArrowShape? {
        val d = end - start
        val len = d.length
        if (len < 1e-9) return null
        val u = d * (1.0 / len)
        val n = Vec2(-u.y, u.x)
        var h = HEAD_LENGTH_W * w
        var hb = HEAD_HALF_BASE_W * w
        if (len < 2 * h) {
            h = len / 2
            hb = h * (HEAD_HALF_BASE_W / HEAD_LENGTH_W)
        }
        val base = end - u * h
        // Inside the head's base by half a stroke, never past the tip.
        val shaftEnd = base + u * min(SHAFT_OVERLAP_W * w, h * 0.5)
        return ArrowShape(end, base + n * hb, base - n * hb, start, shaftEnd, h, hb)
    }

    // ------------------------------------------------------------------ freehand

    sealed interface Seg {
        data class Move(val to: Vec2) : Seg
        data class Quad(val control: Vec2, val to: Vec2) : Seg
        data class Line(val to: Vec2) : Seg
    }

    fun mid(a: Vec2, b: Vec2): Vec2 = Vec2((a.x + b.x) / 2, (a.y + b.y) / 2)

    /** Move to the first point, quadratic segments through the midpoints of successive points, a line to the last. */
    fun freehandPath(points: List<Vec2>): List<Seg> {
        if (points.isEmpty()) return emptyList()
        val out = ArrayList<Seg>(points.size + 1)
        out += Seg.Move(points[0])
        for (i in 1 until points.size - 1) out += Seg.Quad(points[i], mid(points[i], points[i + 1]))
        if (points.size >= 2) out += Seg.Line(points.last())
        return out
    }

    // ------------------------------------------------------------------ text

    /** One line: its text, its left edge and its baseline, local units. */
    data class TextLine(val text: String, val left: Double, val baseline: Double, val width: Double)

    /** blockBounds: the lines' extent; boxBounds: the backing box (also computed when the backing is not a box). */
    data class TextLayout(val lines: List<TextLine>, val blockBounds: RectD, val boxBounds: RectD, val radius: Double)

    /**
     * Lines split on '\n', each centred; line height 1.25 x size; the block centred on the local origin. baselineFromCentre
     * is where a line's baseline sits below its line box's centre, as a fraction of size (the painter passes
     * -(ascent + descent) / 2 / size from the font's metrics).
     */
    fun textLayout(content: String, size: Double, measure: TextMeasure, baselineFromCentre: Double): TextLayout {
        val parts = content.split('\n')
        val lh = LINE_HEIGHT * size
        val blockH = parts.size * lh
        val top = -blockH / 2
        var maxW = 0.0
        val lines = parts.mapIndexed { i, s ->
            val w = if (s.isEmpty()) 0.0 else measure.width(s, size)
            maxW = max(maxW, w)
            TextLine(s, -w / 2, top + i * lh + lh / 2 + baselineFromCentre * size, w)
        }
        val block = RectD(-maxW / 2, top, maxW / 2, top + blockH)
        val box = RectD(block.left - BOX_PAD_X * size, block.top - BOX_PAD_Y * size, block.right + BOX_PAD_X * size, block.bottom + BOX_PAD_Y * size)
        return TextLayout(lines, block, box, BOX_RADIUS * size)
    }

    // ------------------------------------------------------------------ bounds

    /** Everything a mark paints, local units (a text's box or outline included). */
    fun bounds(m: Mark, measure: TextMeasure, baselineFromCentre: Double): RectD = when (m) {
        is Mark.Line -> segmentBounds(m.start, m.end, m.strokeWidth / 2)
        is Mark.Arrow -> {
            val a = arrow(m.start, m.end, m.strokeWidth)
            if (a == null) segmentBounds(m.start, m.end, m.strokeWidth / 2)
            else union(segmentBounds(a.shaftStart, a.shaftEnd, m.strokeWidth / 2), pointsBounds(listOf(a.tip, a.left, a.right), 0.0))
        }
        is Mark.Freehand -> pointsBounds(m.points, m.strokeWidth / 2)
        is Mark.Text -> {
            val l = textLayout(m.content, m.size, measure, baselineFromCentre)
            when (m.backing) {
                Backing.BOX -> l.boxBounds
                Backing.OUTLINE -> grow(l.blockBounds, OUTLINE_WIDTH * m.size / 2)
                Backing.NONE -> l.blockBounds
            }
        }
        is Mark.Circle -> {
            val e = circleOuter(m)
            RectD(-e, -e, e, e)
        }
    }

    /** A circle's outer edge from its centre, local units: the ring's outer edge, which a fill also reaches (ED-8). */
    fun circleOuter(m: Mark.Circle): Double = m.radius + m.strokeWidth / 2

    fun segmentBounds(a: Vec2, b: Vec2, pad: Double): RectD =
        RectD(min(a.x, b.x) - pad, min(a.y, b.y) - pad, max(a.x, b.x) + pad, max(a.y, b.y) + pad)

    fun pointsBounds(p: List<Vec2>, pad: Double): RectD {
        var l = Double.POSITIVE_INFINITY; var t = Double.POSITIVE_INFINITY
        var r = Double.NEGATIVE_INFINITY; var b = Double.NEGATIVE_INFINITY
        for (v in p) { l = min(l, v.x); t = min(t, v.y); r = max(r, v.x); b = max(b, v.y) }
        return RectD(l - pad, t - pad, r + pad, b + pad)
    }

    fun union(a: RectD, b: RectD): RectD = RectD(min(a.left, b.left), min(a.top, b.top), max(a.right, b.right), max(a.bottom, b.bottom))

    fun grow(r: RectD, d: Double): RectD = RectD(r.left - d, r.top - d, r.right + d, r.bottom + d)

    // ------------------------------------------------------------------ colour

    /** WCAG relative luminance of an sRGB colour, 0..1. */
    fun luminance(argb: Int): Double {
        fun lin(c: Int): Double {
            val v = c / 255.0
            return if (v <= 0.04045) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * lin((argb ushr 16) and 0xFF) + 0.7152 * lin((argb ushr 8) and 0xFF) + 0.0722 * lin(argb and 0xFF)
    }

    /** Black when the text colour's luminance is above 0.4, else white: the outline's and the box's colour. */
    fun contrastColour(argb: Int): Int = if (luminance(argb) > 0.4) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()

    /** The box backing's opacity. */
    const val BOX_ALPHA: Double = 0.72
}
