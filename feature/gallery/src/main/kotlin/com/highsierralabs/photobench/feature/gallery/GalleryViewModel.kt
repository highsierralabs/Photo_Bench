package com.highsierralabs.photobench.feature.gallery

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class GalleryMode { CHECKING, NEEDS_FOLDER, BROWSING }

/** Why the gallery asks for a folder (GL-2). */
internal enum class NeedReason {
    /** Nothing chosen yet (or the app's storage was cleared, which looks the same). */
    FIRST,

    /** The folder is remembered but the grant is gone (revoked, or released elsewhere). */
    GRANT_GONE,

    /** The grant is held but the folder cannot be read (deleted, renamed or moved). */
    FOLDER_GONE,

    /** The system refused to keep the grant for the folder just chosen. */
    REFUSED,
}

internal data class GalleryUiState(
    val mode: GalleryMode = GalleryMode.CHECKING,
    val reason: NeedReason = NeedReason.FIRST,
    /** The lost folder's name for the reason line, when known. */
    val lostName: String? = null,
    val tree: String? = null,
    val rootId: String = "",
    val rootName: String = "",
    val path: FolderPath = FolderPath(),
    /** The open folder's listing; null while its first read runs. */
    val listing: FolderListing? = null,
    /** GL-7: the open folder is being read for the first time in this process. */
    val reading: Boolean = false,
    /** The picture open full screen (its document id), or null. */
    val viewer: String? = null,
    val selection: Selection = Selection(),
) {
    val folderName: String get() = path.crumbs.lastOrNull()?.name ?: rootName
}

/**
 * The gallery of one folder (T14, GL-2 to GL-8). Holds the chosen folder (through [FolderStore] and the persisted read
 * grant), the folder open below it, its listing (read on [io], kept in [cache] for the life of the process), the picture
 * open full screen and the selection. The open folder's path, the open picture and the selection are kept in the
 * [SavedStateHandle] (GL-8); a restore lists again and reopens what still exists.
 */
