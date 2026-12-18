package com.highsierralabs.photobench.imaging

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Debug
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.MarkPainter
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.contracts.copyInto
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.MetadataStripper
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.PassThroughStripper
import org.junit.Assert.assertTrue
import java.io.File
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Fills each mark's bounding box (mark-local units, placed by the mark's affine) with its colour, so where a mark lands
 * shows in pixels. Text: a box of 0.6 x size per character and size per line, centred on the local origin. A circle
 * (v1.1) is drawn as a circle, a ring or a filled disc as its KDoc says; its box is the ring's outer edge.
 */
object BoxMarkPainter : MarkPainter {
    fun localBox(m: Mark): RectD {
        val h = m.strokeWidth / 2
        return when (m) {
            is Mark.Line -> RectD(min(m.start.x, m.end.x) - h, min(m.start.y, m.end.y) - h, max(m.start.x, m.end.x) + h, max(m.start.y, m.end.y) + h)
            is Mark.Arrow -> RectD(min(m.start.x, m.end.x) - h, min(m.start.y, m.end.y) - h, max(m.start.x, m.end.x) + h, max(m.start.y, m.end.y) + h)
            is Mark.Freehand -> RectD(m.points.minOf { it.x } - h, m.points.minOf { it.y } - h, m.points.maxOf { it.x } + h, m.points.maxOf { it.y } + h)
            is Mark.Text -> {
                val lines = m.content.split('\n')
                val w = (lines.maxOf { it.length }.coerceAtLeast(1)) * m.size * 0.6
                val hh = lines.size * m.size
                RectD(-w / 2, -hh / 2, w / 2, hh / 2)
            }
            // Mark.Circle's KDoc: the ring lies on radius with strokeWidth, so its outer edge is radius + strokeWidth / 2.
            is Mark.Circle -> (m.radius + h).let { e -> RectD(-e, -e, e, e) }
        }
    }

    private val local = ThreadLocal.withInitial { android.graphics.Matrix() }

    override fun draw(canvas: Canvas, marks: List<Mark>, sourceToCanvas: Affine) {
        val m = local.get()!!
        val p = Paint().apply { style = Paint.Style.FILL; isAntiAlias = false }
        for (mark in marks) {
            val b = localBox(mark)
            canvas.save()
            (mark.affine then sourceToCanvas).copyInto(m)
            canvas.concat(m)
            p.color = mark.colour
            if (mark is Mark.Circle) {
                // Drawn as the production painter draws it (ring, or disc out to the outer edge); centroid at the centre either way.
                p.style = if (mark.filled) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
                p.strokeWidth = mark.strokeWidth.toFloat()
                canvas.drawCircle(0f, 0f, mark.radius.toFloat(), p)
                p.style = Paint.Style.FILL
            } else {
                canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), p)
            }
            canvas.restore()
        }
    }

    override fun hitTest(marks: List<Mark>, sourceToCanvas: Affine, x: Float, y: Float, tolerancePx: Float): Long? = null

    /** Where a mark's box centre lands under sourceToCanvas. */
    fun centreOn(mark: Mark, sourceToCanvas: Affine): Vec2 {
        val b = localBox(mark)
        return (mark.affine then sourceToCanvas).mapPoint(Vec2(b.centerX, b.centerY))
    }
}

/** Shared by T04's device cases. */
object T04 {
    val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    const val MB: Double = 1024.0 * 1024.0

    fun parts(stripper: MetadataStripper = PassThroughStripper, painter: MarkPainter = BoxMarkPainter): ImagingParts =
        ImagingFactory.create(ctx, painter, stripper)

    suspend fun openFile(parts: ImagingParts, session: SessionId, name: String, file: File, mime: String): SourceRef.File {
        val fx = FixtureUris.ofFile(ctx, name, file, mime)
        val r = parts.imaging.open(fx.uri, session)
        assertTrue("$name did not open: $r", r is OpenResult.Opened)
        return (r as OpenResult.Opened).ref
    }

    suspend fun openBytes(parts: ImagingParts, session: SessionId, name: String, bytes: ByteArray, mime: String): OpenResult =
        parts.imaging.open(FixtureUris.of(ctx, name, bytes, mime).uri, session)

    fun encoded(r: ExportResult): ExportResult.Encoded {
        assertTrue("expected Encoded, got $r", r is ExportResult.Encoded)
        return r as ExportResult.Encoded
    }

    /** The largest crop of the frame's aspect, centred, inside the frame turned by angleDeg (whole px). */
    fun inscribedCrop(frame: IntSize, angleDeg: Double): RectD {
        val w = frame.width.toDouble()
        val h = frame.height.toDouble()
        val t = Math.toRadians(kotlin.math.abs(angleDeg))
        val k = min(w / (w * cos(t) + h * sin(t)), h / (w * sin(t) + h * cos(t)))
        val cw = floor(w * k) - 2
        val ch = floor(h * k) - 2
        val l = floor((w - cw) / 2)
        val tp = floor((h - ch) / 2)
        return RectD(l, tp, l + cw, tp + ch)
    }

    /** M1's document: a quarter turn, +7.3 degrees, the largest upright crop, four box marks near the source's quarters. */
    fun m1Doc(ref: SourceRef): EditDoc {
        val g0 = Geometry(1, false, 7.3, RectD(0.0, 0.0, 1.0, 1.0), false)
        val frame = g0.turnedFrameSize(ref.size)
        val g = g0.copy(crop = inscribedCrop(frame, 7.3))
        val s = ref.size
        val colours = listOf(0xFFFF00FF.toInt(), 0xFF00FFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFF000000.toInt())
        val marks = (0 until 4).map { i ->
            val cx = s.width * (0.35 + 0.3 * (i % 2))
            val cy = s.height * (0.35 + 0.3 * (i / 2))
            val r = s.width * 0.03
            Mark.Line(i + 1L, Affine.translate(cx, cy), colours[i], r, Vec2(-r, 0.0), Vec2(r, 0.0))
        }
        return EditDoc(ref, g, marks = marks)
    }

    fun gc() {
        repeat(2) {
            System.gc(); System.runFinalization()
            SystemClock.sleep(150)
        }
    }

    fun native(): Long = Debug.getNativeHeapAllocatedSize()
}

/** Peak of the Java heap in use while a section runs. */
class JavaHeapProbe(periodMs: Long = 5) {
    private val rt = Runtime.getRuntime()
    @Volatile var peak: Long = used()
        private set
    @Volatile private var running = true
    private val thread = Thread {
        while (running) {
            val u = used()
            if (u > peak) peak = u
            SystemClock.sleep(periodMs)
        }
    }.also { it.isDaemon = true; it.start() }

    private fun used() = rt.totalMemory() - rt.freeMemory()

    fun stop() {
        running = false
        thread.join(1000)
    }
}
