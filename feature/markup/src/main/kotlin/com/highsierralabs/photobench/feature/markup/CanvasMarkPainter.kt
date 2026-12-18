package com.highsierralabs.photobench.feature.markup

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.highsierralabs.photobench.contracts.MarkPainter
import com.highsierralabs.photobench.contracts.copyInto
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.RectD

/**
 * The one way a mark is drawn (D-01), for the screen and the export alike. Each mark is drawn in its own local units under
 * canvas matrix sourceToCanvas . affine, so the canvas does all the scaling: nothing is converted to pixels here.
 *
 * Re-entrant: every Paint, Path and Matrix is per thread, so the main thread and an export thread can draw at once.
 */
class CanvasMarkPainter : MarkPainter {
    private class Tools {
        val matrix = Matrix()
        val path = Path()
        val rect = RectF()
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val text = textPaint()
    }

    private val tools = ThreadLocal.withInitial { Tools() }

    override fun draw(canvas: Canvas, marks: List<Mark>, sourceToCanvas: Affine) {
        if (marks.isEmpty()) return
        val t = tools.get()!!
        for (mark in marks) {
            val saved = canvas.save()
            (mark.affine then sourceToCanvas).copyInto(t.matrix)
            canvas.concat(t.matrix)
            when (mark) {
                is Mark.Line -> drawLine(canvas, t, mark)
                is Mark.Arrow -> drawArrow(canvas, t, mark)
                is Mark.Freehand -> drawFreehand(canvas, t, mark)
                is Mark.Text -> drawText(canvas, t, mark)
                is Mark.Circle -> drawCircle(canvas, t, mark)
            }
            canvas.restoreToCount(saved)
        }
    }

    override fun hitTest(marks: List<Mark>, sourceToCanvas: Affine, x: Float, y: Float, tolerancePx: Float): Long? {
        val t = tools.get()!!
        return MarkHitTest.topmost(
            marks, sourceToCanvas, x.toDouble(), y.toDouble(),
            strokeTolerance = tolerancePx.toDouble(), textTolerance = tolerancePx / 2.0,
            measure = measureOf(t.text), baselineFromCentre = baselineFromCentre(t.text),
        )
    }

    /** The bounds a mark paints, local units, as the hit-test and the selection outline see them. Any thread. */
    fun localBounds(mark: Mark): RectD {
        val t = tools.get()!!
        return MarkGeometry.bounds(mark, measureOf(t.text), baselineFromCentre(t.text))
    }

    private fun drawLine(c: Canvas, t: Tools, m: Mark.Line) {
        val p = t.stroke
        p.color = m.colour
        p.strokeWidth = m.strokeWidth.toFloat()
        p.strokeCap = Paint.Cap.ROUND
        c.drawLine(m.start.x.toFloat(), m.start.y.toFloat(), m.end.x.toFloat(), m.end.y.toFloat(), p)
    }

    private fun drawArrow(c: Canvas, t: Tools, m: Mark.Arrow) {
        val a = MarkGeometry.arrow(m.start, m.end, m.strokeWidth) ?: return
        val p = t.stroke
        p.color = m.colour
        p.strokeWidth = m.strokeWidth.toFloat()
        p.strokeCap = Paint.Cap.BUTT
        c.drawLine(a.shaftStart.x.toFloat(), a.shaftStart.y.toFloat(), a.shaftEnd.x.toFloat(), a.shaftEnd.y.toFloat(), p)
        p.strokeCap = Paint.Cap.ROUND
        val path = t.path
        path.rewind()
        path.moveTo(a.tip.x.toFloat(), a.tip.y.toFloat())
        path.lineTo(a.left.x.toFloat(), a.left.y.toFloat())
        path.lineTo(a.right.x.toFloat(), a.right.y.toFloat())
        path.close()
        t.fill.color = m.colour
        c.drawPath(path, t.fill)
    }

