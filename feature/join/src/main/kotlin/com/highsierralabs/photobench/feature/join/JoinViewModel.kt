package com.highsierralabs.photobench.feature.join

import android.net.Uri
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

    /** How many handles have no room on screen (R1): above 0 the screen says to zoom in. */
    internal var handlesDropped by mutableIntStateOf(0)

    /** One message at a time for the snackbar, shown once (J-4). */
    internal val messages = MessageSlot()

    /** Previews by stored file key. */
    internal val previews = mutableStateMapOf<String, Preview>()
    private val loading = HashSet<String>()

    /** Which cell a Replace is for, kept here so a result after a rotation still applies to it. */
    internal var pendingReplace: String? = null

    /** The handle drag in progress, if any (its start layout is the viewport's frame meanwhile). */
    internal var trimDrag by mutableStateOf<TrimDrag?>(null)
    internal var fillDrag: FillDrag? = null
    internal var dragStartAt: Vec2 = Vec2.ZERO

    /** For device tests: the last map from frame canvas px to viewport px, and the viewport's offset in the window. */
    @Volatile internal var lastContentToScreen: Affine = Affine.IDENTITY
    @Volatile internal var viewportOrigin: Vec2 = Vec2.ZERO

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

    internal val display: Display
        get() {
            val live = layoutOf(shown)
            val d = trimDrag ?: return Display(live, live, Affine.IDENTITY)
            return Display(d.startLayout, live, liveToStart(d.startLayout, live, d.cell, d.edge))
        }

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

    internal fun undo() {
        cancelGesture()
        setHistory(historyState.undo())
    }

    internal fun redo() {
        cancelGesture()
        setHistory(historyState.redo())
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

    /** Reset is offered when it would change something, and not while the "Trim empty space" panel is open or measuring. */
    internal val canReset: Boolean get() = historyState.canReset && panel == null && !applying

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
        if (applying) return
        onNext(history.value.present)
    }

    internal fun cancelGesture() {
        proposal = null
        trimDrag = null
        fillDrag = null
        lift = null
    }

    // ---- actions ----

    internal fun select(index: Int?) {
        selectedId = index?.let { shown.cells.getOrNull(it)?.id }
        if (index == null) swapMode = false
    }

    internal fun startSwap() {
        if (selectedId != null) swapMode = true
    }

    internal fun cancelSwap() {
        swapMode = false
    }

    /** In swap mode: the selected cell and the tapped one exchange places. */
    internal fun swapWith(index: Int) {
        val i = selectedIndex ?: return
        swapMode = false
        if (index == i) return
        commit(JoinReducer.swap(committed, i, index))
    }

    internal fun move(from: Int, to: Int) = commit(JoinReducer.move(committed, from, to))

    internal fun removeSelected() {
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
        val i = selectedIndex ?: return
        commit(JoinReducer.resetCrop(committed, i))
    }

    internal fun setLayout(g: JoinGrid) = commit(JoinReducer.setLayout(committed, g))
    internal fun setMode(m: GridMode) = commit(JoinReducer.setMode(committed, m))
    internal fun setBackground(argb: Int) = commit(JoinReducer.setBackground(committed, argb))
    internal fun setBorder(on: Boolean) = commit(JoinReducer.setBorder(committed, on))

    /** The gap slider moving: a proposal only. */
    internal fun previewGap(gap: Int) {
        proposal = JoinReducer.setGap(committed, gap)
    }

    /** The slider released. */
    internal fun commitProposal() {
        proposal?.let { commit(it) }
    }

    private fun switchNote(g: JoinGrid, n: Int) = "Layout changed to ${JoinReducer.layoutName(g)} for $n pictures"

    /** Results of the Add picker (in order) or of the Replace picker (the first is used). nameOf gives a display name. */
    internal fun onPicked(uris: List<Uri>, replace: Boolean, nameOf: (Uri) -> String?) {
        if (uris.isEmpty()) {
            if (replace) pendingReplace = null
            return
        }
        val target = if (replace) pendingReplace else null
        if (replace) pendingReplace = null
        if (replace && target == null) return
        viewModelScope.launch {
            val opened = ArrayList<SourceRef.File>()
            val refusals = ArrayList<String>()
            for (u in if (replace) uris.take(1) else uris) {
                when (val r = services.imaging.open(u, services.session)) {
                    is OpenResult.Opened -> opened += r.ref
                    else -> refusals += JoinStart.refusalMessage(nameOf(u), r)
                }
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
