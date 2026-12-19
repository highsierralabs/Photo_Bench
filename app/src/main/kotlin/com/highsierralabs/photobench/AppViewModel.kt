package com.highsierralabs.photobench

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.Services
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.feature.clean.CleanInput
import com.highsierralabs.photobench.feature.editor.EditorSnapshot
import com.highsierralabs.photobench.feature.join.JoinStart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** A question the guard dialog asks (pb.guard.discard / pb.guard.keep). */
sealed interface GuardRequest {
    /** Back would drop unsaved work. */
    data class Leave(val action: BackAction, val isJoin: Boolean) : GuardRequest

    /** A share arrived at this open instance while its flow has unsaved work. */
    data class Replace(val launch: Launch<Uri>) : GuardRequest
}

/**
 * The activity's state (T10 M2 to M4): the back stack of entries, the current flow's session and Services, the origin, the
 * save sheet, messages and the guard. The stack, the session id and the origin are kept in the SavedStateHandle; the flow's
 * documents are in the session file, which this class alone writes (through the app's SessionWriter) whenever the editor's
 * snapshot, the join's history, the clean flow's refs or the stack change. Main thread.
 */
class AppViewModel(private val handle: SavedStateHandle, private val app: PhotoBenchApp) : ViewModel() {

    var stack: List<StackItem> by mutableStateOf(emptyList())
        private set
    var origin: Origin by mutableStateOf(Origin.HOME)
        private set
    var services: Services? by mutableStateOf(null)
        private set

    /** A line under a progress bar while pictures are copied or a session is read; null when idle. */
    var busy: String? by mutableStateOf(null)
        private set
    val messages = mutableStateListOf<AppMessage>()
    var guard: GuardRequest? by mutableStateOf(null)
        private set

    /** The document the save sheet is open for. A plain field: kept across rotation, dropped by process death (PL-4). */
    var saveDoc: EditDoc? by mutableStateOf(null)
        private set
    var finishRequested: Boolean by mutableStateOf(false)
        private set

    private val entries = HashMap<String, RouteEntry>()
    private val initials = HashMap<String, Any>()
    private var session: SessionId? = null
    private var editor: EditorSnapshot? = null
    /** The document last saved from the editor, for the guard (its index in the history goes to the session file). */
    private var editorSaved: EditDoc? = null
    private var join: History<JoinDoc>? = null
    /** The join as it stood when an editor opened on it last saved. */
    private var joinSaved: JoinDoc? = null
    private var clean: List<SourceRef.File> = emptyList()
    private var started = false

    // ------------------------------------------------------------------ start, restore

    /**
     * Called by every onCreate. launch is null when the activity has saved state (the intent is then ignored, M3); restored is
     * the entries' saved registries from the activity's saved state. A second call (after a configuration change) does nothing.
     */
    fun start(launch: Launch<Uri>?, restored: Bundle?) {
        if (started) return
        started = true
        val savedStack = handle.get<ArrayList<String>>(K_STACK)
        if (launch == null && savedStack != null) {
            restore(savedStack, restored)
            return
        }
        handleLaunch(launch ?: Launch.Home)
    }

