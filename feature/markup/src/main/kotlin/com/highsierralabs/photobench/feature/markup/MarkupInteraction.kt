package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Argb
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.Vec2

enum class MarkKind { TEXT, ARROW, LINE, FREEHAND }

/** The style new marks get; a restyle of a selected mark also becomes it. Sizes in dp on screen. */
data class MarkupStyle(
    val shapeColour: Int = DEFAULT_SHAPE_COLOUR,
    val widthDp: Double = 4.0,
    val textColour: Int = Argb.WHITE,
    val textSizeDp: Double = 28.0,
    val backing: Backing = Backing.OUTLINE,
) {
    companion object {
        const val DEFAULT_SHAPE_COLOUR: Int = 0xFFE53935.toInt()
    }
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
    /** A text draft has begun: the UI focuses the text field. */
    private val onBeginText: () -> Unit = {},
) {
    var state: ToolState
        get() = store.state
        private set(v) { store.state = v }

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

    private fun onDraft(at: Vec2): Boolean {
        val d = state.draft ?: return false
        if (!d.isNew || d.mark.content.isEmpty()) return false
        return hitTest(listOf(d.mark), host.sourceToScreen, at) == d.mark.id
    }

    private fun onSelected(at: Vec2): Boolean {
        if (onDraft(at)) return true
        val id = state.selectedId ?: return false
        val m = selectedMark() ?: return false
        return hitTest(listOf(m), host.sourceToScreen, at) == id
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
                val moved = SizeConversion.moved(g.mark.affine, host.sourceToScreen, at - g.at)
                val doc = replace(g.start, withAffine(g.mark, moved))
                g.proposed = doc
                host.propose(doc)
            }
            is Gesture.MoveDraft -> moveDraftTo(g.start.copy(affine = SizeConversion.moved(g.start.affine, host.sourceToScreen, at - g.at)))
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
            is Gesture.Move -> g.proposed?.let { host.commit(it) }
            is Gesture.MoveDraft -> Unit
            is Gesture.Shape -> if ((g.end - g.q).length >= minShapePx) {
                leaveSelection()
                host.commit(addMark(shapeMark(g)))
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
            is Gesture.Shape -> g.proposed
            is Gesture.Stroke -> g.proposed
        }
        if (live) reproposeOrCancel()
    }

    // ------------------------------------------------------------------ text

    fun beginDraft(at: Vec2) {
        val s = host.sourceToScreen
        val a = SizeConversion.placement(s, at) ?: return
        val st = state.style
        val size = SizeConversion.dpToLocalAtPlacement(st.textSizeDp, density(), s)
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

    /** The committed document changed (an undo, a redo, a commit): a selection whose mark is gone clears. */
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

    /** The slider moves: proposed. */
    fun setWidth(dp: Double) {
        state = state.copy(style = state.style.copy(widthDp = dp))
        restyleLive { m -> if (m is Mark.Text) m else withWidth(m, SizeConversion.dpToLocal(dp, density(), m.affine, host.sourceToScreen)) }
    }

    fun setTextSize(dp: Double) {
        state = state.copy(style = state.style.copy(textSizeDp = dp))
        restyleLive { m -> if (m is Mark.Text) m.copy(size = SizeConversion.dpToLocal(dp, density(), m.affine, host.sourceToScreen)) else m }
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
        host.commit(replace(host.committed, n))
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
        val w = state.style.widthDp * density() * g.s
        val c = state.style.shapeColour
        return if (g.kind == MarkKind.ARROW) Mark.Arrow(id, g.placement, c, w, Vec2.ZERO, end) else Mark.Line(id, g.placement, c, w, Vec2.ZERO, end)
    }

    private fun strokeMark(g: Gesture.Stroke, screen: List<Vec2>): Mark {
        val id = host.committed.nextMarkId()
        val w = state.style.widthDp * density() * g.s
        return Mark.Freehand(id, g.placement, state.style.shapeColour, w, screen.map { (it - g.q) * g.s })
    }

    companion object {
        const val MIN_SHAPE_DP: Double = 12.0
        const val POINT_SPACING_DP: Double = 1.5
        const val SIMPLIFY_DP: Double = 0.5
        const val STROKE_TOLERANCE_DP: Double = 16.0
        const val TEXT_TOLERANCE_DP: Double = 8.0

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