    private fun drawFreehand(c: Canvas, t: Tools, m: Mark.Freehand) {
        val pts = m.points
        val path = t.path
        path.rewind()
        path.moveTo(pts[0].x.toFloat(), pts[0].y.toFloat())
        for (i in 1 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            path.quadTo(a.x.toFloat(), a.y.toFloat(), ((a.x + b.x) / 2).toFloat(), ((a.y + b.y) / 2).toFloat())
        }
        val last = pts[pts.size - 1]
        path.lineTo(last.x.toFloat(), last.y.toFloat())
        val p = t.stroke
        p.color = m.colour
        p.strokeWidth = m.strokeWidth.toFloat()
        p.strokeCap = Paint.Cap.ROUND
        c.drawPath(path, p)
    }

    /** The ring on the radius; filled: the whole disc out to the ring's outer edge (FILL_AND_STROKE, Mark.Circle's KDoc). */
    private fun drawCircle(c: Canvas, t: Tools, m: Mark.Circle) {
        val p = t.stroke
        p.color = m.colour
        p.strokeWidth = m.strokeWidth.toFloat()
        p.style = if (m.filled) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
        c.drawCircle(0f, 0f, m.radius.toFloat(), p)
        p.style = Paint.Style.STROKE
    }

    private fun drawText(c: Canvas, t: Tools, m: Mark.Text) {
        if (m.content.isEmpty()) return
        val tp = t.text
        val size = m.size.toFloat()
        tp.textSize = size
        val layout = MarkGeometry.textLayout(m.content, m.size, measureOf(tp), baselineFromCentre(tp))
        val contrast = MarkGeometry.contrastColour(m.colour)
        tp.textSize = size
        when (m.backing) {
            Backing.BOX -> {
                val b = layout.boxBounds
                t.rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
                t.fill.color = (contrast and 0x00FFFFFF) or ((MarkGeometry.BOX_ALPHA * 255).toInt() shl 24)
                val r = layout.radius.toFloat()
                c.drawRoundRect(t.rect, r, r, t.fill)
            }
            Backing.OUTLINE -> {
                tp.style = Paint.Style.STROKE
                tp.strokeJoin = Paint.Join.ROUND
                tp.strokeWidth = (MarkGeometry.OUTLINE_WIDTH * m.size).toFloat()
                tp.color = contrast
                for (l in layout.lines) if (l.text.isNotEmpty()) drawLineOfText(c, t, l, size)
                tp.style = Paint.Style.FILL
            }
            Backing.NONE -> Unit
        }
        tp.style = Paint.Style.FILL
        tp.color = m.colour
        for (l in layout.lines) if (l.text.isNotEmpty()) drawLineOfText(c, t, l, size)
    }

    private fun drawLineOfText(c: Canvas, t: Tools, l: MarkGeometry.TextLine, size: Float) {
        val tp = t.text
        if (TEXT_AS_PATH) {
            val path = t.path
            path.rewind()
            tp.getTextPath(l.text, 0, l.text.length, l.left.toFloat(), l.baseline.toFloat(), path)
            c.drawPath(path, tp)
        } else {
            c.drawText(l.text, l.left.toFloat(), l.baseline.toFloat(), tp)
        }
    }

    companion object {
        /**
         * Text drawn as glyph outlines instead of drawText (architecture.md §10's fallback). MarkScaleAgreementTest decides;
         * see the plan's Decision log for the result.
         */
        internal const val TEXT_AS_PATH: Boolean = false

        internal fun textPaint(): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            isLinearText = true
            isSubpixelText = true
            hinting = Paint.HINTING_OFF
            style = Paint.Style.FILL
        }

        internal fun measureOf(p: Paint): TextMeasure = TextMeasure { line, size ->
            p.textSize = size.toFloat()
            p.measureText(line).toDouble()
        }

        /** -(ascent + descent) / 2 / size: a line's baseline below its line box's centre, as a fraction of size. */
        internal fun baselineFromCentre(p: Paint): Double {
            val keep = p.textSize
            p.textSize = 100f
            val fm = p.fontMetrics
            p.textSize = keep
            return (-(fm.ascent + fm.descent) / 2.0) / 100.0
        }
    }
}
