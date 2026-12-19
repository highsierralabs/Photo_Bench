package com.highsierralabs.photobench.feature.join

import android.net.Uri
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.contracts.Services
import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.Seam
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.join.seams
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.Pixels
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the viewport fits (frame), what is drawn (drawn) and the map from drawn canvas px to frame canvas px. */
internal data class Display(val frame: JoinLayout, val drawn: JoinLayout, val drawnToFrame: Affine)

/** A reorder in progress: the lifted cell, the finger (viewport px) and the place under it (-1: none). */
internal data class Lift(val index: Int, val at: Vec2, val target: Int)

/** The "Trim empty space" panel's state (JN-7). */
internal data class EmptyPanel(
    val tolerance: Int = Limits.EMPTY_TOLERANCE,
    val loading: Boolean = true,
    val bands: List<FoundBand> = emptyList(),
    /** An index into seams(doc, layout), chosen by a tap. */
    val seam: Int? = null,
    /** "Refining 2 of 5" while applying. */
    val progress: String? = null,
    val summary: String = "Looking for blank margins...",
)

/** How long the move hint shows (v1.1 fixes, R1). */
internal const val MOVE_HINT_MS: Long = 2500L

/**
 * The join screen's state (plan §4). [history] changes only on a commit (finger up, slider released, a button), never per
 * frame; in-progress values are a proposal held outside it. Survives rotation; after process death the app builds a new one
 * from the restored history (D-28) and the previews reload.
 */
class JoinViewModel internal constructor(internal val services: Services, initial: History<JoinDoc>) : ViewModel() {
    private val _history = MutableStateFlow(initial)

    /** Every committed change, for the app to persist (PL-4, D-28). */
    val history: StateFlow<History<JoinDoc>> = _history.asStateFlow()

    internal var historyState by mutableStateOf(initial)
        private set

    /** A value in progress (a drag, a slider being moved); null when none. */
    internal var proposal by mutableStateOf<JoinDoc?>(null)

    internal val committed: JoinDoc get() = historyState.present
    internal val shown: JoinDoc get() = proposal ?: historyState.present

    internal var selectedId by mutableStateOf<String?>(null)
    internal var swapMode by mutableStateOf(false)
    internal var lift by mutableStateOf<Lift?>(null)
    internal var panel by mutableStateOf<EmptyPanel?>(null)
    internal var hintShown by mutableStateOf(false)
    internal var showHint by mutableStateOf(false)
        private set
    private var hintJob: Job? = null

    /**
     * The move hint, once per screen (v1.1 fixes, R1): shown for [MOVE_HINT_MS]. The timer runs in this view model's scope,
     * not the screen's, so leaving the screen meanwhile (Next to the editor) cannot leave it on (v1.3 review, finding 4).
     */
    internal fun flashMoveHint() {
        if (hintShown || locked) return
        hintShown = true
        showHint = true
        hintJob?.cancel()
        hintJob = viewModelScope.launch {
            delay(MOVE_HINT_MS)
            showHint = false
        }
    }

    /** The hint goes the moment a cut starts: it would cover the cut's X and checkmark (finding 4). */
    private fun clearHint() {
        hintJob?.cancel()
        hintJob = null
        showHint = false
    }

    /** How many handles have no room on screen (R1): above 0 the screen says to zoom in. */
    internal var handlesDropped by mutableIntStateOf(0)

    /** One message at a time for the snackbar, shown once (J-4). */
    internal val messages = MessageSlot()

    /** Previews by stored file key. */
    internal val previews = mutableStateMapOf<String, Preview>()
    private val loading = HashSet<String>()

    /** Which cell a Replace is for, kept here so a result after a rotation still applies to it. */
    internal var pendingReplace: String? = null

    /**
     * The cut (JN-9, v1.2): made by a drag on a trim handle (seam, end, or the selected picture's four), shown as a shade on
     * the committed layout, applied by the checkmark ([applyCut]) or dropped by the X, Back or Undo ([dropCut]). Not in the
     * history: it survives rotation (this view model) and is gone after process death. Set from the drag's start (with
     * nothing cut yet) to the X or the checkmark; one at a time.
     */
    internal var cut by mutableStateOf<PendingCut?>(null)
        private set

