package com.highsierralabs.photobench.feature.blur

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.highsierralabs.photobench.contracts.ToolHost
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverGeometry
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.feature.blur.BlurGeometry.has
import com.highsierralabs.photobench.feature.blur.BlurGeometry.inset
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A line shown over the picture for a moment. */
internal enum class BlurNotice {
    /** A drag that enclosed too little (BL-2): nothing was added. */
    TOO_SMALL,

    /** A tap with Freehand chosen, where there is no area. */
    DRAW_ROUND,
}

/** What the controls show: the selected area's settings, or what the next area gets. Equal while an area only moves. */
internal data class PanelState(
    val selected: Boolean,
    /** The selected area's kind, or the kind chosen for the next one. */
    val kind: CoverKind,
    val style: BlurStyle,
    /** Of the picture's long side; meaningful only with a selection. */
    val sizeShare: Double,
    /** The Size slider's least for this area, a share as [sizeShare] is. */
    val sizeLeast: Double,
    /** Long side over short side; meaningful only for a selected oval or bar. */
    val length: Double,
)

/**
 * The blur tool's behaviour (BL-2 to BL-5) as a state machine over the callbacks of ui/common's `toolPointerInput` (screen
 * px) and the controls' actions. It talks to the editor only through [ToolHost]: `propose` while a gesture or a slider is
 * live, one `commit` when it ends, `cancel` when it is dropped. The table of what a finger does is in plans/T15-blur.md §5.
 * Main thread.
 */
