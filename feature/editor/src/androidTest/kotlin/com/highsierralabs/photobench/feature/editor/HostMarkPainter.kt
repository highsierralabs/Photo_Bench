package com.highsierralabs.photobench.feature.editor

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import com.highsierralabs.photobench.contracts.MarkPainter
import com.highsierralabs.photobench.contracts.copyInto
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Mark

/**
 * The debug host's mark painter (v1.1 fixes, R2): circles and lines in their colour, under sourceToCanvas . affine as the real
 * painter (feature/markup's) draws them; text as plain centred letters (for screenshots); freehand draws nothing. The editor never imports feature/markup, so a device
 * case that needs marks on screen uses this. A document without marks draws exactly as with testing's FakeMarkPainter.
 */
object HostMarkPainter : MarkPainter {
    private val matrix = ThreadLocal.withInitial { Matrix() }
    private val paint = ThreadLocal.withInitial { Paint(Paint.ANTI_ALIAS_FLAG) }

    override fun draw(canvas: Canvas, marks: List<Mark>, sourceToCanvas: Affine) {
        if (marks.isEmpty()) return
        val m = matrix.get()!!
        val p = paint.get()!!
        for (mark in marks) {
            val saved = canvas.save()
            (mark.affine then sourceToCanvas).copyInto(m)
            canvas.concat(m)
            p.color = mark.colour
            p.strokeWidth = mark.strokeWidth.toFloat()
            when (mark) {
                is Mark.Circle -> {
                    p.style = if (mark.filled) Paint.Style.FILL else Paint.Style.STROKE
                    canvas.drawCircle(0f, 0f, mark.radius.toFloat(), p)
                }
                is Mark.Line -> {
                    p.style = Paint.Style.STROKE
                    canvas.drawLine(mark.start.x.toFloat(), mark.start.y.toFloat(), mark.end.x.toFloat(), mark.end.y.toFloat(), p)
                }
                is Mark.Text -> {
                    p.style = Paint.Style.FILL
                    p.textSize = mark.size.toFloat()
                    p.textAlign = Paint.Align.CENTER
                    canvas.drawText(mark.content, 0f, mark.size.toFloat() / 3f, p)
                }
                else -> Unit
            }
            canvas.restoreToCount(saved)
        }
    }

    override fun hitTest(marks: List<Mark>, sourceToCanvas: Affine, x: Float, y: Float, tolerancePx: Float): Long? = null
}
