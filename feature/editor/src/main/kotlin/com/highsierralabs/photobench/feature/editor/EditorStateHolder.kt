package com.highsierralabs.photobench.feature.editor

import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.EditSession

/**
 * The editor's state as one pure value holder over [EditSession] (ToolHost's rules, contracts KDoc): propose never touches
 * the history; commit pushes once (a document equal to the committed one pushes nothing) and drops the proposal; cancel drops
 * the proposal. Before an undo, a redo, a tool switch, a save and Back it calls [finishPending] (the active tool session's).
 *
 * [onChange] is called after every change of [session] or [toolId]; [snapshot] changes only on a commit that pushed, an
 * undo, a redo or a tool switch, never on a proposal. Not thread-safe: main thread.
 */
class EditorStateHolder(initial: EditorSnapshot) {
    var session: EditSession<EditDoc> = EditSession(initial.history)
        private set

    /** The active tool, or null. Never an id outside [knownTools] once those are set. */
    var toolId: String? = initial.toolId
        private set

    /** The ids of the tools the screen offers; null until the screen says. An unknown id is ignored. */
    var knownTools: Set<String>? = null
        private set

    /** The active tool session's finishPending (set by the screen; a no-op when no tool is active). */
    var finishPending: () -> Unit = {}

    /** Called after every change. */
    var onChange: () -> Unit = {}

    val shown: EditDoc get() = session.shown
    val committed: EditDoc get() = session.committed
    val canUndo: Boolean get() = session.canUndo
    val canRedo: Boolean get() = session.canRedo

    val snapshot: EditorSnapshot get() = EditorSnapshot(session.history, toolId)

    fun setTools(ids: Collection<String>) {
        val set = ids.toSet()
        if (set == knownTools) return
        knownTools = set
        if (toolId != null && toolId !in set) {
            toolId = null
            onChange()
        }
    }

    fun propose(doc: EditDoc) {
        set(session.propose(doc))
    }

    fun commit(doc: EditDoc) {
        set(session.commit(doc))
    }

    fun cancel() {
        set(session.cancel())
    }

    fun undo() {
        finishPending()
        set(session.undo())
    }

    fun redo() {
        finishPending()
        set(session.redo())
    }

    /** (v1.1, ED-9) Whether Reset would add a step: the committed document differs from the one the history was opened with. */
    val canReset: Boolean get() = session.canReset

    /**
     * (v1.1, ED-9) Back to the document as opened, as one undoable step (History.reset: push(first)). Pending work is
     * treated as by [undo]: the active session's finishPending first, then the proposal is dropped. The tool stays.
     */
    fun reset() {
        finishPending()
        set(session.reset())
    }

    /** null deselects. An id the screen does not offer is ignored (returns false). Selecting the active tool deselects it. */
    fun selectTool(id: String?): Boolean {
        val known = knownTools
        if (id != null && known != null && id !in known) return false
        val next = if (id == toolId) null else id
        if (next == toolId) return true
        finishPending()
        // A tool's proposal belongs to that tool's gesture: it does not outlive the switch.
        session = session.cancel()
        toolId = next
        onChange()
        return true
    }

    /** The document to save, after the active session finished what is pending. */
    fun prepareSave(): EditDoc {
        finishPending()
        return session.committed
    }

    /** Back with a tool active deselects it (returns false); with none, finishes and returns true (leave the screen). */
    fun back(): Boolean {
        if (toolId != null) {
            selectTool(null)
            return false
        }
        finishPending()
        return true
    }

    /**
     * (v1.3, ED-13) Before the screen raises Home: the active session's finishPending (as Back and Save), then a leftover
     * proposal is dropped (as Undo and Reset). The tool stays (unlike Back), so after the app's "Keep" nothing has moved.
     * Returns the snapshot after both, for [EditorEvent.Home] (v1.3 review repairs, finding 1).
     */
    fun home(): EditorSnapshot {
        finishPending()
        set(session.cancel())
        return snapshot
    }

    private fun set(next: EditSession<EditDoc>) {
        if (next === session) return
        session = next
        onChange()
    }
}
