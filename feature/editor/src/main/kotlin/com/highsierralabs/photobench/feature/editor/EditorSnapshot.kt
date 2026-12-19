package com.highsierralabs.photobench.feature.editor

import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.SourceRef

/**
 * What the app persists of an editor (PL-4, architecture.md D-28): the undo history as `SessionState.editor` and the active
 * tool's [com.highsierralabs.photobench.contracts.EditorTool.id] in its extras. A proposal (a gesture in progress) is not part
 * of it. Immutable.
 */
data class EditorSnapshot(val history: History<EditDoc>, val toolId: String?) {
    companion object {
        /** History.of(EditDoc.unedited(source)): identity geometry, the whole picture, scale 1, no marks, no tool. */
        fun start(source: SourceRef): EditorSnapshot = EditorSnapshot(History.of(EditDoc.unedited(source)), null)
    }
}

/** What the editor asks the app to do. The editor calls the active session's finishPending() before raising Save or Back. */
sealed interface EditorEvent {
    /** Open the save sheet for this document (T08). */
    data class Save(val doc: EditDoc) : EditorEvent

    /** OUT-5's third entry point: only offered for an unedited single stored file (T09). */
    data class RemoveMetadata(val source: SourceRef.File) : EditorEvent

    /** Leave the editor. */
    data object Back : EditorEvent

    /**
     * (v1.3, ED-13) Go straight to the app's home screen, the whole flow ended. The app asks first, with Back's question,
     * when there are unsaved changes. Raised after the active session's finishPending() (a text draft is committed) and with
     * any leftover gesture proposal dropped; the active tool stays, so after the app's "Keep" the screen is as it was.
     *
     * [snapshot] is the editor's state taken after that (v1.3 review repairs, finding 1): what finishPending committed (a
     * typed text without Done) is in its history. The app judges and persists from it, not from the value its collector of
     * [EditorViewModel.snapshot] last received, which arrives only after the click has been handled.
     */
    data class Home(val snapshot: EditorSnapshot) : EditorEvent
}