    /** The drag of [cut] in progress (the finger is down), or null. */
    internal var cutDrag by mutableStateOf<CutDrag?>(null)
        private set

    /** The cut as it was before the drag in progress (null for a new cut): what a cancelled drag returns to. */
    private var cutBefore: PendingCut? = null

    /** For the loupe (part 2): the finger in viewport px while a cut is dragged, else null. Read it in the draw phase. */
    internal var cutFinger by mutableStateOf<Vec2?>(null)

    /**
     * While a cut is being made or waits for X or the checkmark, the actions that change the join or leave the screen are
     * refused here and disabled on screen; Undo and Back drop the cut. Derived, so a finger move recomposes nothing.
     */
    internal val locked: Boolean by derivedStateOf { cut != null }

    /** A cut waits for X or the checkmark (the finger is up): the two buttons show. */
    internal val cutWaiting: Boolean by derivedStateOf { cut != null && cutDrag == null }

    internal var fillDrag: FillDrag? = null
    internal var dragStartAt: Vec2 = Vec2.ZERO

    /** For device tests: the last map from frame canvas px to viewport px, and the viewport's offset in the window. */
    @Volatile internal var lastContentToScreen: Affine = Affine.IDENTITY
    @Volatile internal var viewportOrigin: Vec2 = Vec2.ZERO

    /** For device tests: the loupe's centre in viewport px as last drawn (ED-11), null when no loupe is drawn. */
    @Volatile internal var loupeCentreX: Double = Double.NaN
    @Volatile internal var loupeCentreY: Double = Double.NaN

    /** The same as a point (made when read, so the draw phase allocates nothing: v1.2 review finding 12). */
    internal val lastLoupeCentre: Vec2? get() = loupeCentreX.let { x -> if (x.isNaN()) null else Vec2(x, loupeCentreY) }

    private var grids: Map<String, Pixels> = emptyMap()
    private var panelJob: Job? = null
    private var cachedDoc: JoinDoc? = null
    private var cachedLayout: JoinLayout? = null

    init {
        syncPreviews()
    }

    /** The capped layout of a doc (the screen's canvas, and what is saved), remembered for the last doc. */
    internal fun layoutOf(doc: JoinDoc): JoinLayout {
        if (doc == cachedDoc) cachedLayout?.let { return it }
        val l = layout(doc)
        cachedDoc = doc
        cachedLayout = l
        return l
    }

    /**
     * What the viewport shows. Since v1.2 (JN-9) a trim handle's drag changes no cell: the committed layout stays on screen
     * and the cut is a shade over it, so frame and drawn are one layout (a fill drag or the gap slider still show their
     * proposal live).
     */
    internal val display: Display
        get() {
            val live = layoutOf(shown)
            cachedDisplay?.let { if (it.drawn === live) return it }
            return Display(live, live, Affine.IDENTITY).also { cachedDisplay = it }
        }

    /** The last [display], kept while its layout is the same object (read every frame: finding 12). */
    private var cachedDisplay: Display? = null

    internal val selectedIndex: Int? get() = selectedId?.let { id -> shown.cells.indexOfFirst { it.id == id }.takeIf { it >= 0 } }

    // ---- commits ----

    internal fun commit(doc: JoinDoc, note: String? = null) {
        proposal = null
        val h = historyState.push(doc)
        if (h !== historyState) setHistory(h)
        if (note != null) say(note)
    }

    private fun setHistory(h: History<JoinDoc>) {
        historyState = h
        _history.value = h
        if (selectedId != null && h.present.cells.none { it.id == selectedId }) {
            selectedId = null
            swapMode = false
        }
        syncPreviews()
    }

    /** Undo; with a cut pending it drops the cut only (JN-9), the step before stays. */
    internal fun undo() {
        if (locked) {
            dropCut()
            return
        }
        cancelGesture()
        setHistory(historyState.undo())
    }

    internal fun redo() {
        if (locked) return
        cancelGesture()
        setHistory(historyState.redo())
    }

    /** Undo is offered when there is a step to undo or a cut to drop, and not while the "Trim empty space" panel is open. */
    internal val canUndo: Boolean get() = (historyState.canUndo || locked) && panel == null
    internal val canRedo: Boolean get() = historyState.canRedo && panel == null && !locked

