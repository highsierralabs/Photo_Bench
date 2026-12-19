package com.highsierralabs.photobench.feature.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.contracts.Services
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.ToolHost
import com.highsierralabs.photobench.contracts.ToolSession
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.EditSession
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.ui.common.ViewportState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The editor's state across configuration changes: the history and a pending proposal ([EditorStateHolder]), the active
 * tool, the preview and the viewport's view. It is the editor's [ToolHost] for the active tool. Main thread.
 *
 * After process death the app rebuilds it from a restored [EditorSnapshot] (D-28); the preview reloads, the zoom does not.
 */
class EditorViewModel(private val services: Services, initial: EditorSnapshot) : ViewModel() {
    private val holder = EditorStateHolder(initial)

    private var sessionState by mutableStateOf(holder.session)
    private var toolIdState by mutableStateOf(holder.toolId)
    private var frameState by mutableStateOf(ToolFrame.OUTPUT)
    private var previewState by mutableStateOf<Preview?>(null)
    private var previewFailed by mutableStateOf<String?>(null)
    private var previewRequested = false

    private val snapshotFlow = MutableStateFlow(holder.snapshot)

    /** Changes on a commit that pushed, an undo, a redo or a tool switch; never per frame. The app persists it (D-28). */
    val snapshot: StateFlow<EditorSnapshot> = snapshotFlow.asStateFlow()

    /** The viewport's view, kept here so rotation keeps the zoom and the centre. */
    val viewport: ViewportState = ViewportState()

    /** The viewport's bounds in the window (px), for tests and the debug host's probe. */
    var viewportInWindow: Rect by mutableStateOf(Rect.Zero)
        internal set

    val imaging: Imaging get() = services.imaging

    val session: EditSession<EditDoc> get() = sessionState
    val shown: EditDoc get() = sessionState.shown
    val committed: EditDoc get() = sessionState.committed
    val toolId: String? get() = toolIdState

    /** The frame the viewport shows: the active tool's, OUTPUT with none. */
    val frame: ToolFrame get() = frameState

    /** Null while loading. */
    val preview: Preview? get() = previewState

    /** A message when the preview could not be loaded, else null. */
    val previewError: String? get() = previewFailed

    init {
        holder.onChange = {
            sessionState = holder.session
            toolIdState = holder.toolId
            val last = snapshotFlow.value
            // History.push returns the same instance for an equal document, so identity tells a real change.
            if (last.history !== holder.session.history || last.toolId != holder.toolId) snapshotFlow.value = holder.snapshot
        }
    }

    /** The preview's px per upright source px (at most 1), once it is asked for. */
    private var previewScaleValue = 1.0

    /**
     * (v1.2, ED-10) The full-screen Preview is open. Plain state here, not saved state: a rotation keeps it open (at fit),
     * process death forgets it (PL-4). Opening and closing touch neither the document nor the history.
     */
    var previewOpen: Boolean by mutableStateOf(false)
        private set

    /** Opens the Preview once the screen's preview has loaded; nothing is committed or finished (ED-10: read-only). */
    fun openPreview() {
        if (previewState != null) previewOpen = true
    }

    fun closePreview() {
        previewOpen = false
    }

    /** The host the active tool talks to. Every value is snapshot-backed. */
    val host: ToolHost = object : ToolHost, EditorPictureHost {
        override val imaging: Imaging get() = services.imaging
        override val preview: Preview? get() = previewState
        override val previewScale: Double get() = previewScaleValue
        override val shown: EditDoc get() = sessionState.shown
        override val committed: EditDoc get() = sessionState.committed
        override val sourceSize: IntSize get() = sessionState.shown.sourceSize
        override val frame: ToolFrame get() = frameState
        override val frameToScreen: Affine get() = viewport.contentToScreen
        override val sourceToScreen: Affine get() = ViewMatrices.sourceToScreen(sessionState.shown, frameState, viewport.contentToScreen)
        override val viewportSize: IntSize get() = viewport.viewportSize
        override fun propose(doc: EditDoc) = holder.propose(doc)
        override fun commit(doc: EditDoc) = holder.commit(doc)
        override fun cancel() = holder.cancel()
    }

    /** Loads the preview once, at a long side of at least Limits.PREVIEW_LONG_SIDE (architecture.md §5). */
    fun requestPreview(windowLongSidePx: Int) {
        if (previewRequested) return
        previewRequested = true
        val longSide = maxOf(Limits.PREVIEW_LONG_SIDE, windowLongSidePx)
        val source = holder.committed.source
        val sourceLong = holder.committed.sourceSize.longSide
        if (sourceLong > 0) previewScaleValue = minOf(1.0, longSide.toDouble() / sourceLong)
        viewModelScope.launch {
            try {
                previewState = services.imaging.loadPreview(source, longSide)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                previewFailed = "The picture could not be shown."
            }
        }
    }

    fun undo() = holder.undo()
    fun redo() = holder.redo()

    /** (v1.1, ED-9) Back to the opened document, one undoable step; handled like [undo] as to pending work and the tool. */
    fun reset() = holder.reset()

    /** Selecting the active tool deselects it; an id the screen does not offer is ignored. The view fits the new frame. */
    fun selectTool(id: String?) {
        val before = holder.toolId
        holder.selectTool(id)
        if (holder.toolId != before) viewport.fit()
    }

    /** The document to save, after the active tool finished what is pending. */
    fun prepareSave(): EditDoc = holder.prepareSave()

    /** True when the screen should be left (no tool was active). */
    fun back(): Boolean {
        val before = holder.toolId
        val leave = holder.back()
        if (holder.toolId != before) viewport.fit()
        return leave
    }

    /**
     * (v1.3, ED-13) The event the screen raises for Home: pending work finished, a leftover proposal dropped, the tool left
     * open, and the snapshot taken after that (v1.3 review repairs, finding 1: a text typed without Done is in it).
     */
    fun home(): EditorEvent.Home = EditorEvent.Home(holder.home())

    /** "Remove metadata" is offered for an unedited single stored file. */
    val removeMetadataSource: SourceRef.File?
        get() {
            val c = sessionState.committed
            return if (c.isUnedited) c.source as? SourceRef.File else null
        }

    internal fun setTools(ids: List<String>) = holder.setTools(ids)

    internal fun setFrame(frame: ToolFrame) {
        if (frameState != frame) frameState = frame
    }

    internal fun attach(session: ToolSession?) {
        holder.finishPending = { session?.finishPending() }
    }

    override fun onCleared() {
        previewState?.release()
        previewState = null
    }

    companion object {
        fun factory(services: Services, initial: EditorSnapshot): ViewModelProvider.Factory = viewModelFactory {
            initializer { EditorViewModel(services, initial) }
        }
    }
}
