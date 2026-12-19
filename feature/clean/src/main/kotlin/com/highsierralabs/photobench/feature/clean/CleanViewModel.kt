package com.highsierralabs.photobench.feature.clean

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.contracts.Services
import com.highsierralabs.photobench.contracts.shareIntent
import com.highsierralabs.photobench.core.meta.MetaLister
import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.MetaListing
import com.highsierralabs.photobench.core.model.MetadataLister
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SessionCodec
import com.highsierralabs.photobench.core.model.SourceRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where an item is in a run. */
internal sealed interface RunState {
    /** Not in a run. */
    data object Idle : RunState
    data object Waiting : RunState
    data class Cleaning(val fraction: Float) : RunState
    data class Saved(val copy: CopyRecord) : RunState
    data class Failed(val reason: String) : RunState
}

/** One card. [info] is null while the picture is being read. */
internal data class CleanItem(
    val index: Int,
    val fallbackName: String,
    val info: ItemInfo?,
    val jpegCopy: Boolean,
    val run: RunState,
    /** The listing's flags for the summary's words (v1.1 fixes 1.9); null when no lister is bound or it could not read. */
    val detail: MetaDetail? = null,
    /**
     * (v1.3.3) Ticked for Clean. With more than one picture open the user can untick it; a picture with nothing to
     * remove starts unticked there ([startsIncluded]).
     */
    val included: Boolean = true,
) {
    /** The name the system gave, if any. */
    private val givenName: String? get() = info?.name ?: info?.ref?.displayName

    /** The system gave a real name (not none, not a bare number such as the Photo Picker's `277.jpg`). */
    val hasRealName: Boolean get() = !CleanFileName.isBare(givenName)

    /** The card's title: the real name, else "Picture N" by its place in the list (the thumbnail tells which, C-2). */
    val name: String get() = givenName?.takeIf { hasRealName } ?: fallbackName

    /** Its session copy can be shown in the metadata viewer (OUT-8): JPEG, PNG and WebP by the lister, HEIF by ExifInterface. */
    val viewable: Boolean get() = info?.ref?.format.let { it == PictureFormat.JPEG || it == PictureFormat.PNG || it == PictureFormat.WEBP || it == PictureFormat.HEIF }

    /** The (i) is offered: viewable, and the viewer would show something (not only "No metadata found."). */
    val showsInfo: Boolean get() = viewable && detail?.nothing != true

    /** A copy will be written for it by Clean. */
    val writes: Boolean get() = included && (info?.kind == ItemKind.LOSSLESS || (info?.kind == ItemKind.HEIC && jpegCopy))

    /**
     * (v1.3.3) The card offers its "Clean this picture" box: read, cleanable without a choice of its own (a HEIC has its
     * JPEG-copy box, which already says whether a copy is made) and not yet saved.
     */
    val choosable: Boolean get() = info?.kind == ItemKind.LOSSLESS && run !is RunState.Saved

    /** (v1.3.3) Its card says "Carries no metadata" or "Carries nothing to remove": the copy would lose nothing. */
    val nothingToRemove: Boolean get() = info?.kind == ItemKind.LOSSLESS && info.report?.let { (it.kinds - it.kept).isEmpty() } == true

    /** (v1.3.3) Where a card starts when the user has not chosen: unticked when it has nothing to remove and there is a box. */
    fun startsIncluded(choosing: Boolean): Boolean = !(choosing && nothingToRemove)
}

/**
 * The metadata viewer (OUT-8) for card [index]. [listing] is null while the file is read; [failed] when it could not be
 * read at all. Lives only in memory: no part of a listing is saved anywhere. toString carries counts, never a value.
 */
internal data class ViewerState(
    val index: Int,
    val name: String,
    val heic: Boolean,
    val listing: MetaListing? = null,
    val failed: Boolean = false,
)