    /** Next: not while Apply measures (R7) nor while a cut is pending (JN-9). */
    internal val canNext: Boolean get() = !applying && !locked

    /**
     * The Preview button (ED-10) is offered when this is true: a laid-out join, no pending cut (it shows the join as it
     * stands, architecture.md §12.1), the "Trim empty space" panel closed and nothing measuring.
     */
    internal val canPreview: Boolean get() = !locked && panel == null && !applying && !layoutOf(committed).canvas.isEmpty

    /**
     * The Preview page is open (ED-10). Held here only, not in saved state: a rotation keeps it open (back at fit), process
     * death forgets it (PL-4). Opening and closing change nothing in the join or its history.
     */
    internal var previewOpen by mutableStateOf(false)
        private set

    internal fun openPreview() {
        if (canPreview) previewOpen = true
    }

    internal fun closePreview() {
        previewOpen = false
    }

    private var editDocFor: JoinDoc? = null
    private var editDoc: EditDoc? = null

    /**
     * The committed join as a picture source with identity geometry: what Next hands the editor (JN-5, the app's
     * `SourceRef.Join(doc, layout(doc))`), what Preview shows and what the loupe's sharper detail is rendered from. Never the
     * pending cut. Cached per committed doc, so a drag sees one value.
     */
    internal fun joinEditDoc(): EditDoc {
        val doc = committed
        editDoc?.let { if (editDocFor == doc) return it }
        val e = EditDoc.unedited(SourceRef.Join(doc, layoutOf(doc)))
        editDocFor = doc
        editDoc = e
        return e
    }

    /** Back (the top bar's and the system's): with a cut pending it drops the cut and stays; else it leaves. */
    internal fun back(onBack: () -> Unit) {
        if (locked) dropCut() else onBack()
    }

    // ---- the cut (JN-9) ----

    /**
     * A finger took handle [h]; [anchor] is the handle's point on the edge as it stands, in canvas px of the committed
     * layout; [keepCanvasPx] the floor's share at this zoom ([HandlePlacement.keepCanvasPx]). With a cut pending only its
     * own handle can be taken (the others are hidden), and the drag starts from that cut. False when refused.
     */
    internal fun beginCut(h: JoinHandle, anchor: Vec2, keepCanvasPx: Double, density: Float): Boolean {
        if (panel != null || cutDrag != null || previewOpen || opening > 0) return false
        val doc = committed
        val c = doc.cells.getOrNull(h.cell) ?: return false
        val pending = cut
        if (pending != null && (pending.cellId != c.id || pending.edge != h.edge)) return false
        clearHint()
        cutBefore = pending
        cutDrag = CutDrag(doc, h.cell, h.edge, layoutOf(doc), keepCanvasPx, startTrim = pending?.trim)
        cut = pending ?: PendingCut(
            cellId = c.id, cell = h.cell, edge = h.edge, kind = h.kind,
            base = c.trim.of(h.edge), trim = c.trim.of(h.edge), anchor = anchor, lengthDp = h.lengthPx / density,
        )
        return true
    }

    /** The finger moved: totalDelta since the drag started, in canvas px of the committed layout along the edge's normal. */
    internal fun dragCut(totalDelta: Double) {
        val d = cutDrag ?: return
        val c = cut ?: return
        val t = d.update(totalDelta)
        if (t != c.trim) cut = c.copy(trim = t)
    }

    /** The finger lifted: the cut waits for X or the checkmark, or is gone when it cuts nothing (dragged back to the edge). */
    internal fun endCut() {
        if (cutDrag == null) return
        cutDrag = null
        cutBefore = null
        cutFinger = null
        if ((cut?.amount ?: 0) <= 0) cut = null
    }

    /** A second finger or the system took the drag: back to the cut as it was before this drag (none for a new cut). */
    private fun cancelCutDrag() {
        if (cutDrag == null) return
        cutDrag = null
        cutFinger = null
        cut = cutBefore
        cutBefore = null
    }

    /** The checkmark: the cut through the trim path as one history step; the layout closes up (JN-6). */
    internal fun applyCut() {
        val c = cut ?: return
        if (cutDrag != null) return
        cut = null
        cutBefore = null
        val next = c.applyTo(committed) ?: return
        commit(next)
    }