    private fun restore(savedStack: List<String>, restored: Bundle?) {
        val items = savedStack.mapNotNull { s ->
            val i = s.indexOf(':')
            val route = Route.ofCode(s.substring(i + 1)) ?: return@mapNotNull null
            StackItem(s.substring(0, i), route)
        }
        val id = handle.get<String>(K_SESSION)?.let { runCatching { SessionId(it) }.getOrNull() }
        val savedOrigin = Origin.ofCode(handle.get<String>(K_ORIGIN)) ?: Origin.HOME
        if (id == null || BackStack.flowRoutes(items.map { it.route }).isEmpty()) {
            // No flow was open: the home (and the help screen if it was on top).
            setStack(items.filter { BackStack.isBase(it.route) }.ifEmpty { listOf(newItem(Route.HOME)) }, restored)
            return
        }
        busy = app.getString(R.string.restoring)
        viewModelScope.launch {
            val state = try {
                app.parts.sessions.read(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            val flow = state?.let { SessionMapping.fromState(it) }
            val routes = items.map { it.route }
            if (flow == null || BackStack.flowRoutes(flow.routes) != BackStack.flowRoutes(routes)) {
                app.writer.delete(id)
                clearFlowState()
                origin = Origin.HOME
                // Review round 1, number 4: the gallery a flow was opened from survives a flow that cannot be restored.
                setStack(BackStack.keepBase(items) { it.route }.ifEmpty { listOf(newItem(Route.HOME)) }, restored)
                messages += AppMessage.error(app.getString(R.string.msg_not_restored))
            } else {
                session = id
                origin = savedOrigin
                services = servicesFor(id)
                editor = flow.editor
                editorSaved = flow.editor?.let { Guard.at(it.history, flow.editorSavedIndex) }
                join = flow.join
                joinSaved = flow.join?.let { Guard.at(it, flow.joinSavedIndex) }
                clean = flow.clean
                for (item in items) {
                    when (item.route) {
                        Route.EDITOR -> initials[item.id] = flow.editor!!
                        Route.JOIN -> initials[item.id] = flow.join!!
                        Route.CLEAN -> initials[item.id] = flow.clean.map { CleanInput.FromSession(it) }
                        else -> Unit
                    }
                }
                setStack(items, restored)
            }
            busy = null
            if (rebaseWhenRestored) rebaseToHome()
        }
    }

    /**
     * A-4: the user came back from the launcher to a flow begun by a share. The flow is shown as one begun at the home: a
     * home route under it and origin HOME, so Back leads to the home instead of finishing. Applied once the restore (if
     * one is running) has rebuilt the stack.
     */
    fun onLauncherReturn() {
        if (busy != null && stack.isEmpty()) {
            rebaseWhenRestored = true
            return
        }
        rebaseToHome()
    }

    private var rebaseWhenRestored = false

    private fun rebaseToHome() {
        rebaseWhenRestored = false
        if (!origin.isShare || stack.isEmpty() || stack.first().route == Route.HOME) return
        origin = Origin.HOME
        handle[K_ORIGIN] = Origin.HOME.code
        val home = newItem(Route.HOME)
        entries[home.id] = RouteEntry(home.id, Route.HOME, app, null)
        stack = listOf(home) + stack
        saveStack()
        persist()
    }

    // ------------------------------------------------------------------ launches

    private fun handleLaunch(launch: Launch<Uri>) {
        when (launch) {
            Launch.Home -> setStack(listOf(newItem(Route.HOME)), null)
            Launch.Empty -> {
                setStack(listOf(newItem(Route.HOME)), null)
                messages += AppMessage.error(app.getString(R.string.msg_nothing_shared))
            }
            is Launch.Edit -> openPictures(listOf(launch.uri), Origin.SHARE_EDIT, join = false)
            is Launch.Join -> {
                if (launch.note == LaunchNote.JOIN_TRIMMED_TO_NINE) messages += AppMessage.info(app.getString(R.string.msg_join_max))
                openPictures(launch.uris, Origin.SHARE_EDIT, join = true)
            }
            is Launch.Clean -> startClean(launch.uris, Origin.SHARE_CLEAN)
        }
    }

    /** A share that reached this open instance (onNewIntent). */
    fun onNewLaunch(launch: Launch<Uri>) {
        if (launch == Launch.Home) return
        if (busy != null) return
        if (flowDirty()) guard = GuardRequest.Replace(launch) else replaceWith(launch)
    }

    private fun replaceWith(launch: Launch<Uri>) {
        endFlow(toHome = false, finish = false)
        handleLaunch(launch)
    }

    // ------------------------------------------------------------------ the home's three ways in

    fun onPickedOne(uris: List<Uri>) {
        if (uris.isNotEmpty()) openPictures(uris.take(1), Origin.HOME, join = false)
    }

    fun onPickedSeveral(uris: List<Uri>) {
        if (uris.isNotEmpty()) openPictures(uris, Origin.HOME, join = true)
    }

    fun onPickedClean(uris: List<Uri>) {
        if (uris.isNotEmpty()) startClean(uris, Origin.HOME)
    }

    fun noPicker() {
        messages += AppMessage.error(app.getString(R.string.msg_no_picker))
    }

    fun openAbout() {
        if (stack.lastOrNull()?.route == Route.HOME) push(Route.ABOUT, null)
    }

    // ------------------------------------------------------------------ the gallery (v1.4, GL-1, GL-4, GL-5)

    /** GL-1: the home's "Open gallery". */
    fun openGallery() {
        if (busy == null && stack.lastOrNull()?.route == Route.HOME) push(Route.GALLERY, null)
    }

    /** GL-4: the viewer's Edit; the editor opens above the gallery, through the Photo Picker's intake. */
    fun onGalleryEdit(uri: Uri) {
        if (stack.lastOrNull()?.route == Route.GALLERY) openPictures(listOf(uri), Origin.HOME, join = false)
    }

    /** GL-5: the selection's Join (2 to 9, in the order picked). */
    fun onGalleryJoin(uris: List<Uri>) {
        if (stack.lastOrNull()?.route == Route.GALLERY && uris.size >= 2) openPictures(uris.take(com.highsierralabs.photobench.core.model.Limits.JOIN_MAX_CELLS), Origin.HOME, join = true)
    }

    /** GL-4, GL-5: Remove metadata for the viewer's picture or the selection. */
    fun onGalleryClean(uris: List<Uri>) {
        if (stack.lastOrNull()?.route == Route.GALLERY && uris.isNotEmpty()) startClean(uris, Origin.HOME)
    }

    // v1.4: a flow begun in the gallery keeps the gallery under it, so Back returns there.
    private fun base(o: Origin): List<StackItem> =
        if (o == Origin.HOME) stack.filter { it.route == Route.HOME || it.route == Route.GALLERY }.ifEmpty { listOf(newItem(Route.HOME)) } else emptyList()

    private fun beginFlow(o: Origin, busyText: String, then: suspend (SessionId, Services) -> Unit) {
        if (busy != null) return
        busy = busyText
        messages.clear()
        viewModelScope.launch {
            val id = try {
                app.parts.sessions.create()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                messages += AppMessage.error(app.getString(R.string.msg_unreadable, app.getString(R.string.msg_this_picture)))
                busy = null
                if (stack.isEmpty()) setStack(listOf(newItem(Route.HOME)), null)
                return@launch
            }
            session = id
            origin = o
            val s = servicesFor(id)
            services = s
            handle[K_SESSION] = id.value
            handle[K_ORIGIN] = o.code
            try {
                then(id, s)
            } finally {
                busy = null
            }
        }
    }

    private fun openPictures(uris: List<Uri>, o: Origin, join: Boolean) {
        val text = if (uris.size > 1) app.getString(R.string.opening_several, uris.size) else app.getString(R.string.opening)
        beginFlow(o, text) { id, s ->
            val base = base(o)
            if (!join) {
                when (val r = s.imaging.open(uris[0], id)) {
                    is OpenResult.Opened -> {
                        setStack(base, null)
                        pushEditor(EditorSnapshot.start(r.ref))
                    }
                    else -> {
                        messages += AppMessage.error(refusal(uris[0], r))
                        abortFlow()
                    }
                }
                return@beginFlow
            }
            val res = JoinStart.fromUris(s.imaging, id, uris)
            for (r in res.refused) messages += AppMessage.error(refusal(r.uri, r.result))
            when {
                res.doc != null -> {
                    setStack(base, null)
                    pushJoin(History.of(res.doc!!))
                }
                res.opened.size == 1 -> {
                    messages += AppMessage.info(app.getString(R.string.msg_join_needs_two))
                    setStack(base, null)
                    pushEditor(EditorSnapshot.start(res.opened.single()))
                }
                else -> abortFlow()
            }
        }
    }

    private fun startClean(uris: List<Uri>, o: Origin) {
        beginFlow(o, app.getString(R.string.opening)) { _, _ ->
            setStack(base(o), null)
            clean = emptyList()
            push(Route.CLEAN, uris.map { CleanInput.FromUri(it) })
        }
    }

    /** Nothing opened: the flow ends and the home (or the gallery it began in, v1.4) shows the messages. */
    private fun abortFlow() {
        endFlow(toHome = true, finish = false, keepGallery = true)
    }

    private fun refusal(uri: Uri, r: OpenResult): String {
        val name = displayName(uri) ?: app.getString(R.string.msg_this_picture)
        return when (r) {
            is OpenResult.Unreadable -> app.getString(R.string.msg_unreadable, name)
            else -> app.getString(R.string.msg_unsupported, name)
        }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun servicesFor(id: SessionId) = Services(app.parts.imaging, app.parts.mediaSaver, app.parts.sessions, app.picker, id)

    // ------------------------------------------------------------------ routes inside a flow

    private fun pushEditor(snapshot: EditorSnapshot) {
        editor = snapshot
        editorSaved = null
        push(Route.EDITOR, snapshot)
    }

    private fun pushJoin(h: History<JoinDoc>) {
        join = h
        joinSaved = null
        push(Route.JOIN, h)
    }

    /** JN-5: the join as it now stands goes to a fresh editor, with core/join's capped layout inside the ref. */
    fun onJoinNext(doc: JoinDoc) {
        if (stack.lastOrNull()?.route != Route.JOIN) return
        pushEditor(EditorSnapshot.start(SourceRef.Join(doc, layout(doc))))
    }

    /** OUT-5's third way in: the editor's unedited picture, already in the session. */
    fun onEditorRemoveMetadata(ref: SourceRef.File) {
        if (stack.lastOrNull()?.route != Route.EDITOR) return
        // R8b: the session written when the route is pushed must already hold the picture, or SessionMapping.fromState
        // refuses it ("a clean flow with no picture") until the clean screen's first report.
        clean = listOf(ref)
        push(Route.CLEAN, listOf(CleanInput.FromSession(ref)))
    }

    fun initialFor(entry: RouteEntry): Any? = initials[entry.id]

    fun entryFor(item: StackItem): RouteEntry = entries.getOrPut(item.id) { RouteEntry(item.id, item.route, app, null) }

    fun onEditorSnapshot(entryId: String, s: EditorSnapshot) {
        if (stack.none { it.id == entryId }) return
        if (s == editor) return
        editor = s
        persist()
    }

    fun onJoinHistory(entryId: String, h: History<JoinDoc>) {
        if (stack.none { it.id == entryId }) return
        if (h == join) return
        join = h
        persist()
    }

    fun onCleanRefs(entryId: String, refs: List<SourceRef.File>) {
        if (stack.none { it.id == entryId }) return
        if (refs == clean) return
        // The clean screen's refs start as an empty list and are collected from the start; that report must not wipe the
        // pictures the flow was opened with (R8b, and a restored clean flow). Refs only grow, so an empty one is never news.
        if (refs.isEmpty() && clean.isNotEmpty()) return
        clean = refs
        persist()
    }

    // ------------------------------------------------------------------ save sheet

    fun openSave(doc: EditDoc) {
        saveDoc = doc
    }

    fun closeSave() {
        saveDoc = null
    }

    fun onSaved(doc: EditDoc) {
        if (editor == null) return
        editorSaved = doc
        val src = doc.source
        if (join != null && src is SourceRef.Join) joinSaved = src.doc
        persist()
    }

    // ------------------------------------------------------------------ back and the guard

    private fun editorDirty(): Boolean = editor?.let { Guard.editorDirty(it.history, editorSaved) } ?: false
    private fun joinDirty(): Boolean = join?.let { Guard.joinDirty(it, joinSaved) } ?: false
    private fun flowDirty(): Boolean = (Route.EDITOR in stack.map { it.route } && editorDirty()) || (Route.JOIN in stack.map { it.route } && joinDirty())

    /** Back on the top route (the editor's own Back, the join's, the system's). */
    fun back() {
        if (guard != null || busy != null) return
        val routes = stack.map { it.route }
        if (routes.isEmpty()) return
        val action = BackStack.backAction(routes)
        val dirty = when (routes.last()) {
            Route.EDITOR -> editorDirty()
            Route.JOIN -> joinDirty()
            else -> false
        }
        if (dirty) guard = GuardRequest.Leave(action, routes.last() == Route.JOIN) else perform(action)
    }

    /**
     * ED-13 (v1.3): the editor's or the join's Home. The same guard and question as Back, then the whole flow ends at the
     * app's home screen (for an editor reached from a join too, and for a flow begun by a share: never out of the app).
     * The test is the whole flow's, since Home drops all of it; the body names the editor when it has the unsaved work.
     */
    fun home() {
        if (guard != null || busy != null) return
        val routes = stack.map { it.route }
        if (BackStack.flowRoutes(routes).isEmpty()) return
        val action = BackAction.END_FLOW_TO_HOME
        if (flowDirty()) {
            val editorHasIt = Route.EDITOR in routes && editorDirty()
            guard = GuardRequest.Leave(action, isJoin = !editorHasIt)
        } else {
            perform(action)
        }
    }

    /** The clean flow is done: back to the editor it came from, or the flow ends. */
    fun onCleanDone() {
        val routes = stack.map { it.route }
        if (routes.lastOrNull() != Route.CLEAN) return
        perform(BackStack.backAction(routes))
    }

    fun guardDiscard() {
        val g = guard ?: return
        guard = null
        when (g) {
            is GuardRequest.Leave -> perform(g.action)
            is GuardRequest.Replace -> replaceWith(g.launch)
        }
    }

    fun guardKeep() {
        guard = null
    }

    fun dismissMessages() {
        messages.clear()
    }

    /** Information lines time out by themselves (A-5); errors stay until dismissed. */
    fun timeOutInfo() {
        val left = AppMessages.afterTimeout(messages.toList())
        if (left.size != messages.size) {
            messages.clear()
            messages.addAll(left)
        }
    }

    private fun perform(action: BackAction) {
        when (action) {
            BackAction.POP -> pop()
            BackAction.END_FLOW_TO_HOME -> endFlow(toHome = true, finish = false)
            BackAction.END_FLOW_TO_GALLERY -> endFlow(toHome = true, finish = false, keepGallery = true)
            BackAction.FINISH -> endFlow(toHome = false, finish = true)
        }
    }

    private fun pop() {
        val top = stack.lastOrNull() ?: return
        when (top.route) {
            Route.EDITOR -> {
                editor = null
                editorSaved = null
                saveDoc = null
            }
            Route.JOIN -> {
                join = null
                joinSaved = null
            }
            Route.CLEAN -> clean = emptyList()
            else -> Unit
        }
        entries.remove(top.id)?.destroy()
        initials.remove(top.id)
        stack = stack.dropLast(1)
        saveStack()
        persist()
    }

    /** Ends the flow: its routes and view models go, its session is deleted. */
    private fun endFlow(toHome: Boolean, finish: Boolean, keepGallery: Boolean = false) {
        // v1.4: Back from a flow begun in the gallery keeps it; Home (ED-13) goes to the home screen itself.
        val kept = setOf(Route.HOME) + (if (keepGallery) setOf(Route.GALLERY) else emptySet())
        val keep = if (toHome) stack.filter { it.route in kept }.ifEmpty { listOf(newItem(Route.HOME)) } else emptyList()
        for (item in stack) if (keep.none { it.id == item.id }) {
            entries.remove(item.id)?.destroy()
            initials.remove(item.id)
        }
        session?.let { app.writer.delete(it) }
        clearFlowState()
        origin = Origin.HOME
        stack = keep
        saveStack()
        if (finish) finishRequested = true
    }

    private fun clearFlowState() {
        session = null
        services = null
        editor = null
        editorSaved = null
        join = null
        joinSaved = null
        clean = emptyList()
        saveDoc = null
        handle.remove<String>(K_SESSION)
        handle.remove<String>(K_ORIGIN)
    }

    // ------------------------------------------------------------------ the stack and its saved state

    private fun newItem(route: Route): StackItem {
        val n = (handle.get<Int>(K_NEXT) ?: 1)
        handle[K_NEXT] = n + 1
        return StackItem("e$n", route)
    }

    /** JVM cases only: a RouteEntry needs the main looper, so a case that drives this class without one sets this. */
    internal var noEntriesForTest: Boolean = false

    private fun push(route: Route, initial: Any?) {
        val item = newItem(route)
        if (!noEntriesForTest) entries[item.id] = RouteEntry(item.id, route, app, null)
        if (initial != null) initials[item.id] = initial
        stack = stack + item
        saveStack()
        persist()
    }

    private fun setStack(items: List<StackItem>, restored: Bundle?) {
        for (item in items) if (!entries.containsKey(item.id)) entries[item.id] = RouteEntry(item.id, item.route, app, restored?.getBundle(item.id))
        stack = items
        saveStack()
    }

    private fun saveStack() {
        handle[K_STACK] = ArrayList(stack.map { "${it.id}:${it.route.code}" })
    }

    /** The entries' saved registries, for the activity's saved state. */
    fun saveEntries(): Bundle = Bundle().also { b -> for (item in stack) entries[item.id]?.let { b.putBundle(item.id, it.save()) } }

    private fun persist() {
        val id = session ?: return
        val routes = stack.map { it.route }
        if (BackStack.flowRoutes(routes).isEmpty()) return
        val e = editor
        val j = join
        val state = SessionMapping.toState(
            FlowState(routes, origin, e, e?.let { Guard.indexOf(it.history, editorSaved) }, j, j?.let { Guard.indexOf(it, joinSaved) }, clean),
        )
        app.writer.write(id, state)
    }

    /**
     * For the app's device cases (read-only): the flow as the session file would hold it now, read back. It goes through the
     * same `SessionMapping.toState`, `SessionCodec` text and `SessionMapping.fromState` as a write and a restore, so a case
     * that compares it sees what a restore would get (A-7). Null when no flow is open or the state could not be read back.
     */
    internal val flowForTest: FlowState?
        get() = session?.let {
            val e = editor
            val j = join
            val f = FlowState(stack.map { it.route }, origin, e, e?.let { h -> Guard.indexOf(h.history, editorSaved) }, j, j?.let { h -> Guard.indexOf(h, joinSaved) }, clean)
            SessionMapping.fromState(com.highsierralabs.photobench.core.model.SessionCodec.decode(com.highsierralabs.photobench.core.model.SessionCodec.encode(SessionMapping.toState(f))))
        }
    internal val sessionForTest: SessionId? get() = session

    override fun onCleared() {
        for (e in entries.values) e.destroy()
        entries.clear()
    }

    companion object {
        private const val K_STACK = "pb.app.stack"
        private const val K_SESSION = "pb.app.session"
        private const val K_ORIGIN = "pb.app.origin"
        private const val K_NEXT = "pb.app.next"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as PhotoBenchApp
                AppViewModel(createSavedStateHandle(), app)
            }
        }
    }
}