internal data class CleanUiState(
    val items: List<CleanItem>,
    val running: Boolean = false,
    val stopping: Boolean = false,
    /** 1-based position of the running item in the run, and the run's length. */
    val runPosition: Int = 0,
    val runTotal: Int = 0,
) {
    val reading: Boolean get() = items.any { it.info == null }

    /** (v1.3.3) More than one picture is open, so each cleanable card can be left out of Clean. */
    val choosing: Boolean get() = items.size > 1

    /** What Clean would write: readable items not yet saved. */
    val toClean: List<Int> get() = items.filter { it.writes && it.run !is RunState.Saved }.map { it.index }

    val copies: List<CopyRecord> get() = items.mapNotNull { (it.run as? RunState.Saved)?.copy }

    /** An item that will be cleaned losslessly carries a gain map (a skipped one does not count). */
    val anyGainMap: Boolean get() = items.any { it.included && it.info?.kind == ItemKind.LOSSLESS && it.info.report?.kinds?.contains(MetaKind.HDR_GAIN_MAP) == true }

    /** A picture that can be copied has a real name, which the copy keeps (C-3: the notice says so). */
    val anyRealName: Boolean get() = items.any { it.included && (it.info?.kind == ItemKind.LOSSLESS || it.info?.kind == ItemKind.HEIC) && it.hasRealName }

    /** A picture that can be copied came with no real name (the Photo Picker's), so its copy gets a dated name. */
    val anyBareName: Boolean get() = items.any { it.included && (it.info?.kind == ItemKind.LOSSLESS || it.info?.kind == ItemKind.HEIC) && !it.hasRealName }

    /** The file-name notice for these pictures, or null (v1.1 fixes 1.6, 1.7). */
    val nameNotice: String? get() = MetaWording.nameNotice(anyRealName, anyBareName)
}

/**
 * The "Remove metadata" flow's state (T09 §4). Keeps in its SavedStateHandle the opened refs, the JPEG-copy choices, the
 * finished copies and the failures, so rotation and process death keep the list and the results. A clean that was running
 * when the process died is not resumed: its item shows its report again with Clean available (PL-4).
 */