    /** The X, Back or Undo: the cut is dropped and the join is as it was. */
    internal fun dropCut() {
        cutDrag = null
        cutBefore = null
        cutFinger = null
        cut = null
    }

    /**
     * Reset (ED-9, v1.1): the join as it was first laid out (the history's first value: its pictures, order and layout) as
     * one step, which Undo takes back. Nothing is asked first. The stored files of pictures removed or replaced since are
     * still in the session (only a whole session's deletion removes them), so their previews reload as after an undo.
     */
    internal fun reset() {
        if (!canReset) return
        cancelGesture()
        setHistory(historyState.reset())
    }

    /**
     * Reset is offered when it would change something, and not while the "Trim empty space" panel is open or measuring, nor
     * while a cut is pending (JN-9).
     */
    internal val canReset: Boolean get() = historyState.canReset && panel == null && !applying && !locked

    internal fun say(text: String) = messages.say(text)

    /**
     * True while "Apply" refines the margins and has not committed yet (R7). Meanwhile Next is disabled and does nothing, so
     * the editor never gets the join without the trim that is about to land; every other change is out of reach while the
     * panel is open (no undo or redo, no main controls, no handles).
     */
    internal var applying by mutableStateOf(false)
        private set

    /** Next: hands the committed join to onNext (the app opens the editor on it, JN-5); nothing while [applying]. */
    internal fun next(onNext: (JoinDoc) -> Unit) {
        if (!canNext) return
        onNext(history.value.present)
    }

    /**
     * Home (ED-13, v1.3) is offered when this is true: as Next, not while a cut is pending or being dragged (JN-9) nor while
     * "Trim empty space" measures. The unsaved-changes question is the app's (T10); the screen only calls onHome.
     */
    internal val canHome: Boolean get() = !applying && !locked

    internal fun home(onHome: () -> Unit) {
        if (!canHome) return
        onHome()
    }

    /** Ends a gesture in progress: a proposal, a fill drag, a lift, and a cut's drag (back to the cut before it). */
    internal fun cancelGesture() {
        proposal = null
        fillDrag = null
        lift = null
        cancelCutDrag()
    }

    // ---- actions (each refused while a cut is pending, JN-9) ----

    internal fun select(index: Int?) {
        if (locked) return
        selectedId = index?.let { shown.cells.getOrNull(it)?.id }
        if (index == null) swapMode = false
    }

    internal fun startSwap() {
        if (locked) return
        if (selectedId != null) swapMode = true
    }

    internal fun cancelSwap() {
        swapMode = false
    }

    /** In swap mode: the selected cell and the tapped one exchange places. */
    internal fun swapWith(index: Int) {
        if (locked) return
        val i = selectedIndex ?: return
        swapMode = false
        if (index == i) return
        commit(JoinReducer.swap(committed, i, index))
    }

    internal fun move(from: Int, to: Int) {
        if (locked) return
        commit(JoinReducer.move(committed, from, to))
    }

    internal fun removeSelected() {
        if (locked) return
        val i = selectedIndex ?: return
        if (!JoinReducer.canRemove(committed)) {
            say("A join needs at least two pictures")
            return
        }
        val r = JoinReducer.remove(committed, i)
        selectedId = null
        swapMode = false
        commit(r.doc, r.layoutSwitchedTo?.let { switchNote(it, r.doc.cells.size) })
    }

    internal fun resetSelectedCrop() {
        if (locked) return
        val i = selectedIndex ?: return
        commit(JoinReducer.resetCrop(committed, i))
    }

    internal fun setLayout(g: JoinGrid) {
        if (!locked) commit(JoinReducer.setLayout(committed, g))
    }

    internal fun setMode(m: GridMode) {
        if (!locked) commit(JoinReducer.setMode(committed, m))
    }

    internal fun setBackground(argb: Int) {
        if (!locked) commit(JoinReducer.setBackground(committed, argb))
    }

    internal fun setBorder(on: Boolean) {
        if (!locked) commit(JoinReducer.setBorder(committed, on))
    }

    /** The gap slider moving: a proposal only. */
    internal fun previewGap(gap: Int) {
        if (locked) return
        proposal = JoinReducer.setGap(committed, gap)
    }