class GalleryViewModel internal constructor(
    private val handle: SavedStateHandle,
    private val source: GallerySource,
    private val store: FolderStore,
    private val cache: ListingCache = GalleryMemory.listings,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val view: ViewStore = ViewStore.InMemory(),
) : ViewModel() {
    private val _state = MutableStateFlow(GalleryUiState())
    internal val state: StateFlow<GalleryUiState> = _state.asStateFlow()

    // 1.4.1: the grid's level, a tile width in dp, remembered across restarts in its own preferences file. Not in the
    // saved state: the preferences already outlive a process death.
    private val _tileDp = MutableStateFlow(GridLevels.nearest(view.readTileDp()))
    internal val tileDp: StateFlow<Int> = _tileDp.asStateFlow()

    /** A pinch's step: the new level, stored at once. */
    internal fun setTileDp(dp: Int) {
        val v = GridLevels.nearest(dp)
        if (v == _tileDp.value) return
        _tileDp.value = v
        view.writeTileDp(v)
    }

    private var listJob: Job? = null

    init {
        open(restoring = true)
    }

    /** Where the folder picker opens (§14.2: DCIM). */
    internal val pickerStart: String? get() = source.pickerStart

    /** The document URI of a child of the chosen folder (the URI handed to the flows). */
    internal fun documentUri(id: String): String? {
        // Review 13 #8: an Edit or Remove metadata raised in the frame before the folder was lost arrives with no folder.
        val tree = _state.value.tree ?: return null
        return source.documentUri(tree, id)
    }

    // ---- the folder (GL-2) ----

    private fun open(restoring: Boolean) {
        listJob?.cancel()
        val tree = store.read()
        if (tree == null) {
            needFolder(NeedReason.FIRST, null)
            return
        }
        if (!source.hasReadGrant(tree)) {
            needFolder(NeedReason.GRANT_GONE, tree)
            return
        }
        val rootId = runCatching { source.rootId(tree) }.getOrNull()
        if (rootId == null) {
            needFolder(NeedReason.FOLDER_GONE, null)
            return
        }
        val same = restoring && handle.get<String>(K_TREE) == tree
        val path = if (same) FolderPath.of(handle.get<ArrayList<String>>(K_PATH_IDS), handle.get<ArrayList<String>>(K_PATH_NAMES)) else FolderPath()
        _state.value = GalleryUiState(
            mode = GalleryMode.BROWSING,
            tree = tree,
            rootId = rootId,
            rootName = GalleryRules.nameFromTreeDocumentId(rootId) ?: "",
            path = path,
            viewer = if (same) handle.get<String>(K_VIEWER) else null,
            selection = if (same) Selection(handle.get<ArrayList<String>>(K_SELECTION).orEmpty()) else Selection(),
        )
        save()
        viewModelScope.launch {
            val name = withContext(io) { source.folderName(tree, rootId) }
            if (name != null) _state.update { if (it.tree == tree) it.copy(rootName = name) else it }
        }
        load()
    }

    private fun needFolder(reason: NeedReason, tree: String?) {
        listJob?.cancel()
        val lost = tree?.let { t -> runCatching { GalleryRules.nameFromTreeDocumentId(source.rootId(t)) }.getOrNull() }
        if (tree != null) cache.forget(tree)
        _state.value = GalleryUiState(mode = GalleryMode.NEEDS_FOLDER, reason = reason, lostName = lost)
        save()
    }

    /** The folder picker's answer (null when the user backed out of it). */
    internal fun onFolderPicked(tree: String?) {
        if (tree == null) return
        try {
            source.takeGrant(tree)
        } catch (e: SecurityException) {
            needFolder(NeedReason.REFUSED, null)
            return
        }
        val old = store.read()
        if (old != null && old != tree) {
            source.releaseGrant(old)
            cache.forget(old)
        }
        store.write(tree)
        open(restoring = false)
    }

    /**
     * On every return to the screen (ON_START): the grant is checked again (it may have been revoked meanwhile), and the
     * open folder is read again quietly when no read is running.
     */
    internal fun recheck() {
        val s = _state.value
        if (s.mode != GalleryMode.BROWSING) return
        val tree = s.tree ?: return
        if (!source.hasReadGrant(tree)) {
            needFolder(NeedReason.GRANT_GONE, tree)
            return
        }
        if (listJob?.isActive != true) load()
    }

    // ---- listing (GL-3, GL-7) ----

    private fun load() {
        val s = _state.value
        val tree = s.tree ?: return
        val path = s.path
        val folderId = path.currentId(s.rootId)
        val cached = cache.get(tree, folderId)
        if (cached != null) show(cached) else _state.update { it.copy(listing = null, reading = true) }
        listJob?.cancel()
        listJob = viewModelScope.launch {
            val started = System.nanoTime()
            val result = withContext(io) { runCatching { GalleryRules.arrange(source.list(tree, folderId)) } }
            val now = _state.value
            if (now.tree != tree || now.path != path) return@launch
            result.fold(
                onSuccess = { listing ->
                    GalleryProbe.listed((System.nanoTime() - started) / 1_000_000, listing.folders.size + listing.pictures.size, cached != null)
                    val changed = cache.offer(tree, folderId, listing)
                    if (cached == null || changed) show(listing)
                },
                onFailure = { failed(tree, path) },
            )
        }
    }

    private fun show(listing: FolderListing) {
        _state.update { s ->
            val ids = listing.pictures.mapTo(HashSet()) { it.id }
            s.copy(
                listing = listing,
                reading = false,
                viewer = s.viewer?.takeIf { it in ids },
                selection = s.selection.keepOnly(ids),
            )
        }
        save()
    }

    private fun failed(tree: String, path: FolderPath) {
        if (!path.atRoot) {
            // A subfolder gone since it was opened (or since the state was saved): its parent, as far as it still exists.
            _state.update { it.copy(path = path.up(), listing = null, viewer = null, selection = Selection()) }
            save()
            load()
            return
        }
        needFolder(if (source.hasReadGrant(tree)) NeedReason.FOLDER_GONE else NeedReason.GRANT_GONE, tree)
    }

    // ---- navigation ----

    internal fun openFolder(folder: GalleryEntry) {
        val s = _state.value
        if (s.mode != GalleryMode.BROWSING || !folder.isFolder) return
        // GL-5: the selection is within one folder; opening a subfolder ends it.
        _state.update { it.copy(path = it.path.into(Crumb(folder.id, folder.name)), listing = null, viewer = null, selection = Selection()) }
        save()
        load()
    }

    /** Back inside the gallery: the viewer, then the selection, then one folder up. False at the chosen folder. */
    internal fun back(): Boolean {
        val s = _state.value
        when {
            s.viewer != null -> closeViewer()
            s.selection.active -> cancelSelection()
            s.mode == GalleryMode.BROWSING && !s.path.atRoot -> {
                _state.update { it.copy(path = it.path.up(), listing = null) }
                save()
                load()
            }
            else -> return false
        }
        return true
    }

    // ---- viewer (GL-4) ----

    internal fun tapPicture(id: String) {
        val s = _state.value
        if (s.selection.active) {
            _state.update { it.copy(selection = it.selection.toggle(id)) }
        } else {
            _state.update { it.copy(viewer = id) }
        }
        save()
    }

    internal fun showInViewer(id: String) {
        if (_state.value.viewer == null || _state.value.viewer == id) return
        _state.update { it.copy(viewer = id) }
        save()
    }

    internal fun closeViewer() {
        _state.update { it.copy(viewer = null) }
        save()
    }

    // ---- selection (GL-5) ----

    internal fun longPressPicture(id: String) {
        _state.update { it.copy(selection = it.selection.toggle(id), viewer = null) }
        save()
    }

    internal fun cancelSelection() {
        _state.update { it.copy(selection = Selection()) }
        save()
    }

    /** The selection's document URIs in the order picked, for Join (2 to 9) and Remove metadata. */
    internal fun selectedUris(): List<String> = _state.value.selection.ids.mapNotNull { documentUri(it) }

    private fun save() {
        val s = _state.value
        handle[K_TREE] = s.tree
        handle[K_PATH_IDS] = s.path.ids()
        handle[K_PATH_NAMES] = s.path.names()
        handle[K_VIEWER] = s.viewer
        // Review 13 #5: a selection of thousands would push the activity's saved state toward the binder's 1 MB limit.
        handle[K_SELECTION] = if (s.selection.size <= GalleryRules.SAVED_SELECTION_MAX) ArrayList(s.selection.ids) else ArrayList()
    }

    companion object {
        internal const val K_TREE = "pb.gallery.tree"
        internal const val K_PATH_IDS = "pb.gallery.pathIds"
        internal const val K_PATH_NAMES = "pb.gallery.pathNames"
        internal const val K_VIEWER = "pb.gallery.viewer"
        internal const val K_SELECTION = "pb.gallery.selection"

        /** The real gallery: application context from the CreationExtras, SavedStateHandle from createSavedStateHandle(). */
        fun factory(): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] ?: error("GalleryViewModel needs the application in its CreationExtras")
                GalleryViewModel(createSavedStateHandle(), AndroidGallerySource(app), PrefsFolderStore(app), view = PrefsViewStore(app))
            }
        }

        /** Tests and the debug host: the real view model over the given parts. */
        internal fun factoryWith(source: (android.content.Context) -> GallerySource, store: ((android.content.Context) -> FolderStore)? = null): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] ?: error("no application")
                    GalleryViewModel(createSavedStateHandle(), source(app), store?.invoke(app) ?: PrefsFolderStore(app), view = PrefsViewStore(app))
                }
            }
    }
}

