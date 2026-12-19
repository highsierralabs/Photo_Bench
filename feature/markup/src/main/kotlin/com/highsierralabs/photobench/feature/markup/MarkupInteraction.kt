package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Argb
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

enum class MarkKind { TEXT, ARROW, LINE, FREEHAND, CIRCLE }

/**
 * The style new marks get; a restyle of a selected mark also becomes it. Width and text size are in size units, which are
 * the picture's own ([SizeConversion.sourcePerUnit]: 1/400 of the source's long side), whole numbers, so the number a mark
 * shows does not change with the window or the zoom (pre-review fix M-4).
 */
data class MarkupStyle(
    val shapeColour: Int = DEFAULT_SHAPE_COLOUR,
    val width: Double = 4.0,
    val textColour: Int = Argb.WHITE,
    val textSize: Double = 28.0,
    val backing: Backing = Backing.OUTLINE,
    /** (ED-8) Whether new circles are filled; a fill toggle on a selected circle also sets it. */
    val circleFilled: Boolean = false,
) {
    companion object {
        const val DEFAULT_SHAPE_COLOUR: Int = 0xFFE53935.toInt()
    }
}

/**
 * The style last chosen, kept for the app's process, so a new session of the tool (after a switch to another tool, or the
 * save panel) starts with the colours, sizes and text style chosen last (pre-review fix M-5).
 */
class StyleMemory {
    @Volatile var style: MarkupStyle = MarkupStyle()

    fun startState(): ToolState = ToolState(style = style)
}

/** Text being typed: a new mark not yet in the document (isNew), or the selected text mark's content. */
data class TextDraft(val mark: Mark.Text, val isNew: Boolean)

/** Everything the tool keeps across a configuration change (plans/T06-markup.md §5 M4). */
data class ToolState(
    val kind: MarkKind = MarkKind.ARROW,
    val style: MarkupStyle = MarkupStyle(),
    val selectedId: Long? = null,
    val draft: TextDraft? = null,
)

/** What the interaction needs of the editor: the ToolHost's document, matrix and three calls. */
interface MarkupHost {
    val committed: EditDoc

    /** What is on screen: the proposal while there is one (ToolHost.shown). Read only where drawing follows a live gesture. */
    val shown: EditDoc get() = committed
    val sourceToScreen: Affine

    /** The picture (the output rectangle) on screen: no mark is placed, or moved, with its anchor outside it. */
    val pictureOnScreen: RectD

    /** The source's size, the base of the size units. */
    val sourceSize: IntSize

    /** The viewport's size in screen px (the picture's visible part is the picture clipped to it); empty when not known. */
    val viewportSize: IntSize get() = IntSize(0, 0)
    fun propose(doc: EditDoc)
    fun commit(doc: EditDoc)
    fun cancel()
}

/** Where the tool's saveable state lives (a snapshot state in the UI, a plain field in tests). */
interface ToolStateStore {
    var state: ToolState
}

/**
 * The markup tool's behaviour as a state machine over the pointer callbacks of ui/common's toolPointerInput (screen px):
 * claim, tap, dragStart (the down position), drag (with historical points), dragEnd, cancel; and the controls' actions. It
 * talks to the editor only through [MarkupHost]: propose while a gesture or typing is live, one commit per action, cancel.
 *
 * Rules (plans/T06-markup.md §5 M2, M3, Decision log): a pointer is claimed when it lands on the selected mark (move) or
 * while a drawing kind is chosen (draw). A tap on a mark selects it (the topmost); a tap on empty space with a selection or a
 * text draft only ends them; with nothing selected and Text chosen it begins a text there. Lines and arrows shorter than
 * 12 dp are taps. A second finger cancels without a commit. Main thread.
 */