internal class BlurInteraction(
    private val host: ToolHost,
    private val store: BlurStateStore,
    private val memory: BlurMemory? = null,
    /** px per dp. */
    private val density: () -> Double,
) {
    var state: BlurState
        get() = store.state
        private set(v) {
            store.state = v
            memory?.last = v
        }

    private sealed interface Gesture {
        /** The selected area follows the finger, once it has gone past the touch slop. */
        class Move(val start: EditDoc, val cover: Cover, val at: Vec2) : Gesture {
            var armed = false
            var proposed: EditDoc? = null
        }

        /** [beta0]: the finger's angle about [centre] at the start; [alpha0]: the area's own. */
        class Turn(val start: EditDoc, val cover: Cover, val place: HandlePlace, val centre: Vec2, val beta0: Double, val alpha0: Double) : Gesture {
            var proposed: EditDoc? = null
        }

        /** [points] in source px, so a change of the view while drawing does not bend the line. */
        class Draw(val start: Vec2) : Gesture {
            val points = ArrayList<Vec2>()
            var last: Vec2 = start
            var far = false
        }
    }

    private var gesture by mutableStateOf<Gesture?>(null)
    private var drawTick by mutableIntStateOf(0)

    /** The document a slider is proposing. */
    private var live: EditDoc? = null

    /** The down position of a finger that landed on the handle, until the next down. */
    private var handleDownAt: Vec2? = null

    /** The area whose handle was turned last, and where the handle was left. */
    private var lastTurn: Pair<Long, HandlePlace>? = null

    /** The area whose Size slider moved last, and that slider's least. */
    private var lastLeast: Pair<Long, Double>? = null

    val isGestureLive: Boolean get() = gesture != null

    var notice by mutableStateOf<BlurNotice?>(null)
        private set

    /** Counts the notices, so that the same one twice is shown anew. */
    var noticeCount by mutableIntStateOf(0)
        private set

    private fun say(n: BlurNotice) {
        notice = n
        noticeCount++
    }

    fun clearNotice() {
        notice = null
    }

    private fun dp(v: Double): Double = v * density()
    private val handleGeometry get() = HandleGeometry(dp(BOX_PAD_DP), dp(STEM_DP), dp(TOUCH_DP))
    private val longSide: Int get() = max(host.sourceSize.width, host.sourceSize.height)

    // ------------------------------------------------------------------ what is there

    private fun committedCover(id: Long): Cover? = host.committed.covers.firstOrNull { it.id == id }

    /** The selected area as committed, or null (also when an undo has taken it away). */
    fun selectedCover(): Cover? = state.selectedId?.let { committedCover(it) }

    /** The selected area as shown now: the proposal while a gesture or a slider is live. */
    fun selectedShown(): Cover? {
        val c = selectedCover() ?: return null
        return host.shown.covers.firstOrNull { it.id == c.id } ?: c
    }

    fun panel(): PanelState {
        val c = selectedShown() ?: return PanelState(false, state.kind, state.style, 0.0, Limits.COVER_MIN_SIZE_SHARE, 1.0)
        return PanelState(true, c.kind, state.style.after(c.effect), BlurGeometry.sizePx(c) / longSide, leastShare(c), BlurGeometry.lengthOf(c))
    }

    /** Size's least: the usual one, or for an area drawn smaller than that the size it had, also after it was made larger. */
    private fun leastShare(c: Cover): Double {
        val kept = lastLeast?.takeIf { it.first == c.id }?.second ?: Limits.COVER_MIN_SIZE_SHARE
        return minOf(kept, Limits.COVER_MIN_SIZE_SHARE, BlurGeometry.sizePx(c) / longSide)
    }

    /** The output rectangle on the screen. */
    fun pictureOnScreen(): RectD = host.frameToScreen.mapRect(RectD.of(host.committed.outputPixelSize()))

    private fun viewport(): RectD = host.viewportSize.let { if (it.isEmpty) pictureOnScreen() else RectD.of(it) }

    private fun visiblePicture(): RectD = pictureOnScreen().let { it.intersect(viewport()) ?: it }

    /** True once a finger is drawing an outline; the selection is not drawn then. */
    val isDrawing: Boolean get() = (gesture as? Gesture.Draw)?.let { drawTick; it.far } ?: false

    /** The outline being drawn, screen px, or null; read in a draw lambda. */
    fun drawnOutline(): List<Vec2>? {
        if (!isDrawing) return null
        val g = gesture as? Gesture.Draw ?: return null
        val s = host.sourceToScreen
        return g.points.map { s.mapPoint(it) }
    }

    // ------------------------------------------------------------------ the rotate handle

    private fun placeOf(c: Cover): HandlePlace {
        val g = gesture
        if (g is Gesture.Turn) return g.place
        return handleGeometry.place(c, host.sourceToScreen, visiblePicture(), viewport(), lastTurn?.takeIf { it.first == c.id }?.second)
    }

    /** The knob's centre by the committed document (it stands still during a gesture), or null when nothing is selected. */
    fun handle(): Vec2? = selectedCover()?.let { handleGeometry.knob(it, host.sourceToScreen, placeOf(it)) }

    /** The knob on [shown], the selected area as drawn, for the overlay. */
    fun knobOn(shown: Cover): Vec2? = selectedCover()?.let { handleGeometry.knob(shown, host.sourceToScreen, placeOf(it)) }

    private fun onHandle(at: Vec2): Boolean = handle()?.let { (at - it).length <= dp(TOUCH_DP) } ?: false

    // ------------------------------------------------------------------ hit tests

    private fun toSource(at: Vec2): Vec2? = host.sourceToScreen.inverse()?.mapPoint(at)

    /** The topmost area under a screen point (D-43: every Solid above the others, then the later made), or null. */
    private fun areaAt(at: Vec2): Cover? {
        val p = toSource(at) ?: return null
        return CoverGeometry.paintOrder(host.committed.covers).lastOrNull { CoverGeometry.contains(it, p) }
    }

    /** The topmost area too small on the screen to be hit surely, whose centre is within a touch target of the point. */
    private fun smallAreaNear(at: Vec2): Cover? {
        val s = host.sourceToScreen
        return CoverGeometry.paintOrder(host.committed.covers).lastOrNull {
            2 * min(it.halfWidth, it.halfHeight) * s.meanScale < dp(2 * TOUCH_DP) && (s.mapPoint(it.centre) - at).length <= dp(TOUCH_DP)
        }
    }

    /**
     * On the selected area, for a drag: inside its outline, close round it, or near its centre, which gives a small area a whole
     * touch target. The centre counts only where the area is: that of a U lies in the open.
     */
    private fun onSelected(at: Vec2): Boolean {
        val c = selectedCover() ?: return false
        val p = toSource(at) ?: return false
        if (CoverGeometry.contains(c, p)) return true
        val s = host.sourceToScreen
        val outline = CoverGeometry.sourceOutline(c)
        fun closeTo(q: Vec2) = (s.mapPoint(BlurGeometry.nearestOnOutline(outline, q)) - s.mapPoint(q)).length <= dp(BODY_SPARE_DP)
        if ((s.mapPoint(c.centre) - at).length <= dp(TOUCH_DP) && (CoverGeometry.contains(c, c.centre) || closeTo(c.centre))) return true
        return closeTo(p)
    }

    // ------------------------------------------------------------------ pointer

    /** With Freehand chosen, drawing starts at the finger, not after the slop. */
    val startImmediately: Boolean get() = state.kind == CoverKind.FREEHAND

    fun claim(at: Vec2): Boolean {
        val on = onHandle(at)
        handleDownAt = if (on) at else null
        return on || state.kind == CoverKind.FREEHAND || onSelected(at)
    }

    fun tap(at: Vec2) {
        sliderFinished()
        val down = handleDownAt
        handleDownAt = null
        if (down != null && shortTurn(down, at)) return
        if (onHandle(at)) return
        areaAt(at)?.let { select(it.id); return }
        if (onSelected(at)) return
        smallAreaNear(at)?.let { select(it.id); return }
        // Away from every area: with one selected the tap only lets go of it, whichever kind is chosen; the next one places.
        when {
            selectedCover() != null || !pictureOnScreen().has(at) -> deselect()
            state.kind == CoverKind.FREEHAND -> say(BlurNotice.DRAW_ROUND)
            else -> place(at)
        }
    }

    private fun place(at: Vec2) {
        val centre = toSource(at) ?: return
        val s = host.sourceToScreen
        val vis = visiblePicture()
        add(
            BlurGeometry.newShape(
                host.committed.nextCoverId(), state.kind, centre, min(vis.width, vis.height) / s.meanScale, longSide, s, state.style.toEffect(),
            ),
        )
    }

    private fun add(c: Cover) {
        clearNotice()
        lastLeast = null // an undone area's id is given again
        host.commit(host.committed.copy(covers = host.committed.covers + c))
        select(c.id)
    }

    fun dragStart(at: Vec2) {
        sliderFinished()
        val c = selectedCover()
        gesture = when {
            c != null && onHandle(at) -> startTurn(c, at)
            c != null && onSelected(at) -> Gesture.Move(host.committed, c, at)
            state.kind == CoverKind.FREEHAND -> Gesture.Draw(at).also { g -> toSource(at)?.let { g.points += it } }
            else -> null
        }
    }

    fun drag(at: Vec2, historical: List<Vec2> = emptyList()) {
        when (val g = gesture) {
            is Gesture.Move -> {
                if (!g.armed && (at - g.at).length < dp(SLOP_DP)) return
                g.armed = true
                g.proposed = proposeCover(g.start, moved(g.cover, at - g.at))
            }
            is Gesture.Turn -> g.proposed = proposeCover(g.start, turned(g, at))
            is Gesture.Draw -> {
                val inv = host.sourceToScreen.inverse() ?: return
                for (p in historical + at) {
                    if ((p - g.last).length < dp(POINT_SPACING_DP)) continue
                    g.points += inv.mapPoint(p)
                    g.last = p
                }
                if (!g.far && (at - g.start).length >= dp(SLOP_DP)) {
                    g.far = true
                    clearNotice()
                }
                drawTick++
            }
            null -> Unit
        }
    }

    fun dragEnd() {
        val g = gesture ?: return
        gesture = null
        when (g) {
            is Gesture.Move -> endWith(g.start, g.proposed)
            is Gesture.Turn -> endTurn(g, g.proposed)
            is Gesture.Draw -> endDraw(g)
        }
    }

    /** A second finger, or the system took the pointer: nothing is committed, and the selection stays. */
    fun cancel() {
        val g = gesture ?: return
        gesture = null
        if (g !is Gesture.Draw) host.cancel()
    }

    /** Shows [c] in [start]; an area back where it was is shown as committed. */
    private fun proposeCover(start: EditDoc, c: Cover): EditDoc {
        val doc = replace(start, c)
        if (doc == start) host.cancel() else host.propose(doc)
        return doc
    }

    /** One step, or none when nothing changed. */
    private fun endWith(start: EditDoc, doc: EditDoc?) {
        if (doc == null || doc == start) host.cancel() else host.commit(doc)
    }

    // ------------------------------------------------------------------ moving

    /**
     * The area moved by a screen delta, shortened so that it can be reached again: its centre stays on the picture, and so
     * does a point of its body (a freehand outline can lie away from its own centre). A point that is off the picture
     * already (a crop came later) may stay where it is, but goes no farther.
     */
    private fun moved(c: Cover, delta: Vec2): Cover {
        val s = host.sourceToScreen
        val inv = s.inverse() ?: return c
        val r = pictureOnScreen()
        val centre = s.mapPoint(c.centre)
        var d = shortened(centre, delta, r)
        if (c.kind == CoverKind.FREEHAND && !CoverGeometry.contains(c, c.centre)) {
            val body = s.mapPoint(BlurGeometry.nearestOnOutline(CoverGeometry.sourceOutline(c), c.centre))
            d = shortened(body, d, r.inset(dp(BODY_SPARE_DP)))
        }
        if (d.x == 0.0 && d.y == 0.0) return c
        return c.copy(centre = BlurGeometry.positive(inv.mapPoint(centre + d)))
    }

    private fun shortened(p: Vec2, d: Vec2, r: RectD): Vec2 = Vec2(
        d.x.coerceIn(min(0.0, r.left - p.x), max(0.0, r.right - p.x)),
        d.y.coerceIn(min(0.0, r.top - p.y), max(0.0, r.bottom - p.y)),
    )

    // ------------------------------------------------------------------ turning

    private fun startTurn(c: Cover, at: Vec2): Gesture.Turn {
        val s = host.sourceToScreen
        val centre = s.mapPoint(c.centre)
        return Gesture.Turn(host.committed, c, placeOf(c), centre, BlurGeometry.angleDeg(at - centre), BlurGeometry.screenAngle(c, s))
    }

    /** The area turned with the finger about its centre, its screen angle snapped to level (BL-4, ED-12). */
    private fun turned(g: Gesture.Turn, at: Vec2): Cover {
        // Wrapped, so that a finger crossing the +-180 degree line makes a small turn and not one of nearly 360.
        val by = CoverGeometry.wrapDegrees(BlurGeometry.angleDeg(at - g.centre) - g.beta0)
        val to = BlurGeometry.snapLevel(g.alpha0 + by)
        if (abs(CoverGeometry.wrapDegrees(to - g.alpha0)) < NO_TURN_DEG) return g.cover
        return BlurGeometry.withScreenAngle(g.cover, host.sourceToScreen, to)
    }

    private fun endTurn(g: Gesture.Turn, doc: EditDoc?) {
        lastTurn = g.cover.id to g.place
        endWith(g.start, doc)
    }

    /** A finger that came down on the handle and lifted before the slop, yet moved: that little turn, one step. */
    private fun shortTurn(down: Vec2, at: Vec2): Boolean {
        val c = selectedCover() ?: return false
        if ((at - down).length < dp(SHORT_TURN_DP)) return false
        val g = startTurn(c, down)
        endTurn(g, replace(g.start, turned(g, at)))
        return true
    }

    // ------------------------------------------------------------------ drawing

    /** The long side of the part of the picture in sight, source px: what a drawn outline is judged against, as a new shape's size is. */
    private fun longSideInSight(): Int =
        visiblePicture().let { (max(it.width, it.height) / host.sourceToScreen.meanScale).roundToInt().coerceIn(1, longSide) }

    /** The outline closed (BL-2): cut to the picture, made an area and selected; or nothing, and a word about it. */
    private fun endDraw(g: Gesture.Draw) {
        val s = host.sourceToScreen
        val inv = s.inverse() ?: return
        val onPicture = BlurGeometry.clipToRect(g.points.map { s.mapPoint(it) }, pictureOnScreen()).map { inv.mapPoint(it) }
        val c = CoverGeometry.freehand(host.committed.nextCoverId(), onPicture, longSideInSight(), state.style.toEffect())
        if (c == null) say(BlurNotice.TOO_SMALL) else add(c)
    }

    // ------------------------------------------------------------------ selection and controls

    fun select(id: Long) {
        if (committedCover(id) != null && state.selectedId != id) state = state.copy(selectedId = id)
    }

    fun deselect() {
        if (state.selectedId != null) state = state.copy(selectedId = null)
    }

    /** Done: lets the selection go. */
    fun done() {
        finishPending()
        deselect()
    }

    fun delete() {
        finishPending()
        val c = selectedCover()
        deselect()
        if (c != null) host.commit(host.committed.copy(covers = host.committed.covers.filter { it.id != c.id }))
    }

    /** What the next area will be. The controls offer it while nothing is selected. */
    fun setKind(k: CoverKind) {
        finishPending()
        clearNotice()
        state = state.copy(kind = k, selectedId = null)
    }

    /**
     * The selected area takes the effect, with its own strength (or the last one) or the last colour; else the next area does.
     * The effect the selected area has already changes nothing.
     */
    fun setEffect(kind: EffectKind) {
        finishPending()
        if (selectedCover()?.effect?.effectKind == kind) return
        val own = (selectedCover()?.effect as? CoverEffect.Graded)?.strength
        val style = state.style.copy(effect = kind)
        restyle(if (own != null && kind != EffectKind.SOLID) style.copy(strength = own) else style)
    }

    fun setColour(argb: Int) {
        finishPending()
        restyle(state.style.copy(effect = EffectKind.SOLID, colour = argb))
    }

    private fun restyle(style: BlurStyle) {
        if (style != state.style) state = state.copy(style = style)
        val c = selectedCover() ?: return
        endWith(host.committed, replace(host.committed, c.copy(effect = style.toEffect())))
    }

    /** The Strength slider moves. */
    fun setStrength(strength: Int) {
        if (isGestureLive) return
        val effect = selectedCover()?.effect
        if (effect is CoverEffect.Solid) return
        val v = strength.coerceIn(Limits.COVER_STRENGTH_MIN, Limits.COVER_STRENGTH_MAX)
        val style = (if (effect != null) state.style.after(effect) else state.style).copy(strength = v)
        if (style != state.style) state = state.copy(style = style)
        slide { it.copy(effect = style.toEffect()) }
    }

    /** The Size slider moves; [share] of the picture's long side. */
    fun setSize(share: Double) = slide {
        val least = leastShare(it)
        lastLeast = it.id to least
        BlurGeometry.withSize(it, share, longSide, least)
    }

    /** The Length slider moves. */
    fun setLength(length: Double) = slide { BlurGeometry.withLength(it, length) }

    /** Always from the committed area, so nothing adds up while a slider goes to and fro. */
    private fun slide(f: (Cover) -> Cover) {
        if (isGestureLive) return
        val c = selectedCover() ?: return
        live = proposeCover(host.committed, f(c))
    }

    /** A slider was let go: one step. */
    fun sliderFinished() {
        val doc = live ?: return
        live = null
        endWith(host.committed, doc)
    }

    /** Before an undo, a redo, a tool switch, a save, leaving: a gesture is dropped, a slider's value is kept. */
    fun finishPending() {
        cancel()
        sliderFinished()
    }

    /** The committed document changed: a selection whose area is gone (an undo, a Reset) is let go. */
    fun onCommittedChanged(doc: EditDoc) {
        val id = state.selectedId ?: return
        if (doc.covers.none { it.id == id }) deselect()
    }

    companion object {
        /** How far from the knob's centre a finger still takes it; also half the least touch target of a small area. */
        const val TOUCH_DP: Double = 24.0
        const val KNOB_DP: Double = 9.0
        const val STEM_DP: Double = 28.0

        /** Between an area's box and its handle's stem. */
        const val BOX_PAD_DP: Double = 4.0

        /** How far outside its outline the selected area can still be taken by a finger. */
        const val BODY_SPARE_DP: Double = 12.0

        /** As Android's touch slop: less than this is a tap. */
        const val SLOP_DP: Double = 8.0
        const val POINT_SPACING_DP: Double = 1.5
        const val SHORT_TURN_DP: Double = 2.0
        private const val NO_TURN_DEG: Double = 1e-6

        fun replace(doc: EditDoc, c: Cover): EditDoc = doc.copy(covers = doc.covers.map { if (it.id == c.id) c else it })
    }
}
