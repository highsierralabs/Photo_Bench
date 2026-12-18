package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Argb
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.roundToInt

enum class MarkKind { TEXT, ARROW, LINE, FREEHAND }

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
    val sourceToScreen: Affine

    /** The picture (the output rectangle) on screen: no mark is placed, or moved, with its anchor outside it. */
    val pictureOnScreen: RectD

    /** The source's size, the base of the size units. */
    val sourceSize: IntSize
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
        val local = if (m is Mark.Text && m.content.isEmpty()) {
            RectD(-0.3 * m.size, -0.625 * m.size, 0.3 * m.size, 0.625 * m.size)
        } else {
            localBounds(m)
        }
        return MarkHitTest.quad(MarkGeometry.grow(local, SELECTION_PAD_DP * density() / k.meanScale), k)
    }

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

    fun claim(at: Vec2): Boolean = onSelected(at) || state.kind != MarkKind.TEXT

    /** Freehand strokes start at the finger (toolPointerInput's startImmediately). */
    val startImmediately: Boolean get() = state.kind == MarkKind.FREEHAND

    fun tap(at: Vec2) {
        val d = state.draft
        if (d != null && d.isNew) {
            if (hitTest(listOf(d.mark), host.sourceToScreen, at) == d.mark.id && d.mark.content.isNotEmpty()) return
            finishDraft()
            return
        }
        val hit = hitTest(withDraft(host.committed).marks, host.sourceToScreen, at)
        val sel = state.selectedId
        if (sel != null) {
            if (hit == sel) return
            // Inside the selected mark's outline and on no other mark: the selection stays (M-3).
            if (hit == null && onSelected(at)) return
            finishDraft()
            if (hit != null && committedMark(hit) != null) select(hit) else deselect()
            return
        }
        if (hit != null) {
            select(hit)
            return
        }
        if (state.kind == MarkKind.TEXT) beginDraft(at)
    }

    fun dragStart(at: Vec2) {
        gesture = null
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
            MarkKind.ARROW, MarkKind.LINE -> Gesture.Shape(state.kind, at, a, k)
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
        val g = gesture ?: return
        gesture = null
        when (g) {
            is Gesture.Move -> g.proposed?.let { commit(it) }
            is Gesture.MoveDraft -> Unit
            is Gesture.Shape -> if ((g.end - g.q).length >= minShapePx) {
                leaveSelection()
                commit(addMark(shapeMark(g)))
            } else {
                if (g.proposed) host.cancel()
                tap(g.end)
            }
            is Gesture.Stroke -> {
                val pts = ArrayList(g.points)
                if (pts.last() != g.last) pts += g.last
                if (pts.size >= 2) {
                    val simple = Thinning.simplify(pts, SIMPLIFY_DP * density())
                    leaveSelection()
                    commit(addMark(strokeMark(g, simple)))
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
        state = state.copy(selectedId = null, draft = TextDraft(mark, isNew = true))
        host.propose(withDraft(host.committed))
        onBeginText()
    }

    /** The text field changed. */
    fun editText(content: String) {
        val d = state.draft ?: return
        if (d.mark.content == content) return
        val nd = d.copy(mark = d.mark.copy(content = content))
        state = state.copy(draft = nd)
        host.propose(withDraft(host.committed, nd))
    }

    /** Commits what is typed: a new text (nothing when empty), or the selected text's content (emptied: deleted). */
    fun finishDraft() {
        val d = state.draft ?: return
        if (d.isNew) {
            state = state.copy(draft = null)
            if (d.mark.content.isEmpty()) host.cancel() else commit(withDraft(host.committed, d))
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
            commit(host.committed.copy(marks = host.committed.marks.filter { it.id != d.mark.id }))
        } else {
            commit(withDraft(host.committed, d))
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
        if (committedMark(id) != null) commit(host.committed.copy(marks = host.committed.marks.filter { it.id != id }))
        else host.cancel()
    }

    /** Before an undo, a redo, a tool switch, a save, leaving: commit the text being typed. */
    fun finishPending() {
        if (gesture != null) cancel()
        finishDraft()
    }

    fun setKind(k: MarkKind) {
        if (k == state.kind && state.selectedId == null && state.draft == null) return
        finishDraft()
        state = state.copy(kind = k, selectedId = null, draft = null)
    }

    /**
     * The committed document changed (an undo, a redo, a commit): a selection whose mark is gone clears. Under a selected
     * text the draft becomes the committed mark, so the field shows what the picture shows and a later finishPending commits
     * nothing (review R2, ED-6). Only for a commit of this tool's own, reported after typing went on, is typed content kept.
     */
    fun onCommittedChanged(doc: EditDoc) {
        val own = lastOwnCommit != null && doc == lastOwnCommit
        lastOwnCommit = null
        val id = state.selectedId ?: return
        val m = doc.marks.firstOrNull { it.id == id }
        if (m == null) {
            state = state.copy(selectedId = null, draft = null)
            return
        }
        val d = state.draft
        if (m is Mark.Text && d != null && !d.isNew && d.mark.id == id && d.mark != m) {
            if (!own || d.mark.content == m.content) state = state.copy(draft = TextDraft(m, isNew = false))
        }
    }

    /** The last document this tool committed and [onCommittedChanged] has not yet seen. */
    private var lastOwnCommit: EditDoc? = null

    private fun commit(doc: EditDoc) {
        lastOwnCommit = doc
        host.commit(doc)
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
        commit(live)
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
            val nd = d.copy(mark = f(d.mark) as Mark.Text)
            state = state.copy(draft = nd)
            host.propose(withDraft(host.committed, nd))
            return
        }
        val id = state.selectedId ?: return
        finishDraft()
        val m = committedMark(id) ?: return
        val n = f(m)
        if (n == m) return
        commit(replace(host.committed, n))
        if (n is Mark.Text) state = state.copy(draft = TextDraft(n, isNew = false))
    }

    private fun restyleLive(f: (Mark) -> Mark) {
        val d = state.draft
        if (d != null && d.isNew) {
            val nd = d.copy(mark = f(d.mark) as Mark.Text)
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

        fun replace(doc: EditDoc, m: Mark): EditDoc = doc.copy(marks = doc.marks.map { if (it.id == m.id) m else it })

        fun withAffine(m: Mark, a: Affine): Mark = when (m) {
            is Mark.Line -> m.copy(affine = a)
            is Mark.Arrow -> m.copy(affine = a)
            is Mark.Freehand -> m.copy(affine = a)
            is Mark.Text -> m.copy(affine = a)
        }

        fun recolour(m: Mark, c: Int): Mark = when (m) {
            is Mark.Line -> m.copy(colour = c)
            is Mark.Arrow -> m.copy(colour = c)
            is Mark.Freehand -> m.copy(colour = c)
            is Mark.Text -> m.copy(colour = c)
        }

        fun withWidth(m: Mark, w: Double): Mark = when (m) {
            is Mark.Line -> m.copy(strokeWidth = w)
            is Mark.Arrow -> m.copy(strokeWidth = w)
            is Mark.Freehand -> m.copy(strokeWidth = w)
            is Mark.Text -> m
        }
    }
}