class MarkupInteraction(
    private val host: MarkupHost,
    private val store: ToolStateStore,
    /** px per dp. */
    private val density: () -> Double,
    /** The topmost mark id at a screen point (the painter's hit-test with the tool's tolerances). */
    private val hitTest: (marks: List<Mark>, sourceToScreen: Affine, at: Vec2) -> Long?,
    /** The local bounds a mark paints (the painter's), for the selection outline. */
    private val localBounds: (Mark) -> RectD,
    /** A text draft has begun: the UI focuses the text field. */
    private val onBeginText: () -> Unit = {},
    /** Where the last chosen style is kept beyond this session (M-5); null keeps it only in the store. */
    private val memory: StyleMemory? = null,
) {
    var state: ToolState
        get() = store.state
        private set(v) {
            store.state = v
            memory?.style = v.style
        }

    private sealed interface Gesture {
        class Move(val start: EditDoc, val mark: Mark, val at: Vec2) : Gesture { var proposed: EditDoc? = null }
        /** A new text being typed is dragged: the draft moves, nothing is committed. */
        class MoveDraft(val start: Mark.Text, val at: Vec2) : Gesture
        class Shape(val kind: MarkKind, val q: Vec2, val placement: Affine, val s: Double) : Gesture {
            var end: Vec2 = q
            var proposed = false
        }
        class Stroke(val q: Vec2, val placement: Affine, val s: Double) : Gesture {
            val points = ArrayList<Vec2>().apply { add(q) }
            var last: Vec2 = q
            var proposed = false
        }
        /** (ED-8) The selected circle's handle is dragged: the radius follows, the affine stays. */
        class Resize(val start: EditDoc, val mark: Mark.Circle, val centre: Vec2, val d0: Double, val scale: Double) : Gesture {
            var proposed: EditDoc? = null
        }
        /**
         * (ED-12) The selected text's rotate handle is dragged: the text turns on screen about its centre [centre] by the change
         * of the finger's angle [beta0]; [alpha0] is the screen angle of its local +x axis at the start; [side] the outline
         * edge the handle sits on, kept for the whole drag.
         */
        class Rotate(val start: EditDoc, val mark: Mark.Text, val centre: Vec2, val beta0: Double, val alpha0: Double, val side: Int, val t: Double) : Gesture {
            var proposed: EditDoc? = null
        }
    }

    private var gesture: Gesture? = null

    /** True while a gesture of this tool is live. */
    val isGestureLive: Boolean get() = gesture != null

    private val minShapePx get() = MIN_SHAPE_DP * density()

    // ------------------------------------------------------------------ what is shown

    /** The committed document with the text draft applied (what typing proposes). */
    fun withDraft(doc: EditDoc, d: TextDraft? = state.draft): EditDoc {
        if (d == null) return doc
        return if (d.isNew) doc.copy(marks = doc.marks + d.mark) else doc.copy(marks = doc.marks.map { if (it.id == d.mark.id) d.mark else it })
    }

    private fun committedMark(id: Long): Mark? = host.committed.marks.firstOrNull { it.id == id }

    /** The selected mark as it now looks (draft applied), or a new draft's mark. */
    fun selectedMark(): Mark? {
        val d = state.draft
        if (d != null && d.isNew) return d.mark
        val id = state.selectedId ?: return null
        if (d != null && d.mark.id == id) return d.mark
        return committedMark(id)
    }

    /** The dashed outline drawn round a selected mark (or a draft): its local bounds grown by 4 dp, four corners on screen. */
    fun selectionQuad(m: Mark): List<Vec2> {
        val k = m.affine then host.sourceToScreen
        return MarkHitTest.quad(MarkGeometry.grow(outlineLocal(m), SELECTION_PAD_DP * density() / k.meanScale), k)
    }

    /** A mark's local bounds as its outline shows them; an empty text has a caret-sized box. */
    private fun outlineLocal(m: Mark): RectD =
        if (m is Mark.Text && m.content.isEmpty()) RectD(-0.3 * m.size, -0.625 * m.size, 0.3 * m.size, 0.625 * m.size) else localBounds(m)

    /**
     * (v1.1 fix, P 3.5) A new text shifted, on screen, so that its block lies inside the picture where it fits; a block
     * wider (or taller) than the picture starts at its left (top) edge. A text placed near an edge then starts inside the
     * picture instead of hanging over it, and stays inside as it is typed.
     */
    private fun keptInside(m: Mark.Text): Mark.Text {
        val r = host.pictureOnScreen
        val b = MarkHitTest.boundsOf(MarkHitTest.quad(outlineLocal(m), m.affine then host.sourceToScreen))
        fun shift(lo: Double, hi: Double, rlo: Double, rhi: Double): Double = when {
            hi - lo > rhi - rlo -> rlo - lo
            lo < rlo -> rlo - lo
            hi > rhi -> rhi - hi
            else -> 0.0
        }
        val d = Vec2(shift(b.left, b.right, r.left, r.right), shift(b.top, b.bottom, r.top, r.bottom))
        if (d.x == 0.0 && d.y == 0.0) return m
        return m.copy(affine = SizeConversion.moved(m.affine, host.sourceToScreen, d))
    }

    /** A new draft's mark kept inside the picture; an existing text's edit is left where it is. */
    private fun fitted(d: TextDraft): TextDraft = if (d.isNew) d.copy(mark = keptInside(d.mark)) else d

    /** On the mark itself, or anywhere inside its dashed outline (M-3: a drag there moves it). */
    private fun touches(m: Mark, at: Vec2): Boolean =
        hitTest(listOf(m), host.sourceToScreen, at) == m.id || MarkHitTest.distToPolygon(at, selectionQuad(m)) == 0.0

    private fun onDraft(at: Vec2): Boolean {
        val d = state.draft ?: return false
        if (!d.isNew || d.mark.content.isEmpty()) return false
        return touches(d.mark, at)
    }

    private fun onSelected(at: Vec2): Boolean {
        if (onDraft(at)) return true
        if (state.selectedId == null) return false
        val m = selectedMark() ?: return false
        return touches(m, at)
    }

    // ------------------------------------------------------------------ circles (ED-8)

    /** The selected circle as committed, or null. */
    fun selectedCircle(): Mark.Circle? {
        if (state.draft != null) return null
        val id = state.selectedId ?: return null
        return committedMark(id) as? Mark.Circle
    }

    /** The screen point of a circle's ring at a local angle (radians): local (radius cos a, radius sin a). */
    private fun ringPoint(m: Mark.Circle, a: Double): Vec2 {
        val k = m.affine then host.sourceToScreen
        // The four axis places exactly (no rounding of cos and sin), as before the review repair.
        val local = when (a) {
            0.0 -> Vec2(m.radius, 0.0)
            PI -> Vec2(-m.radius, 0.0)
            PI / 2 -> Vec2(0.0, m.radius)
            -PI / 2 -> Vec2(0.0, -m.radius)
            else -> Vec2(m.radius * cos(a), m.radius * sin(a))
        }
        return k.mapPoint(local)
    }

    private fun onVisible(vis: RectD, p: Vec2): Boolean {
        val e = ON_EDGE_PX
        return p.x >= vis.left - e && p.x <= vis.right + e && p.y >= vis.top - e && p.y <= vis.bottom + e
    }

    /**
     * Where a circle's resize handle sits, as a local angle: local (radius, 0), else (-radius, 0), (0, radius), (0, -radius),
     * the first one on the picture's visible part; when none is (a crop or a zoom left only an arc in sight; review round 1,
     * finding 4), the middle of the longest visible arc of the ring, at any angle; 0 when no part of the ring is visible.
     */
    fun handleAngle(m: Mark.Circle): Double {
        val vis = visiblePicture()
        for (a in AXIS_ANGLES) if (onVisible(vis, ringPoint(m, a))) return a
        return visibleArcMiddle(m, vis) ?: 0.0
    }

    /**
     * The middle (local angle) of the longest arc of a circle's ring that lies on a screen rectangle, or null when none does.
     * The ring on screen is c + u cos a + v sin a; its crossings with the rectangle's four edge lines are solved exactly, and
     * each arc between two successive crossings is in or out as a whole. An arc of length zero (the ring touching a corner)
     * counts when its point is on the rectangle.
     */
    private fun visibleArcMiddle(m: Mark.Circle, vis: RectD): Double? {
        val k = m.affine then host.sourceToScreen
        val c = k.mapPoint(Vec2.ZERO)
        val u = k.mapPoint(Vec2(m.radius, 0.0)) - c
        val v = k.mapPoint(Vec2(0.0, m.radius)) - c
        fun at(a: Double): Vec2 = c + u * cos(a) + v * sin(a)
        val cuts = ArrayList<Double>()
        // p cos a + q sin a = value, that is amp cos(a - phi) = value.
        fun solve(p: Double, q: Double, value: Double) {
            val amp = hypot(p, q)
            if (amp < 1e-12) return
            val ratio = value / amp
            if (ratio < -1.0 || ratio > 1.0) return
            val phi = atan2(q, p)
            val d = acos(ratio)
            for (a in listOf(phi + d, phi - d)) cuts += ((a % TWO_PI) + TWO_PI) % TWO_PI
        }
        solve(u.x, v.x, vis.left - c.x)
        solve(u.x, v.x, vis.right - c.x)
        solve(u.y, v.y, vis.top - c.y)
        solve(u.y, v.y, vis.bottom - c.y)
        if (cuts.isEmpty()) return null
        cuts.sort()
        val n = cuts.size
        val start = DoubleArray(n) { cuts[it] }
        val len = DoubleArray(n) { i -> if (i + 1 < n) cuts[i + 1] - cuts[i] else cuts[0] + TWO_PI - cuts[i] }
        val inside = BooleanArray(n) { i -> len[i] > 0.0 && contains(vis, at(start[i] + len[i] / 2)) }
        if (inside.all { it }) return 0.0
        // The longest run of arcs in a row that are in (around the circle), from an arc that follows one that is out.
        val first = (0 until n).first { !inside[(it - 1 + n) % n] }
        var bestStart = 0.0
        var bestLen = -1.0
        var runStart = 0.0
        var runLen = -1.0
        for (j in 0 until n) {
            val i = (first + j) % n
            if (inside[i]) {
                if (runLen < 0.0) { runStart = start[i]; runLen = 0.0 }
                runLen += len[i]
                if (runLen > bestLen) { bestStart = runStart; bestLen = runLen }
            } else {
                runLen = -1.0
            }
        }
        if (bestLen > 0.0) return bestStart + bestLen / 2
        // Only touching: a crossing whose point is on the rectangle.
        return cuts.firstOrNull { onVisible(vis, at(it)) }
    }

    /**
     * (Review round 1, finding 4) The radius range, local units, that keeps a circle's ring crossing the picture's visible
     * part when its centre is not on it: from the local distance of the visible part's nearest point to that of its
     * farthest corner (the visible part inset by the handle's touch radius). Null when the centre is on the visible part (the R1 cap, [maxRadius], applies) or it is not known.
     */
    private fun visibleRadiusRange(affine: Affine): ClosedFloatingPointRange<Double>? {
        val k = affine then host.sourceToScreen
        val vis = visiblePicture()
        if (vis.isEmpty || contains(vis, k.mapPoint(Vec2.ZERO))) return null
        val inv = k.inverse() ?: return null
        // Taken on the visible part inset by the handle's touch radius (at most a quarter of a side), so at either end of the
        // range an arc of the ring stays in sight, not only a point touching a corner.
        val e = minOf(HANDLE_TOUCH_DP * density(), vis.width / 4, vis.height / 4)
        val r = RectD(vis.left + e, vis.top + e, vis.right - e, vis.bottom - e)
        val corners = listOf(Vec2(r.left, r.top), Vec2(r.right, r.top), Vec2(r.right, r.bottom), Vec2(r.left, r.bottom)).map { inv.mapPoint(it) }
        val far = corners.maxOf { it.length }
        // The centre (local origin) is outside the visible part's image, a parallelogram: the nearest point is on an edge.
        var near = Double.POSITIVE_INFINITY
        for (i in 0 until 4) {
            val a = corners[i]
            val b = corners[(i + 1) % 4]
            val ab = b - a
            val l2 = ab.x * ab.x + ab.y * ab.y
            val t = if (l2 <= 0.0) 0.0 else (-(a.x * ab.x + a.y * ab.y) / l2).coerceIn(0.0, 1.0)
            near = minOf(near, (a + ab * t).length)
        }
        return near..far
    }

    /**
     * (v1.1 fix R1) The largest radius, local units, a circle with this affine may have: at least one of the handle's four
     * places stays on the picture's visible part (on the whole picture on screen when the centre is not on the visible part),
     * so the ring crosses the picture where it can be seen, tapped and resized. Infinite when the centre is off the picture.
     */
    fun maxRadius(affine: Affine): Double {
        val k = affine then host.sourceToScreen
        val c = k.mapPoint(Vec2.ZERO)
        val vis = visiblePicture()
        val r = if (contains(vis, c)) vis else host.pictureOnScreen
        if (!contains(r, c)) return Double.POSITIVE_INFINITY
        var best = 0.0
        for (dir in listOf(Vec2(1.0, 0.0), Vec2(-1.0, 0.0), Vec2(0.0, 1.0), Vec2(0.0, -1.0))) {
            val v = k.mapPoint(dir) - c // the screen step of one local unit along this direction
            var t = Double.POSITIVE_INFINITY
            if (v.x > 1e-12) t = minOf(t, (r.right - c.x) / v.x)
            if (v.x < -1e-12) t = minOf(t, (r.left - c.x) / v.x)
            if (v.y > 1e-12) t = minOf(t, (r.bottom - c.y) / v.y)
            if (v.y < -1e-12) t = minOf(t, (r.top - c.y) / v.y)
            if (t.isFinite()) best = maxOf(best, t)
        }
        return if (best > 0.0) best else Double.POSITIVE_INFINITY
    }

    private fun contains(r: RectD, p: Vec2): Boolean = p.x >= r.left && p.x <= r.right && p.y >= r.top && p.y <= r.bottom

    // ------------------------------------------------------------------ which mark a tap takes (v1.1 fixes, P 2.1, 2.2)

    /** The ring's distance from a screen point, screen px (0 inside a filled circle). */
    private fun ringDistance(m: Mark.Circle, at: Vec2): Double {
        val k = m.affine then host.sourceToScreen
        val d = (k.inverse() ?: return Double.POSITIVE_INFINITY).mapPoint(at).length
        return if (m.filled) maxOf(0.0, d - MarkGeometry.circleOuter(m)) * k.meanScale else kotlin.math.abs(d - m.radius) * k.meanScale
    }

    private fun screenRadius(m: Mark.Circle): Double = m.radius * (m.affine then host.sourceToScreen).meanScale

    /**
     * The mark a tap at a point touches directly: the topmost hit, except that when it is an outline circle, of the outline
     * rings hit there the nearest ring wins, then the smaller (P 2.2: where two rings cross, the one aimed at).
     */
    fun directHit(marks: List<Mark>, at: Vec2): Long? {
        val s = host.sourceToScreen
        val top = hitTest(marks, s, at) ?: return null
        val m = marks.firstOrNull { it.id == top }
        if (m !is Mark.Circle || m.filled) return top
        val rings = marks.filterIsInstance<Mark.Circle>().filter { !it.filled && hitTest(listOf(it), s, at) == it.id }
        return rings.reversed().minWithOrNull(compareBy<Mark.Circle>({ ringDistance(it, at) }, { screenRadius(it) }))?.id ?: top
    }

    /** The smallest outline circle whose ring a point lies inside (topmost on a tie), or null (P 2.1, R1). */
    fun insideRing(marks: List<Mark>, at: Vec2): Long? {
        val s = host.sourceToScreen
        return marks.filterIsInstance<Mark.Circle>().filter { c ->
            !c.filled && ((c.affine then s).inverse()?.mapPoint(at)?.length ?: Double.POSITIVE_INFINITY) <= c.radius
        }.reversed().minByOrNull { screenRadius(it) }?.id
    }

    /** The resize handle of a circle on screen. */
    fun circleHandle(m: Mark.Circle): Vec2 = ringPoint(m, handleAngle(m))

    /**
     * The selected circle's handle on screen, or null when no circle is selected. Placed by the committed circle; [live]
     * puts it on the shown circle's ring at the same angle, so the drawn handle follows a resize or a move as it happens.
     */
    fun handle(live: Boolean = false): Vec2? {
        val c = selectedCircle() ?: return null
        val a = handleAngle(c)
        if (!live) return ringPoint(c, a)
        val shown = host.shown.marks.firstOrNull { it.id == c.id } as? Mark.Circle ?: c
        return ringPoint(shown, a)
    }

    private fun onHandle(at: Vec2): Boolean {
        val h = handle() ?: return false
        return (at - h).length <= HANDLE_TOUCH_DP * density()
    }

    // ------------------------------------------------------------------ the text rotate handle (ED-12)

    /** The selected committed text (typed content applied), or null; a new text being typed has no rotate handle. */
    fun selectedTextForRotate(): Mark.Text? {
        val d = state.draft
        if (d != null && d.isNew) return null
        if (state.selectedId == null) return null
        return selectedMark() as? Mark.Text
    }

    /**
     * The side [side] of a text's selection outline (0 top, 1 bottom, 2 right, 3 left, in the text's own terms, so it turns
     * with the text) as its two ends, and the outward unit direction of the stem (from the outline's centre through the
     * side's middle).
     */
    private fun outlineSide(m: Mark.Text, side: Int): Triple<Vec2, Vec2, Vec2> {
        val q = selectionQuad(m)
        val (a, b) = when (side) {
            0 -> q[0] to q[1]
            1 -> q[2] to q[3]
            2 -> q[1] to q[2]
            else -> q[3] to q[0]
        }
        val out = (a + b) * 0.5 - (q[0] + q[1] + q[2] + q[3]) * 0.25
        val len = out.length
        return Triple(a, b, if (len > 1e-9) out * (1.0 / len) else Vec2(0.0, -1.0))
    }

    /**
     * A text's rotate handle on [side] of its selection outline at [t] along it (0 to 1, 0.5 the middle): the stem's foot on
     * the side and the knob, a stem's length outward.
     */
    private fun rotateStemAt(m: Mark.Text, side: Int, t: Double = 0.5): Pair<Vec2, Vec2> {
        if (side == FREE_SIDE) {
            // The last fallback (review-11, finding 2): a knob kept in the text's own terms, its stem from the nearest point
            // of the outline.
            val local = freeKnob?.takeIf { it.first == m.id }?.second ?: return rotateStemAt(m, 0, 0.5)
            val knob = (m.affine then host.sourceToScreen).mapPoint(local)
            val q = selectionQuad(m)
            val foot = (0 until 4).map { nearestOnSegment(knob, q[it], q[(it + 1) % 4]) }.minByOrNull { (it - knob).length }!!
            return foot to knob
        }
        val (a, b, dir) = outlineSide(m, side)
        val foot = a + (b - a) * t
        return foot to foot + dir * (ROTATE_STEM_DP * density())
    }

    /**
     * (review-10, finding 2) Where along [side] the knob may sit inside [r]: the place nearest the side's middle on the
     * knob's line (the side moved out by the stem) clipped to [r], or null when that line misses [r].
     */
    private fun placeAlong(m: Mark.Text, side: Int, r: RectD): Double? {
        val (a0, b0) = rotateStemAt(m, side, 0.0).second to rotateStemAt(m, side, 1.0).second
        val d = b0 - a0
        var lo = 0.0
        var hi = 1.0
        // Liang-Barsky against the four sides of r.
        val ps = doubleArrayOf(-d.x, d.x, -d.y, d.y)
        val qs = doubleArrayOf(a0.x - r.left, r.right - a0.x, a0.y - r.top, r.bottom - a0.y)
        for (i in 0 until 4) {
            val p = ps[i]
            val q = qs[i]
            if (p == 0.0) {
                if (q < 0) return null
            } else {
                val k = q / p
                if (p < 0) lo = maxOf(lo, k) else hi = minOf(hi, k)
            }
        }
        if (lo > hi) return null
        return 0.5.coerceIn(lo, hi)
    }

    /**
     * The text, side and place along it of the last turn: after a turn the handle stays where the finger left it while that
     * is in sight.
     */
    private var lastTurn: Triple<Long, Int, Double>? = null

    /**
     * Where the handle sits, as (side, place along it): where this text's last turn left it when that is on the visible
     * picture (so the handle does not hop away from the finger after a lift); else the middle of the top, the
     * bottom, the right, the left, the first on the visible picture. When no middle is (zoomed and panned; review-10,
     * finding 2), the point of a side's knob line nearest its middle inside the visible picture inset by the handle's touch
     * radius (at most a quarter of a side), in the same order; then the same without the inset; the top's middle when no
     * side reaches the visible picture.
     */
    private fun rotatePlace(m: Mark.Text): Pair<Int, Double> {
        val vis = visiblePicture()
        val lt = lastTurn?.takeIf { it.first == m.id }
        if (lt != null && onVisible(vis, rotateStemAt(m, lt.second, lt.third).second)) return lt.second to lt.third
        val last = lt?.second
        val order = if (last != null) listOf(last) + (0 until 4).filter { it != last } else (0 until 4).toList()
        for (i in order) if (onVisible(vis, rotateStemAt(m, i).second)) return i to 0.5
        val ix = minOf(HANDLE_TOUCH_DP * density(), vis.width / 4)
        val iy = minOf(HANDLE_TOUCH_DP * density(), vis.height / 4)
        val inset = RectD(vis.left + ix, vis.top + iy, vis.right - ix, vis.bottom - iy)
        for (i in order) placeAlong(m, i, inset)?.let { return i to it }
        val e = ON_EDGE_PX
        val edge = RectD(vis.left - e, vis.top - e, vis.right + e, vis.bottom + e)
        for (i in order) placeAlong(m, i, edge)?.let { return i to it }
        // No side's knob line reaches the visible picture (a tall text zoomed in; review-11, finding 2): the top's knob
        // clamped into the visible picture, inset as above, kept in the text's own terms so it turns with the text.
        val top = rotateStemAt(m, 0, 0.5).second
        val clamped = Vec2(top.x.coerceIn(inset.left, maxOf(inset.left, inset.right)), top.y.coerceIn(inset.top, maxOf(inset.top, inset.bottom)))
        val inv = (m.affine then host.sourceToScreen).inverse() ?: return 0 to 0.5
        freeKnob = m.id to inv.mapPoint(clamped)
        return FREE_SIDE to 0.5
    }

    /** The last fallback's knob (text id, local point), set by [rotatePlace]. */
    private var freeKnob: Pair<Long, Vec2>? = null

    private fun nearestOnSegment(p: Vec2, a: Vec2, b: Vec2): Vec2 {
        val ab = b - a
        val l2 = ab.x * ab.x + ab.y * ab.y
        if (l2 < 1e-18) return a
        val k = (((p.x - a.x) * ab.x + (p.y - a.y) * ab.y) / l2).coerceIn(0.0, 1.0)
        return a + ab * k
    }

    /**
     * The selected text's rotate handle as (stem foot, knob) on screen, or null. During a turn the side and the place along
     * it stay the ones taken at its start; [live] puts it on the text as its outline is drawn ([outlinedMark]: the shown,
     * proposed text during a move or a turn), so the drawn stem and outline move and turn together.
     */
    fun rotateStem(live: Boolean = false): Pair<Vec2, Vec2>? {
        val m = selectedTextForRotate() ?: return null
        val g = gesture
        val (side, t) = if (g is Gesture.Rotate) g.side to g.t else rotatePlace(m)
        val shown = if (live) outlinedMark() as? Mark.Text ?: m else m
        return rotateStemAt(shown, side, t)
    }

    /** The rotate handle's knob on screen, or null when no committed text is selected. */
    fun rotateHandle(): Vec2? = rotateStem()?.second

    /** Whichever handle is shown (a circle's or a text's), for the back-gesture strip. */
    fun anyHandle(): Vec2? = handle() ?: rotateHandle()

    private fun onRotateHandle(at: Vec2): Boolean {
        val h = rotateHandle() ?: return false
        return (at - h).length <= HANDLE_TOUCH_DP * density()
    }

    /**
     * The selected mark as its outline (and a text's rotate stem) is drawn: during a gesture on it (a move, a turn, a
     * resize) the shown (proposed) mark, so the outline and the stem follow it together (review-10, finding 8).
     */
    fun outlinedMark(): Mark? {
        val m = selectedMark() ?: return null
        val g = gesture
        if (g !is Gesture.Rotate && g !is Gesture.Move && g !is Gesture.Resize) return m
        return host.shown.marks.firstOrNull { it.id == m.id } ?: m
    }

    /** The text of a turn at finger point [at]: turned on screen about its centre, its screen angle snapped to level. */
    private fun rotated(g: Gesture.Rotate, at: Vec2): Mark.Text {
        // The finger's turn about the centre wrapped into (-180, 180], so a path across the +-180 degree line (the left
        // knob's) is a small turn, not one of nearly 360 (review-11, finding 3).
        val alpha = snapLevel(g.alpha0 + wrapDeg(screenAngleDeg(at - g.centre) - g.beta0))
        val turn = wrapDeg(alpha - g.alpha0)
        // No turn (back at the start angle, or snapped to it): the text unchanged, so no history step (review-10, finding 3).
        if (kotlin.math.abs(turn) < NO_TURN_DEG) return g.mark
        val s = host.sourceToScreen
        val inv = s.inverse() ?: return g.mark
        return g.mark.copy(affine = positiveZeros(g.mark.affine then s then Affine.rotateDegrees(turn, g.centre.x, g.centre.y) then inv))
    }

    /** The picture on screen clipped to the viewport (the whole picture rectangle when the viewport is not known). */
    fun visiblePicture(): RectD {
        val r = host.pictureOnScreen
        val v = host.viewportSize
        if (v.isEmpty) return r
        return r.intersect(RectD(0.0, 0.0, v.width.toDouble(), v.height.toDouble())) ?: r
    }

    /** A new circle's radius on a tap, screen px: a tenth of the shorter side of the picture's visible part. */
    fun defaultCircleRadiusPx(): Double {
        val v = visiblePicture()
        return maxOf(DEFAULT_CIRCLE_FRACTION * minOf(v.width, v.height), MIN_RADIUS_DP * density())
    }

    private fun circleMark(placement: Affine, s: Double, radiusPx: Double): Mark.Circle {
        val st = state.style
        val w = SizeConversion.unitsToLocal(st.width, perUnit, placement)
        // Capped so the ring crosses the visible picture (v1.1 fix R1).
        return Mark.Circle(host.committed.nextMarkId(), placement, st.shapeColour, w, minOf(radiusPx * s, maxRadius(placement)), st.circleFilled)
    }

    /** A tap with Circle chosen and nothing selected: a circle of the default radius centred there, one entry. */
    private fun placeCircle(at: Vec2) {
        if (!inPicture(at)) return
        val s = host.sourceToScreen
        val a = SizeConversion.placement(s, at) ?: return
        host.commit(addMark(circleMark(a, SizeConversion.sourcePerScreen(s), defaultCircleRadiusPx())))
    }

    /** The radius a handle drag gives, local units: the start radius plus the change of the finger's distance from the centre. */
    private fun resizedRadius(g: Gesture.Resize, at: Vec2): Double {
        val r = g.mark.radius + ((at - g.centre).length - g.d0) / g.scale
        val minR = MIN_RADIUS_DP * density() / g.scale
        // A centre off the visible picture (review round 1, finding 4): the ring keeps crossing the visible picture.
        val range = visibleRadiusRange(g.mark.affine)
        if (range != null) return r.coerceIn(minOf(maxOf(range.start, minR), range.endInclusive), range.endInclusive)
        // At least the smallest radius; at most the radius whose ring still crosses the visible picture (v1.1 fix R1).
        return minOf(maxOf(r, minR), maxRadius(g.mark.affine))
    }

    /** Fill on or off: the style of new circles, and a selected circle restyled (one entry). */
    fun setFilled(filled: Boolean) {
        state = state.copy(style = state.style.copy(circleFilled = filled))
        restyle { m -> if (m is Mark.Circle) m.copy(filled = filled) else m }
    }

    /** Whether the fill row is shown: Circle chosen with nothing selected, or a circle selected. */
    val editsCircle: Boolean
        get() = when (val m = selectedMark()) {
            null -> state.kind == MarkKind.CIRCLE
            else -> m is Mark.Circle
        }

    /** Whether a screen point is on the picture (M-1: nothing is placed off it). */
    fun inPicture(p: Vec2): Boolean {
        val r = host.pictureOnScreen
        return p.x >= r.left && p.x <= r.right && p.y >= r.top && p.y <= r.bottom
    }

    /** A move's screen delta, shortened so that the mark's anchor (its local origin) stays on the picture (M-1). */
    private fun clampedDelta(m: Mark, d: Vec2): Vec2 {
        val r = host.pictureOnScreen
        val a = (m.affine then host.sourceToScreen).mapPoint(Vec2.ZERO)
        val to = Vec2((a.x + d.x).coerceIn(r.left, maxOf(r.left, r.right)), (a.y + d.y).coerceIn(r.top, maxOf(r.top, r.bottom)))
        return to - a
    }

    // ------------------------------------------------------------------ sizes (M-4)

    private val perUnit: Double get() = SizeConversion.sourcePerUnit(host.sourceSize)

    /** The size a mark shows in the picker: its stroke width, or a text's size, in size units, as a whole number. */
    fun sizeShown(m: Mark): Int {
        val local = if (m is Mark.Text) m.size else m.strokeWidth
        return SizeConversion.localToUnits(local, perUnit, m.affine).roundToInt()
    }

    // ------------------------------------------------------------------ pointer

    fun claim(at: Vec2): Boolean {
        // Where a finger came down on the rotate handle: a drag shorter than the touch slop arrives as a tap at the release,
        // and still turns the text (stranger 4, item 1).
        rotateDownAt = if (onRotateHandle(at)) at else null
        return onHandle(at) || rotateDownAt != null || onSelected(at) || state.kind != MarkKind.TEXT
    }

    /** The down position of a pointer that came down on the rotate handle (set by [claim]), until its tap or drag start. */
    private var rotateDownAt: Vec2? = null

    /**
     * A turn of the selected [text] begun at [at] on its handle: the side and place of the handle kept, typing not yet
     * committed committed first (as a move does: two actions, two entries); null when the text is gone.
     */
    private fun startRotate(text: Mark.Text, at: Vec2): Gesture.Rotate? {
        val (side, t) = rotatePlace(text)
        lastTurn = Triple(text.id, side, t)
        finishDraft()
        val m = committedMark(text.id) as? Mark.Text ?: return null
        val k = m.affine then host.sourceToScreen
        val c = k.mapPoint(Vec2.ZERO)
        return Gesture.Rotate(host.committed, m, c, screenAngleDeg(at - c), screenAngleDeg(k.mapVector(Vec2(1.0, 0.0))), side, t)
    }

    /** A turn's end: its document committed (one entry), unless it ends where it began (review-10, finding 3). */
    private fun endRotate(g: Gesture.Rotate, doc: EditDoc) {
        if (doc == g.start) {
            host.cancel()
            return
        }
        host.commit(doc)
        // The selected text's draft is the turned mark now (the UI's report of the commit would do the same later).
        val n = committedMark(g.mark.id) as? Mark.Text
        val d = state.draft
        if (n != null && d != null && !d.isNew && d.mark.id == n.id) state = state.copy(draft = TextDraft(n, isNew = false))
    }

    /**
     * (stranger 4, item 1) A finger that came down on the rotate handle and lifted before the touch slop, at least
     * [ROTATE_MIN_DP] away: the text turned by that short drag's own angle, one entry. True when it was such a turn.
     */
    private fun shortTurn(down: Vec2, at: Vec2): Boolean {
        val text = selectedTextForRotate() ?: return false
        if ((at - down).length < ROTATE_MIN_DP * density()) return false
        val g = startRotate(text, down) ?: return true
        endRotate(g, replace(g.start, rotated(g, at)))
        return true
    }

    /** Freehand strokes start at the finger (toolPointerInput's startImmediately). */
    val startImmediately: Boolean get() = state.kind == MarkKind.FREEHAND

    fun tap(at: Vec2) {
        val down = rotateDownAt
        rotateDownAt = null
        if (down != null && shortTurn(down, at)) return
        val d = state.draft
        if (d != null && d.isNew) {
            if (hitTest(listOf(d.mark), host.sourceToScreen, at) == d.mark.id && d.mark.content.isNotEmpty()) return
            finishDraft()
            return
        }
        val marks = withDraft(host.committed).marks
        val direct = directHit(marks, at)
        // Inside an outline circle's ring and on no mark: that circle (v1.1 fix, P 2.1), with every kind but Text, where a
        // tap there begins a text (a label inside a ring).
        val hit = direct ?: if (state.kind != MarkKind.TEXT) insideRing(marks, at) else null
        val sel = state.selectedId
        if (sel != null) {
            if (direct == sel || onHandle(at) || onRotateHandle(at)) return
            // Inside the selected mark's outline and on no other mark: the selection stays (M-3).
            if (direct == null && onSelected(at)) return
            finishDraft()
            if (hit != null && committedMark(hit) != null) select(hit) else deselect()
            return
        }
        if (hit != null) {
            select(hit)
            return
        }
        if (state.kind == MarkKind.TEXT) beginDraft(at)
        if (state.kind == MarkKind.CIRCLE) placeCircle(at)
    }

    fun dragStart(at: Vec2) {
        gesture = null
        val circle = selectedCircle()
        if (circle != null && onHandle(at)) {
            val k = circle.affine then host.sourceToScreen
            val c = k.mapPoint(Vec2.ZERO)
            gesture = Gesture.Resize(host.committed, circle, c, (at - c).length, k.meanScale)
            return
        }
        val text = selectedTextForRotate()
        if (text != null && onRotateHandle(at)) {
            // Kept for a lift before the slop: in the immediate-start mode (Freehand chosen) that arrives as a cancel and
            // a tap after this start (review-11, finding 11).
            rotateDownAt = at
            gesture = startRotate(text, at)
            return
        }
        rotateDownAt = null
        if (onDraft(at)) {
            gesture = Gesture.MoveDraft(state.draft!!.mark, at)
            return
        }
        if (onSelected(at)) {
            finishDraft()
            val id = state.selectedId ?: return
            val m = committedMark(id) ?: return
            gesture = Gesture.Move(host.committed, m, at)
            return
        }
        // A stroke, a line or an arrow starts on the picture or not at all (M-1).
        if (!inPicture(at)) return
        val s = host.sourceToScreen
        val a = SizeConversion.placement(s, at) ?: return
        val k = SizeConversion.sourcePerScreen(s)
        gesture = when (state.kind) {
            MarkKind.ARROW, MarkKind.LINE, MarkKind.CIRCLE -> Gesture.Shape(state.kind, at, a, k)
            MarkKind.FREEHAND -> Gesture.Stroke(at, a, k)
            MarkKind.TEXT -> null
        }
    }

    fun drag(at: Vec2, historical: List<Vec2> = emptyList()) {
        when (val g = gesture) {
            is Gesture.Move -> {
                val moved = SizeConversion.moved(g.mark.affine, host.sourceToScreen, clampedDelta(g.mark, at - g.at))
                val doc = replace(g.start, withAffine(g.mark, moved))
                g.proposed = doc
                host.propose(doc)
            }
            is Gesture.MoveDraft -> moveDraftTo(g.start.copy(affine = SizeConversion.moved(g.start.affine, host.sourceToScreen, clampedDelta(g.start, at - g.at))))
            is Gesture.Resize -> {
                val doc = replace(g.start, g.mark.copy(radius = resizedRadius(g, at)))
                g.proposed = doc
                host.propose(doc)
            }
            is Gesture.Rotate -> {
                val doc = replace(g.start, rotated(g, at))
                g.proposed = doc
                // Back at the start angle: nothing proposed (the committed text shows).
                if (doc == g.start) host.cancel() else host.propose(doc)
            }
            is Gesture.Shape -> {
                g.end = at
                if ((at - g.q).length >= minShapePx) {
                    leaveSelection()
                    g.proposed = true
                    host.propose(addMark(shapeMark(g)))
                } else if (g.proposed) {
                    g.proposed = false
                    host.cancel()
                }
            }
            is Gesture.Stroke -> {
                val spacing = POINT_SPACING_DP * density()
                for (p in historical) if (Thinning.farEnough(g.points.last(), p, spacing)) g.points += p
                if (Thinning.farEnough(g.points.last(), at, spacing)) g.points += at
                g.last = at
                if (g.points.size >= 2) {
                    leaveSelection()
                    g.proposed = true
                    host.propose(addMark(strokeMark(g, g.points)))
                }
            }
            null -> Unit
        }
    }

    fun dragEnd() {
        rotateDownAt = null
        val g = gesture ?: return
        gesture = null
        when (g) {
            is Gesture.Move -> g.proposed?.let { host.commit(it) }
            is Gesture.MoveDraft -> Unit
            is Gesture.Resize -> g.proposed?.let { host.commit(it) }
            is Gesture.Rotate -> g.proposed?.let { endRotate(g, it) }
            is Gesture.Shape -> if ((g.end - g.q).length >= minShapePx) {
                leaveSelection()
                host.commit(addMark(shapeMark(g)))
            } else {
                if (g.proposed) host.cancel()
                // A circle is centred where the finger came down; a short drag places it there as a tap would.
                tap(if (g.kind == MarkKind.CIRCLE) g.q else g.end)
            }
            is Gesture.Stroke -> {
                val pts = ArrayList(g.points)
                if (pts.last() != g.last) pts += g.last
                if (pts.size >= 2) {
                    val simple = Thinning.simplify(pts, SIMPLIFY_DP * density())
                    leaveSelection()
                    host.commit(addMark(strokeMark(g, simple)))
                } else {
                    if (g.proposed) host.cancel()
                    tap(g.q)
                }
            }
        }
    }

    /** A second finger, or the system took the pointer: nothing is committed. */
    fun cancel() {
        val g = gesture ?: return
        gesture = null
        if (g is Gesture.MoveDraft) {
            moveDraftTo(g.start)
            return
        }
        val live = when (g) {
            is Gesture.MoveDraft -> false
            is Gesture.Move -> g.proposed != null
            is Gesture.Resize -> g.proposed != null
            is Gesture.Rotate -> g.proposed != null
            is Gesture.Shape -> g.proposed
            is Gesture.Stroke -> g.proposed
        }
        if (live) reproposeOrCancel()
    }

    // ------------------------------------------------------------------ text

    /** Begins a new text at a screen point on the picture; off the picture nothing is placed (M-1). */
    fun beginDraft(at: Vec2) {
        if (!inPicture(at)) return
        val s = host.sourceToScreen
        val a = SizeConversion.placement(s, at) ?: return
        val st = state.style
        val size = SizeConversion.unitsToLocal(st.textSize, perUnit, a)
        val mark = Mark.Text(host.committed.nextMarkId(), a, st.textColour, 1.0, "", size, st.backing)
        state = state.copy(selectedId = null, draft = fitted(TextDraft(mark, isNew = true)))
        host.propose(withDraft(host.committed))
        onBeginText()
    }

    /** The text field changed. */
    fun editText(content: String) {
        val d = state.draft ?: return
        if (d.mark.content == content) return
        val nd = fitted(d.copy(mark = d.mark.copy(content = content)))
        state = state.copy(draft = nd)
        host.propose(withDraft(host.committed, nd))
    }

    /** Commits what is typed: a new text (nothing when empty), or the selected text's content (emptied: deleted). */
    fun finishDraft() {
        val d = state.draft ?: return
        if (d.isNew) {
            state = state.copy(draft = null)
            if (d.mark.content.isEmpty()) host.cancel() else host.commit(withDraft(host.committed, d))
            return
        }
        val now = committedMark(d.mark.id)
        if (now == null) {
            state = state.copy(draft = null, selectedId = null)
            return
        }
        if (now == d.mark) return
        if (d.mark.content.isEmpty()) {
            state = state.copy(draft = null, selectedId = null)
            host.commit(host.committed.copy(marks = host.committed.marks.filter { it.id != d.mark.id }))
        } else {
            host.commit(withDraft(host.committed, d))
        }
    }

    // ------------------------------------------------------------------ selection and controls

    fun select(id: Long) {
        val m = committedMark(id) ?: return
        state = state.copy(selectedId = id, draft = if (m is Mark.Text) TextDraft(m, isNew = false) else null)
    }

    fun deselect() {
        state = state.copy(selectedId = null, draft = null)
    }

    /** Done: commit what is pending and let go of the selection. */
    fun done() {
        finishDraft()
        deselect()
    }

    /** Delete the selected mark (one step), or drop a new text draft. */
    fun delete() {
        val d = state.draft
        if (d != null && d.isNew) {
            state = state.copy(draft = null)
            host.cancel()
            return
        }
        val id = state.selectedId ?: return
        state = state.copy(selectedId = null, draft = null)
        if (committedMark(id) != null) host.commit(host.committed.copy(marks = host.committed.marks.filter { it.id != id }))
        else host.cancel()
    }

    /**
     * Before an undo, a redo, a tool switch, a save, leaving: commit the text being typed, then let a selected text go, so no
     * draft outlives the moment and a later finishPending cannot commit a stale one (review R2, ED-6). The host may change
     * the document after this without a report reaching [onCommittedChanged] (an undo in the same snapshot).
     */
    fun finishPending() {
        if (gesture != null) cancel()
        finishDraft()
        val d = state.draft
        if (d != null && !d.isNew) deselect()
    }

    fun setKind(k: MarkKind) {
        if (k == state.kind && state.selectedId == null && state.draft == null) return
        finishDraft()
        state = state.copy(kind = k, selectedId = null, draft = null)
    }

    /**
     * The committed document changed (an undo, a redo, a commit): a selection whose mark is gone clears. A text's draft is
     * refreshed only when its content is the committed one's, so typing restored after a rotation is kept (PL-4).
     */
    fun onCommittedChanged(doc: EditDoc) {
        val id = state.selectedId ?: return
        val m = doc.marks.firstOrNull { it.id == id }
        if (m == null) {
            state = state.copy(selectedId = null, draft = null)
            return
        }
        val d = state.draft
        if (m is Mark.Text && d != null && !d.isNew && d.mark.id == id && d.mark.content == m.content) {
            if (d.mark != m) state = state.copy(draft = TextDraft(m, isNew = false))
        }
    }

    /** Whether the colour row and pickers act on a text (a draft, a selected text, or nothing selected with Text chosen). */
    val editsText: Boolean
        get() = when (val m = selectedMark()) {
            null -> state.kind == MarkKind.TEXT
            else -> m is Mark.Text
        }

    fun pickColour(c: Int) {
        val st = state.style
        val asText = editsText
        state = state.copy(style = if (asText) st.copy(textColour = c) else st.copy(shapeColour = c))
        restyle { m -> recolour(m, c) }
    }

    /** The slider moves: proposed. Size units, whole numbers. */
    fun setWidth(units: Double) {
        state = state.copy(style = state.style.copy(width = units))
        restyleLive { m -> if (m is Mark.Text) m else withWidth(m, SizeConversion.unitsToLocal(units, perUnit, m.affine)) }
    }

    fun setTextSize(units: Double) {
        state = state.copy(style = state.style.copy(textSize = units))
        restyleLive { m -> if (m is Mark.Text) m.copy(size = SizeConversion.unitsToLocal(units, perUnit, m.affine)) else m }
    }

    /** The slider is let go, or a preset chip was tapped: one commit. */
    fun sizeFinished() {
        val live = liveRestyle ?: return
        liveRestyle = null
        host.commit(live)
        val id = state.selectedId ?: return
        val m = committedMark(id)
        if (m is Mark.Text) state = state.copy(draft = TextDraft(m, isNew = false))
    }

    fun setBacking(b: Backing) {
        state = state.copy(style = state.style.copy(backing = b))
        restyle { m -> if (m is Mark.Text) m.copy(backing = b) else m }
    }

    private var liveRestyle: EditDoc? = null

    /** A restyle of the selection: a new draft is changed and re-proposed; a selected mark is committed once. */
    private fun restyle(f: (Mark) -> Mark) {
        val d = state.draft
        if (d != null && d.isNew) {
            val nd = fitted(d.copy(mark = f(d.mark) as Mark.Text))
            state = state.copy(draft = nd)
            host.propose(withDraft(host.committed, nd))
            return
        }
        val id = state.selectedId ?: return
        finishDraft()
        val m = committedMark(id) ?: return
        val n = f(m)
        if (n == m) return
        host.commit(replace(host.committed, n))
        if (n is Mark.Text) state = state.copy(draft = TextDraft(n, isNew = false))
    }

    private fun restyleLive(f: (Mark) -> Mark) {
        val d = state.draft
        if (d != null && d.isNew) {
            val nd = fitted(d.copy(mark = f(d.mark) as Mark.Text))
            state = state.copy(draft = nd)
            host.propose(withDraft(host.committed, nd))
            return
        }
        val id = state.selectedId ?: return
        if (liveRestyle == null) finishDraft()
        val m = committedMark(id) ?: return
        val doc = replace(host.committed, f(m))
        liveRestyle = doc
        host.propose(doc)
    }

    // ------------------------------------------------------------------ helpers

    private fun moveDraftTo(m: Mark.Text) {
        val d = state.draft ?: return
        if (!d.isNew) return
        val nd = d.copy(mark = d.mark.copy(affine = m.affine))
        state = state.copy(draft = nd)
        host.propose(withDraft(host.committed, nd))
    }

    private fun reproposeOrCancel() {
        val d = state.draft
        if (d != null && (d.isNew || committedMark(d.mark.id) != d.mark)) host.propose(withDraft(host.committed, d)) else host.cancel()
    }

    /** Drawing a new mark lets go of a selection (committing a pending edit first). */
    private fun leaveSelection() {
        if (state.selectedId == null && state.draft == null) return
        finishDraft()
        deselect()
    }

    private fun addMark(m: Mark): EditDoc = host.committed.copy(marks = host.committed.marks + m)

    private fun shapeMark(g: Gesture.Shape): Mark {
        // A circle dragged out from its centre: the ring follows the finger.
        if (g.kind == MarkKind.CIRCLE) return circleMark(g.placement, g.s, (g.end - g.q).length)
        val id = host.committed.nextMarkId()
        val end = (g.end - g.q) * g.s
        val w = SizeConversion.unitsToLocal(state.style.width, perUnit, g.placement)
        val c = state.style.shapeColour
        return if (g.kind == MarkKind.ARROW) Mark.Arrow(id, g.placement, c, w, Vec2.ZERO, end) else Mark.Line(id, g.placement, c, w, Vec2.ZERO, end)
    }

    private fun strokeMark(g: Gesture.Stroke, screen: List<Vec2>): Mark {
        val id = host.committed.nextMarkId()
        val w = SizeConversion.unitsToLocal(state.style.width, perUnit, g.placement)
        return Mark.Freehand(id, g.placement, state.style.shapeColour, w, screen.map { (it - g.q) * g.s })
    }

    companion object {
        const val MIN_SHAPE_DP: Double = 12.0
        const val POINT_SPACING_DP: Double = 1.5
        const val SIMPLIFY_DP: Double = 0.5
        const val STROKE_TOLERANCE_DP: Double = 16.0
        const val TEXT_TOLERANCE_DP: Double = 8.0
        const val SELECTION_PAD_DP: Double = 4.0

        /** (ED-8) A tapped circle's radius: this fraction of the shorter side of the picture's visible part. */
        const val DEFAULT_CIRCLE_FRACTION: Double = 0.1

        /** (ED-8) The smallest radius a handle drag leaves, on screen. */
        const val MIN_RADIUS_DP: Double = 6.0

        /** (ED-8) How far from the handle's centre a finger still takes the handle. */
        const val HANDLE_TOUCH_DP: Double = 24.0

        /** (ED-8) The handle as drawn: its radius. */
        const val HANDLE_DRAWN_DP: Double = 9.0

        /** (ED-12) The rotate handle's stem, from the middle of the outline's edge to the knob's centre. */
        const val ROTATE_STEM_DP: Double = 28.0

        /** (ED-12, stranger 4) A finger on the rotate handle that moves less than this before lifting is a tap, not a turn. */
        const val ROTATE_MIN_DP: Double = 2.0

        /** (ED-12) A turned text's screen angle within this many degrees of a multiple of 90 is set to it exactly. */
        const val ROTATE_SNAP_DEG: Double = 4.0

        /** The screen angle of a vector, degrees (y down: clockwise on screen is positive, as Affine.rotateDegrees). */
        fun screenAngleDeg(v: Vec2): Double = Math.toDegrees(atan2(v.y, v.x))

        /** An angle in degrees wrapped into (-180, 180]. */
        fun wrapDeg(d: Double): Double {
            var r = d % 360.0
            if (r <= -180.0) r += 360.0
            if (r > 180.0) r -= 360.0
            return r
        }

        /** [rotatePlace]'s side for the last fallback, a knob kept in the text's own terms. */
        private const val FREE_SIDE: Int = 4

        /** An angle snapped to the nearest multiple of 90 degrees when within [within] of it. */
        fun snapLevel(deg: Double, within: Double = ROTATE_SNAP_DEG): Double {
            val m = Math.round(deg / 90.0) * 90.0
            return if (kotlin.math.abs(deg - m) <= within) m else deg
        }

        /** (review-10, finding 3) A turn smaller than this, degrees, is no turn: the text is left as it was. */
        const val NO_TURN_DEG: Double = 1e-6

        /** An affine with every -0.0 written +0.0 (data-class equality tells them apart; review-10, finding 3). */
        fun positiveZeros(a: Affine): Affine = Affine(a.sx + 0.0, a.kx + 0.0, a.tx + 0.0, a.ky + 0.0, a.sy + 0.0, a.ty + 0.0)

        /** How far outside the visible picture a handle place may lie and still count as on it (rounding), screen px. */
        const val ON_EDGE_PX: Double = 0.5

        /** The handle's four preferred places, local angles: +x, -x, +y, -y (the order they are tried in). */
        private val AXIS_ANGLES = listOf(0.0, PI, PI / 2, -PI / 2)
        private const val TWO_PI = 2 * PI

        fun replace(doc: EditDoc, m: Mark): EditDoc = doc.copy(marks = doc.marks.map { if (it.id == m.id) m else it })

        fun withAffine(m: Mark, a: Affine): Mark = when (m) {
            is Mark.Line -> m.copy(affine = a)
            is Mark.Arrow -> m.copy(affine = a)
            is Mark.Freehand -> m.copy(affine = a)
            is Mark.Text -> m.copy(affine = a)
            is Mark.Circle -> m.copy(affine = a)
        }

        fun recolour(m: Mark, c: Int): Mark = when (m) {
            is Mark.Line -> m.copy(colour = c)
            is Mark.Arrow -> m.copy(colour = c)
            is Mark.Freehand -> m.copy(colour = c)
            is Mark.Text -> m.copy(colour = c)
            is Mark.Circle -> m.copy(colour = c)
        }

        fun withWidth(m: Mark, w: Double): Mark = when (m) {
            is Mark.Line -> m.copy(strokeWidth = w)
            is Mark.Arrow -> m.copy(strokeWidth = w)
            is Mark.Freehand -> m.copy(strokeWidth = w)
            is Mark.Text -> m
            is Mark.Circle -> m.copy(strokeWidth = w)
        }
    }
}