    /** The slider released. */
    internal fun commitProposal() {
        if (locked) {
            proposal = null
            return
        }
        proposal?.let { commit(it) }
    }

    /** A fill drag (the picture slides in its cell) starting; refused while a cut is pending. */
    internal fun beginFill(i: Int): Boolean {
        if (locked) return false
        fillDrag = FillDrag(committed, i, layoutOf(committed))
        return true
    }

    private fun switchNote(g: JoinGrid, n: Int) = "Layout changed to ${JoinReducer.layoutName(g)} for $n pictures"

    /** Results of the Add picker (in order) or of the Replace picker (the first is used). nameOf gives a display name. */
    internal fun onPicked(uris: List<Uri>, replace: Boolean, nameOf: (Uri) -> String?) =
        onPickedWith(uris, replace, { services.imaging.open(it, services.session) }, nameOf)

    /**
     * Add or Replace opening its pictures (JN-9, v1.2 review finding 2): no cut may start meanwhile ([beginCut] refuses), so the
     * pick never lands under a shade. Main thread.
     */
    internal var opening by mutableIntStateOf(0)
        private set

    /** [onPicked] with the opener given (a test opens without a Uri). */
    internal fun <T> onPickedWith(items: List<T>, replace: Boolean, open: suspend (T) -> OpenResult, nameOf: (T) -> String?) {
        if (items.isEmpty()) {
            if (replace) pendingReplace = null
            return
        }
        val target = if (replace) pendingReplace else null
        if (replace) pendingReplace = null
        if (replace && target == null) return
        opening++
        viewModelScope.launch {
            val opened = ArrayList<SourceRef.File>()
            val refusals = ArrayList<String>()
            try {
                for (u in if (replace) items.take(1) else items) {
                    when (val r = open(u)) {
                        is OpenResult.Opened -> opened += r.ref
                        else -> refusals += JoinStart.refusalMessage(nameOf(u), r)
                    }
                }
            } finally {
                opening--
            }
            if (locked) {
                // Not reachable from the screen (Add and Replace are off while a cut is pending, and no cut starts while
                // opening): refused all the same, so nothing commits under a shade.
                say(CUT_FIRST)
                return@launch
            }
            val doc = committed
            var note: String? = refusals.joinToString("\n").takeIf { it.isNotEmpty() }
            if (target != null) {
                val i = doc.cells.indexOfFirst { it.id == target }
                val ref = opened.firstOrNull()
                if (i >= 0 && ref != null) {
                    val next = JoinReducer.replace(doc, i, ref)
                    if (selectedId == target) selectedId = next.cells[i].id
                    commit(next)
                }
            } else if (opened.isNotEmpty()) {
                val r = JoinReducer.add(doc, opened)
                val switched = r.layoutSwitchedTo?.let { switchNote(it, r.doc.cells.size) }
                note = listOfNotNull(note, switched).joinToString("\n").takeIf { it.isNotEmpty() }
                commit(r.doc)
            }
            if (note != null) say(note)
        }
    }

    // ---- previews ----

    /** Preview long side per cell (plan §10): 1,536 px for up to 4 pictures, 1,024 for 5 to 9. */
    internal fun previewSide(n: Int): Int = if (n <= 4) 1536 else 1024

    private fun syncPreviews() {
        val doc = committed
        val keep = doc.cells.map { it.source.key }.toSet()
        for (k in previews.keys.toList()) if (k !in keep) previews.remove(k)?.release()
        val side = previewSide(doc.cells.size)
        for (c in doc.cells) {
            val key = c.source.key
            if (key in previews || key in loading) continue
            loading += key
            viewModelScope.launch {
                try {
                    val p = services.imaging.loadPreview(c.source, side)
                    if (key in committed.cells.map { it.source.key } && key !in previews) previews[key] = p else p.release()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Left as a neutral rectangle; the export reads the original anyway.
                } finally {
                    loading -= key
                }
            }
        }
    }

    // ---- trim empty space (JN-7) ----