class CleanViewModel internal constructor(
    private val handle: SavedStateHandle,
    private val inputs: List<CleanInput>,
    private val services: Services,
    private val engine: CleanEngine,
    /** The metadata viewer's lister for JPEG, PNG and WebP (T00 M9 seam); null: no viewer, no (i) on the cards. */
    private val lister: MetadataLister? = null,
    /** Where the viewer reads (IO; a test passes its own). */
    private val viewerDispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** (v1.3.2) The notes the user has dismissed, remembered across flows; the app's factory binds the preferences store. */
    private val notices: NoticeStore = NoticeStore.InMemory(),
) : ViewModel() {

    private val _dismissed = MutableStateFlow(notices.dismissed())

    /** The notes at the top of the list that are not to be shown again. */
    internal val dismissedNotices: StateFlow<Set<CleanNotice>> = _dismissed.asStateFlow()

    /** The user closed [notice]: hide it now and in every later flow. */
    internal fun dismissNotice(notice: CleanNotice) {
        notices.dismiss(notice)
        _dismissed.value = _dismissed.value + notice
    }

    /** A lister is bound, so the cards offer the (i). */
    internal val viewerAvailable: Boolean get() = lister != null

    private val _viewer = MutableStateFlow<ViewerState?>(null)
    internal val viewer: StateFlow<ViewerState?> = _viewer.asStateFlow()
    private var viewerJob: Job? = null

    private val _state = MutableStateFlow(CleanUiState(inputs.indices.map { CleanItem(it, "Picture ${it + 1}", null, false, RunState.Idle) }))
    internal val state: StateFlow<CleanUiState> = _state.asStateFlow()

    private val _refs = MutableStateFlow<List<SourceRef.File>>(emptyList())

    /** The pictures this flow copied into its session, for T10 to write as SessionState.clean (D-28). */
    val refs: StateFlow<List<SourceRef.File>> = _refs.asStateFlow()

    private val _previews = MutableStateFlow<Map<Int, Preview>>(emptyMap())
    internal val previews: StateFlow<Map<Int, Preview>> = _previews.asStateFlow()

    private var runJob: Job? = null
    private val queue = CleanQueue { i, onProgress ->
        val item = _state.value.items[i]
        val info = item.info ?: return@CleanQueue CleanOutcome.Failed("it could not be read")
        engine.clean(info, item.jpegCopy, onProgress)
    }

    init {
        restoreChoicesAndResults()
        viewModelScope.launch { prepareAll() }
    }

    // ------------------------------------------------------------------ state kept across process death

    private fun storedRefs(): MutableList<String> {
        val stored = handle.get<ArrayList<String>>(KEY_REFS)
        return if (stored != null && stored.size == inputs.size) ArrayList(stored) else ArrayList(List(inputs.size) { "" })
    }

    private fun restoreChoicesAndResults() {
        val stored = handle.get<ArrayList<String>>(KEY_REFS)
        if (stored == null) {
            handle[KEY_REFS] = ArrayList(List(inputs.size) { "" })
            handle[KEY_COPIES] = ArrayList<String>()
            handle[KEY_FAILED] = ArrayList<String>()
            handle[KEY_JPEG] = IntArray(0)
            handle[KEY_LEFT_OUT] = IntArray(0)
            handle[KEY_TICKED] = IntArray(0)
            handle[KEY_VIEWER] = -1
            return
        }
        if (stored.size != inputs.size) reindex(stored)
        val jpeg = handle.get<IntArray>(KEY_JPEG)?.toSet().orEmpty()
        val copies = handle.get<ArrayList<String>>(KEY_COPIES).orEmpty().mapNotNull { decodeCopy(it) }.toMap()
        val failed = handle.get<ArrayList<String>>(KEY_FAILED).orEmpty().mapNotNull { decodeFailure(it) }.toMap()
        _state.update { s ->
            s.copy(items = s.items.map { item ->
                val run = copies[item.index]?.let { RunState.Saved(it) } ?: failed[item.index]?.let { RunState.Failed(it) } ?: RunState.Idle
                item.copy(jpegCopy = item.index in jpeg, run = run)
            })
        }
    }

    /**
     * R8a (PL-4): the app restores the flow with only the pictures that became a SourceRef (refs), so after process death
     * the inputs can be fewer than the list the state was saved for. Each saved entry is keyed by its place in that first
     * list; this moves it to the new place of the same picture, found by its session key (SourceRef.File.key), and drops
     * the entries of pictures that are no longer there (the unsupported and unreadable ones, which had no ref).
     */
    private fun reindex(stored: List<String>) {
        val oldKeys = stored.map { s -> s.takeIf { it.isNotEmpty() }?.let { runCatching { (SessionCodec.decodeSourceRef(it) as? SourceRef.File)?.key }.getOrNull() } }
        val taken = BooleanArray(stored.size)
        val newOf = HashMap<Int, Int>()
        val refs = ArrayList(List(inputs.size) { "" })
        for ((i, input) in inputs.withIndex()) {
            val key = (input as? CleanInput.FromSession)?.ref?.key ?: continue
            val old = oldKeys.indices.firstOrNull { !taken[it] && oldKeys[it] == key } ?: continue
            taken[old] = true
            newOf[old] = i
            refs[i] = stored[old]
        }
        handle[KEY_REFS] = refs
        handle[KEY_COPIES] = ArrayList(handle.get<ArrayList<String>>(KEY_COPIES).orEmpty().mapNotNull { text ->
            val (old, copy) = decodeCopy(text) ?: return@mapNotNull null
            newOf[old]?.let { encodeCopy(it, copy) }
        })
        handle[KEY_FAILED] = ArrayList(handle.get<ArrayList<String>>(KEY_FAILED).orEmpty().mapNotNull { text ->
            val (old, reason) = decodeFailure(text) ?: return@mapNotNull null
            newOf[old]?.let { "$it\n$reason" }
        })
        handle[KEY_JPEG] = handle.get<IntArray>(KEY_JPEG)?.toList().orEmpty().mapNotNull { newOf[it] }.toIntArray()
        handle[KEY_LEFT_OUT] = handle.get<IntArray>(KEY_LEFT_OUT)?.toList().orEmpty().mapNotNull { newOf[it] }.toIntArray()
        handle[KEY_TICKED] = handle.get<IntArray>(KEY_TICKED)?.toList().orEmpty().mapNotNull { newOf[it] }.toIntArray()
        handle[KEY_VIEWER] = handle.get<Int>(KEY_VIEWER)?.let { newOf[it] } ?: -1
    }

    private suspend fun prepareAll() {
        val stored = storedRefs()
        for ((i, input) in inputs.withIndex()) {
            val restored = stored[i].takeIf { it.isNotEmpty() }?.let { runCatching { SessionCodec.decodeSourceRef(it) as? SourceRef.File }.getOrNull() }
            val info = try {
                when {
                    restored != null -> engine.report(restored, restored.displayName)
                    else -> engine.prepare(input)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ItemInfo(null, ItemKind.UNREADABLE)
            }
            info.ref?.let { ref ->
                stored[i] = SessionCodec.encodeSourceRef(ref)
                handle[KEY_REFS] = ArrayList(stored)
                _refs.update { it + ref }
            }
            val detail = detailOf(info)
            _state.update { s ->
                s.copy(items = s.items.map { item ->
                    if (item.index != i) return@map item
                    val read = item.copy(info = info, detail = detail)
                    // The user's own choice (kept across process death) wins over where the card starts.
                    read.copy(included = choiceOf(i) ?: read.startsIncluded(s.choosing))
                })
            }
            if (info.kind == ItemKind.LOSSLESS || info.kind == ItemKind.HEIC) loadPreview(i, info.ref!!)
            // A recreate or a restore with the viewer open: open it again once its picture is read.
            if (handle.get<Int>(KEY_VIEWER) == i && _viewer.value == null) openViewer(i)
        }
    }

    /**
     * The summary's detail (v1.1 fixes 1.9): the same listing the viewer would show, read once off the main thread and
     * reduced to flags at once (no value is kept). Null without a lister, for a picture the viewer cannot show, or when
     * the read fails (the summary then uses its general words).
     */
    private suspend fun detailOf(info: ItemInfo): MetaDetail? {
        val lister = lister ?: return null
        val ref = info.ref ?: return null
        if (ref.format != PictureFormat.JPEG && ref.format != PictureFormat.PNG && ref.format != PictureFormat.WEBP && ref.format != PictureFormat.HEIF) return null
        return try {
            withContext(viewerDispatcher) {
                val open = { services.imaging.openInput(ref) }
                MetaDetail.of(if (ref.format == PictureFormat.HEIF) HeicListing.read(open) else lister.list(open, ref.format))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private fun loadPreview(index: Int, ref: SourceRef.File) {
        viewModelScope.launch {
            val p = try {
                services.imaging.loadPreview(ref, THUMB_PX)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: return@launch
            _previews.update { it + (index to p) }
        }
    }

    // ------------------------------------------------------------------ the metadata viewer (OUT-8)

    /**
     * Opens the viewer on card [index]: reads its session copy (the stream Imaging.open stored, never the sender's URI) off
     * the main thread, through the lister (JPEG, PNG, WebP) or ExifInterface (HEIF). Only the index is saved (so a recreate
     * keeps it open); the listing lives in memory alone, and nothing of it is logged.
     */
    internal fun openViewer(index: Int) {
        val lister = lister ?: return
        val item = _state.value.items.getOrNull(index) ?: return
        val ref = item.info?.ref ?: return
        if (!item.viewable) return
        viewerJob?.cancel()
        val heic = ref.format == PictureFormat.HEIF
        _viewer.value = ViewerState(index, item.name, heic)
        handle[KEY_VIEWER] = index
        viewerJob = viewModelScope.launch {
            val listing = try {
                withContext(viewerDispatcher) {
                    val open = { services.imaging.openInput(ref) }
                    if (heic) HeicListing.read(open) else lister.list(open, ref.format)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            _viewer.update { v -> if (v?.index == index) v.copy(listing = listing, failed = listing == null) else v }
        }
    }

    internal fun closeViewer() {
        viewerJob?.cancel()
        viewerJob = null
        _viewer.value = null
        handle[KEY_VIEWER] = -1
    }

    // ------------------------------------------------------------------ actions

    internal fun setJpegCopy(index: Int, on: Boolean) {
        if (_state.value.running) return
        _state.update { s -> s.copy(items = s.items.map { if (it.index == index) it.copy(jpegCopy = on) else it }) }
        handle[KEY_JPEG] = _state.value.items.filter { it.jpegCopy }.map { it.index }.toIntArray()
    }

    /** (v1.3.3) Ticks or unticks card [index] for Clean; kept across rotation and process death. Ignored during a run. */
    internal fun setIncluded(index: Int, on: Boolean) {
        if (_state.value.running) return
        _state.update { s -> s.copy(items = s.items.map { if (it.index == index) it.copy(included = on) else it }) }
        val leftOut = handle.get<IntArray>(KEY_LEFT_OUT)?.toMutableSet() ?: mutableSetOf()
        val ticked = handle.get<IntArray>(KEY_TICKED)?.toMutableSet() ?: mutableSetOf()
        if (on) { leftOut -= index; ticked += index } else { ticked -= index; leftOut += index }
        handle[KEY_LEFT_OUT] = leftOut.sorted().toIntArray()
        handle[KEY_TICKED] = ticked.sorted().toIntArray()
    }

    /** What the user chose for card [index], or null when they have not touched its box. */
    private fun choiceOf(index: Int): Boolean? = when {
        handle.get<IntArray>(KEY_TICKED)?.contains(index) == true -> true
        handle.get<IntArray>(KEY_LEFT_OUT)?.contains(index) == true -> false
        else -> null
    }

    internal fun clean() {
        if (runJob?.isActive == true) return
        val indices = _state.value.toClean
        if (indices.isEmpty()) return
        engine.startRun()
        _state.update { s ->
            s.copy(
                running = true, stopping = false, runPosition = 0, runTotal = indices.size,
                items = s.items.map { if (it.index in indices) it.copy(run = RunState.Waiting) else it },
            )
        }
        runJob = viewModelScope.launch {
            try {
                queue.run(indices, emptySet(), listener)
            } finally {
                _state.update { s ->
                    s.copy(running = false, stopping = false, items = s.items.map { if (it.run == RunState.Waiting) it.copy(run = RunState.Idle) else it })
                }
            }
        }
    }

    /** Finishes nothing more: the copy in progress is removed (by the saver); finished copies stay. */
    internal fun stop() {
        if (runJob?.isActive != true) return
        _state.update { it.copy(stopping = true) }
        runJob?.cancel()
    }

    /** Done or back: a running clean is stopped first, then [onDone]. */
    internal fun leave(onDone: () -> Unit) {
        viewModelScope.launch {
            runJob?.cancelAndJoin()
            onDone()
        }
    }

    /** The share intent for every finished copy, or null when there is none. */
    internal fun shareIntentOrNull(): Intent? {
        val copies = _state.value.copies
        if (copies.isEmpty()) return null
        val types = copies.map { it.mimeType }.distinct()
        return shareIntent(copies.map { Uri.parse(it.uri) }, types.singleOrNull() ?: "image/*")
    }

    private val listener = object : CleanQueueListener {
        override fun started(index: Int) {
            _state.update { s ->
                s.copy(runPosition = s.runPosition + 1, items = s.items.map { if (it.index == index) it.copy(run = RunState.Cleaning(0f)) else it })
            }
        }

        override fun progress(index: Int, fraction: Float) {
            _state.update { s ->
                s.copy(items = s.items.map { if (it.index == index && it.run is RunState.Cleaning) it.copy(run = RunState.Cleaning(fraction)) else it })
            }
        }

        override fun finished(index: Int, outcome: CleanOutcome) {
            val run = when (outcome) {
                is CleanOutcome.Saved -> RunState.Saved(outcome.copy)
                is CleanOutcome.Failed -> RunState.Failed(outcome.reason)
            }
            _state.update { s -> s.copy(items = s.items.map { if (it.index == index) it.copy(run = run) else it }) }
            when (outcome) {
                is CleanOutcome.Saved -> handle[KEY_COPIES] = ArrayList(handle.get<ArrayList<String>>(KEY_COPIES).orEmpty() + encodeCopy(index, outcome.copy))
                is CleanOutcome.Failed -> handle[KEY_FAILED] = ArrayList(
                    handle.get<ArrayList<String>>(KEY_FAILED).orEmpty().filterNot { decodeFailure(it)?.first == index } + "$index\n${outcome.reason}",
                )
            }
        }

        override fun stopped(index: Int) {
            _state.update { s -> s.copy(items = s.items.map { if (it.index == index) it.copy(run = RunState.Idle) else it }) }
        }
    }

    override fun onCleared() {
        _previews.value.values.forEach { runCatching { it.release() } }
        _previews.value = emptyMap()
    }

    companion object {
        internal const val KEY_REFS = "pb.clean.refs"
        internal const val KEY_COPIES = "pb.clean.copies"
        internal const val KEY_FAILED = "pb.clean.failed"
        internal const val KEY_JPEG = "pb.clean.jpeg"
        internal const val KEY_VIEWER = "pb.clean.viewer"
        internal const val KEY_LEFT_OUT = "pb.clean.leftOut"
        internal const val KEY_TICKED = "pb.clean.ticked"

        /** Thumbnail decode size: 96 dp at up to 3x. */
        internal const val THUMB_PX = 288

        /**
         * The flow over [services] for [inputs] (T10 creates it with viewModel(factory = ...), which supplies the
         * SavedStateHandle). [lister] lists a JPEG, PNG or WebP for the metadata viewer (OUT-8): by default core/meta's
         * [MetaLister] (T02); with null the cards offer no (i).
         */
        fun factory(services: Services, inputs: List<CleanInput>, lister: MetadataLister? = MetaLister): ViewModelProvider.Factory =
            factoryWith(services, inputs, lister) { it }

        /** For the debug host and the device tests: [wrap] sees the real engine. */
        internal fun factoryWith(
            services: Services,
            inputs: List<CleanInput>,
            lister: MetadataLister?,
            wrap: (CleanEngine) -> CleanEngine,
        ): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]
                    val nameOf: (Uri) -> String? = { uri ->
                        app?.contentResolver?.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
                        }
                    }
                    val real = RealCleanEngine(services.imaging, services.mediaSaver, services.session, nameOf)
                    val notices: NoticeStore = app?.let { PrefsNoticeStore(it) } ?: NoticeStore.InMemory()
                    CleanViewModel(createSavedStateHandle(), inputs, services, wrap(real), lister, notices = notices)
                }
            }

        internal fun encodeCopy(index: Int, c: CopyRecord): String = listOf(
            index.toString(), c.uri, c.mimeType, c.bytesIn.toString(), c.bytesOut.toString(), c.removed.joinToString(",") { it.name },
            c.orientationKept?.toString().orEmpty(), if (c.jpegCopy) "1" else "0", c.name,
        ).joinToString("\n")

        internal fun decodeCopy(text: String): Pair<Int, CopyRecord>? = runCatching {
            val f = text.split("\n", limit = 9)
            val removed = f[5].split(',').filter { it.isNotEmpty() }.mapNotNull { n -> MetaKind.entries.firstOrNull { it.name == n } }.toSet()
            f[0].toInt() to CopyRecord(f[1], f[8], f[2], f[3].toLong(), f[4].toLong(), removed, f[6].toIntOrNull(), f[7] == "1")
        }.getOrNull()

        internal fun decodeFailure(text: String): Pair<Int, String>? = runCatching {
            val f = text.split("\n", limit = 2)
            f[0].toInt() to f[1]
        }.getOrNull()
    }
}
