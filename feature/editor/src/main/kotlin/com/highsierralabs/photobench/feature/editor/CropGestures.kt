package com.highsierralabs.photobench.feature.editor

import com.highsierralabs.photobench.core.geometry.AspectPreset
import com.highsierralabs.photobench.core.geometry.CropHandle
import com.highsierralabs.photobench.core.geometry.GeometryOps
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.abs
import kotlin.math.min

/**
 * Which part of the crop box a finger lands on (pure). The box is upright on screen (the viewport only scales and pans).
 * Each handle's target reaches [targetPx] / 2 outward from its corner or edge and, inward, the same but never more than a
 * quarter of the box's shorter side, so on a small box the corners stay reachable and the middle stays a move. Corners
 * beat edges, edges beat the interior (MOVE); outside every target: null (the viewport may pan).
 */
object CropHitTest {
    fun hit(p: Vec2, box: RectD, targetPx: Double): CropHandle? {
        if (box.isEmpty || !p.x.isFinite() || !p.y.isFinite()) return null
        val outer = targetPx / 2.0
        val inner = min(outer, min(box.width, box.height) / 4.0)
        // Signed distance outward from each side (positive outside the box).
        val dl = box.left - p.x
        val dr = p.x - box.right
        val dt = box.top - p.y
        val db = p.y - box.bottom
        fun near(d: Double) = d >= -inner && d <= outer
        var best: CropHandle? = null
        var bestD = Double.POSITIVE_INFINITY
        fun corner(h: CropHandle, dx: Double, dy: Double, cx: Double, cy: Double) {
            if (!near(dx) || !near(dy)) return
            val d = (p.x - cx) * (p.x - cx) + (p.y - cy) * (p.y - cy)
            if (d < bestD) { bestD = d; best = h }
        }
        corner(CropHandle.TOP_LEFT, dl, dt, box.left, box.top)
        corner(CropHandle.TOP_RIGHT, dr, dt, box.right, box.top)
        corner(CropHandle.BOTTOM_RIGHT, dr, db, box.right, box.bottom)
        corner(CropHandle.BOTTOM_LEFT, dl, db, box.left, box.bottom)
        if (best != null) return best
        val alongX = p.x >= box.left && p.x <= box.right
        val alongY = p.y >= box.top && p.y <= box.bottom
        bestD = Double.POSITIVE_INFINITY
        fun edge(h: CropHandle, d: Double, along: Boolean) {
            if (!along || !near(d)) return
            val a = abs(d)
            if (a < bestD) { bestD = a; best = h }
        }
        edge(CropHandle.LEFT, dl, alongY)
        edge(CropHandle.RIGHT, dr, alongY)
        edge(CropHandle.TOP, dt, alongX)
        edge(CropHandle.BOTTOM, db, alongX)
        if (best != null) return best
        return if (alongX && alongY) CropHandle.MOVE else null
    }
}

/**
 * One crop drag (pure). Every move maps the finger's total screen delta since the down through the screen-to-frame matrix
 * (fixed for the drag: a second finger cancels it) and asks T01's solver from the geometry at the start, so a reversal answers
 * at once and, after a limit, the box follows again exactly when the finger is back over the handle. [release] gives the
 * commit (whole pixels, GeometryOps.snap); [cancel] the start.
 */
class CropDragSession(
    val start: Geometry,
    val sourceSize: IntSize,
    val handle: CropHandle,
    private val startScreen: Vec2,
    private val screenToFrame: Affine,
    val preset: AspectPreset,
    private val minSide: Double = Limits.MIN_CROP_PX,
) {
    /** The last proposal, or the start before any move. */
    var last: Geometry = start
        private set

    /** Whether any move happened. */
    var moved: Boolean = false
        private set

    fun move(screen: Vec2): Geometry {
        val delta = screenToFrame.mapVector(screen - startScreen)
        last = GeometryOps.dragCrop(start, sourceSize, handle, delta, preset, minSide)
        moved = true
        return last
    }

    fun release(): Geometry = if (moved) GeometryOps.snap(last, sourceSize) else start

    fun cancel(): Geometry = start
}

/**
 * The straighten dial's arithmetic (pure). The angle is an integer count of tenths of a degree, so nudges never drift. The
 * ruler follows the finger: a drag to the left by one degree's spacing turns the picture +1 degree (clockwise).
 */
object StraightenDial {
    const val MAX_TENTHS: Int = 450

    /** The starting value of the spacing: 8 dp a degree. */
    const val DP_PER_DEGREE: Float = 8f

    fun clamp(tenths: Int): Int = tenths.coerceIn(-MAX_TENTHS, MAX_TENTHS)

    fun tenthsOf(angleDeg: Double): Int = if (!angleDeg.isFinite()) 0 else clamp(Math.round(angleDeg * 10.0).toInt())

    fun degrees(tenths: Int): Double = clamp(tenths) / 10.0

    /** startTenths minus the drag in tenths (dxPx > 0 is to the right), rounded to the nearest tenth and clamped. */
    fun dragToTenths(startTenths: Int, dxPx: Float, pxPerDegree: Float): Int {
        if (!(pxPerDegree > 0f) || !dxPx.isFinite()) return clamp(startTenths)
        return clamp(startTenths - Math.round(dxPx / pxPerDegree * 10.0).toInt())
    }

    fun nudge(tenths: Int, steps: Int): Int = clamp(tenths + steps)

    fun reset(): Int = 0

    /** The labels the ruler always shows at 0: -15 and +15 (it labels every 15 degrees). */
    const val LABELLED_DEGREES: Int = 15

    /** The room a label needs beyond its tick, each side (half a "+15" at 10 sp, and a margin). */
    const val LABEL_ROOM_DP: Float = 14f

    /** The width a nudge button takes beside the ruler (56 dp and 4 dp padding each side). */
    const val NUDGE_SLOT_DP: Float = 64f

    /**
     * Whether the nudge buttons fit beside the ruler in a row this wide (dp) with the -15 and +15 labels still in view at 0;
     * otherwise the buttons go above the ruler and it takes the whole width (pre-review fix E-3: phone landscape's side panel).
     */
    fun nudgesBeside(rowWidthDp: Float): Boolean =
        rowWidthDp - 2 * NUDGE_SLOT_DP >= 2 * (LABELLED_DEGREES * DP_PER_DEGREE + LABEL_ROOM_DP)

    /** "+3.4 deg", "-10.0 deg", "0.0 deg". */
    fun label(tenths: Int): String {
        val t = clamp(tenths)
        val a = abs(t)
        val sign = if (t > 0) "+" else if (t < 0) "-" else ""
        return "$sign${a / 10}.${a % 10} deg"
    }
}