    internal fun openPanel() {
        if (locked) return
        cancelGesture()
        selectedId = null
        swapMode = false
        panel = EmptyPanel()
        val doc = committed
        panelJob?.cancel()
        panelJob = viewModelScope.launch {
            val g = HashMap<String, Pixels>()
            try {
                for (c in doc.cells) g[c.id] = services.imaging.loadPixels(c.source, GRID_SIDE)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                panel = panel?.copy(loading = false, summary = "The pictures could not be read.")
                return@launch
            }
            grids = g
            detect(panel?.tolerance ?: Limits.EMPTY_TOLERANCE)
        }
    }

    internal fun setTolerance(t: Int) {
        val p = panel ?: return
        panel = p.copy(tolerance = t)
        if (!p.loading) detect(t)
    }

    private fun detect(tolerance: Int) {
        val doc = committed
        val l = layoutOf(doc)
        val bands = EmptySpaceFinder.detect(doc, l, grids, tolerance)
        val p = panel ?: return
        panel = p.copy(tolerance = tolerance, loading = false, bands = bands, summary = EmptySpaceFinder.summary(doc, l, bands, tolerance))
    }

    internal fun panelSeams(): List<Seam> = seams(committed, layoutOf(committed))

    internal fun selectSeam(index: Int?) {
        panel = panel?.copy(seam = index)
    }

    /** Refines and applies the bands of every seam (seam == null) or of one seam; one history entry; closes the panel. */
    internal fun applyBands(onlySeam: Int?) {
        val p = panel ?: return
        if (p.loading || p.progress != null) return
        val doc = committed
        val chosen = if (onlySeam == null) {
            p.bands
        } else {
            val s = panelSeams().getOrNull(onlySeam) ?: return
            p.bands.filter { (it.cell == s.a.cell && it.edge == s.a.edge) || (it.cell == s.b.cell && it.edge == s.b.edge) }
        }
        if (chosen.isEmpty()) return
        panelJob?.cancel()
        applying = true
        panelJob = viewModelScope.launch {
            try {
                val found = EmptySpaceFinder.refine(
                    doc, chosen, p.tolerance,
                    load = { ref, rect -> services.imaging.loadRegionPixels(ref, rect) },
                    progress = { k, n -> panel = panel?.copy(progress = "Measuring margin ${k + 1} of $n") },
                )
                closePanel()
                if (found.isEmpty()) say("No blank margins left to trim after a closer look.") else commit(JoinReducer.applyBands(doc, found))
            } finally {
                applying = false
            }
        }
    }

    internal fun closePanel() {
        panelJob?.cancel()
        panelJob = null
        // Also for a refinement cancelled before it started (its finally never runs); the commit that follows a refinement's
        // own closePanel() runs on the same main-thread turn, so Next cannot slip in between.
        applying = false
        panel = null
        grids = emptyMap()
    }

    override fun onCleared() {
        for (p in previews.values) p.release()
        previews.clear()
        grids = emptyMap()
    }

    companion object {
        /** The reduced copies' long side for detection (plan §10). */
        internal const val GRID_SIDE: Int = 512

        /** A pick that arrives while a cut waits (finding 2): refused with this note. */
        internal const val CUT_FIRST: String = "Apply or cancel the cut first"

        fun factory(services: Services, initial: History<JoinDoc>): ViewModelProvider.Factory = viewModelFactory {
            initializer { JoinViewModel(services, initial) }
        }
    }
}

/** The band of a found band as an edge strip of the cell's source rectangle, in source px. */
internal fun FoundBand.sourceStrip(doc: JoinDoc): com.highsierralabs.photobench.core.model.RectD? {
    val c = doc.cells.getOrNull(cell) ?: return null
    val r = EmptySpaceFinder.trimmedRect(c)
    val b = sourcePx.toDouble()
    return when (edge) {
        Edge.LEFT -> com.highsierralabs.photobench.core.model.RectD(r.left.toDouble(), r.top.toDouble(), r.left + b, r.bottom.toDouble())
        Edge.RIGHT -> com.highsierralabs.photobench.core.model.RectD(r.right - b, r.top.toDouble(), r.right.toDouble(), r.bottom.toDouble())
        Edge.TOP -> com.highsierralabs.photobench.core.model.RectD(r.left.toDouble(), r.top.toDouble(), r.right.toDouble(), r.top + b)
        Edge.BOTTOM -> com.highsierralabs.photobench.core.model.RectD(r.left.toDouble(), r.bottom - b, r.right.toDouble(), r.bottom.toDouble())
    }
}