/** What the gallery keeps in memory for the life of the process (GL-7). */
internal object GalleryMemory {
    val listings: ListingCache = ListingCache()

    /** 1.4.1: each picture's aspect once its thumbnail was seen (full-frame tiles keep their shape). */
    val aspects: AspectMemory = AspectMemory()
}

/** Timings the device cases read (GL-7). Written on the main thread or under @Volatile; read after idle. */
internal object GalleryProbe {
    @Volatile var lastListMs: Long = -1
    @Volatile var lastListCount: Int = -1
    @Volatile var lastListWasRefresh: Boolean = false
    @Volatile var firstThumbDrawnNanos: Long = 0
    @Volatile var firstTileDrawnNanos: Long = 0

    fun listed(ms: Long, count: Int, refresh: Boolean) {
        lastListMs = ms
        lastListCount = count
        lastListWasRefresh = refresh
    }

    fun tileDrawn() {
        if (firstTileDrawnNanos == 0L) firstTileDrawnNanos = System.nanoTime()
    }

    /** The screen's effects resumed after their background work, and how many of those resumptions were off the main thread. */
    val effectResumes = java.util.concurrent.atomic.AtomicInteger()
    val effectResumesOffMain = java.util.concurrent.atomic.AtomicInteger()

    fun effectResumed() {
        effectResumes.incrementAndGet()
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) effectResumesOffMain.incrementAndGet()
    }

    fun thumbDrawn() {
        if (firstThumbDrawnNanos == 0L) firstThumbDrawnNanos = System.nanoTime()
    }

    /** The size of the viewer's decode of each picture by name (GL-4: screen size, not the file's; turned upright). */
    val viewerDecodes: MutableMap<String, Pair<Int, Int>> = java.util.concurrent.ConcurrentHashMap()

    fun viewerDecoded(name: String, w: Int, h: Int) {
        viewerDecodes[name] = w to h
    }

    /** 1.4.1: the grid's column count as last composed (reports only; the cases count columns from the tiles' bounds). */
    @Volatile var gridColumns: Int = 0

    /** 1.4.1: each thumbnail loaded, by name: its width, height and the tile width in px it was asked for. */
    val thumbLoads: MutableMap<String, Triple<Int, Int, Int>> = java.util.concurrent.ConcurrentHashMap()

    fun thumbLoaded(name: String, w: Int, h: Int, px: Int) {
        thumbLoads[name] = Triple(w, h, px)
    }

    fun reset() {
        thumbLoads.clear()
        viewerDecodes.clear()
        effectResumes.set(0)
        effectResumesOffMain.set(0)
        lastListMs = -1
        lastListCount = -1
        lastListWasRefresh = false
        firstThumbDrawnNanos = 0
        firstTileDrawnNanos = 0
    }
}
