package com.highsierralabs.photobench

import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.SessionState
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.feature.editor.EditorSnapshot

/** What the app keeps of one flow, as the session file holds it (PL-4, D-28). Pure. */
data class FlowState(
    val routes: List<Route>,
    val origin: Origin,
    val editor: EditorSnapshot? = null,
    /** Where the last save was in the editor's history (all documents, oldest first), for the guard. */
    val editorSavedIndex: Int? = null,
    val join: History<JoinDoc>? = null,
    /** Where the join stood (in its history) when an editor opened on it last saved. */
    val joinSavedIndex: Int? = null,
    val clean: List<SourceRef.File> = emptyList(),
)

/** FlowState to SessionState and back. Pure; the codec itself is core/model's SessionCodec. */
object SessionMapping {
    const val KEY_TOOL = "editor.tool"
    const val KEY_ORIGIN = "origin"
    const val KEY_EDITOR_SAVED = "editor.savedIndex"
    const val KEY_JOIN_SAVED = "join.savedIndex"

    fun toState(f: FlowState): SessionState {
        val extras = LinkedHashMap<String, String>()
        extras[KEY_ORIGIN] = f.origin.code
        f.editor?.toolId?.let { extras[KEY_TOOL] = it }
        f.editorSavedIndex?.let { extras[KEY_EDITOR_SAVED] = it.toString() }
        f.joinSavedIndex?.let { extras[KEY_JOIN_SAVED] = it.toString() }
        return SessionState(
            screen = BackStack.encode(f.routes),
            editor = f.editor?.history,
            join = f.join,
            clean = f.clean,
            extras = extras,
        )
    }

    /**
     * Null when the state cannot rebuild its screens: an unknown screen or origin, or a route whose data is missing (an
     * editor without its history, a join without its own, a clean flow with no picture).
     */
    fun fromState(s: SessionState): FlowState? {
        val routes = BackStack.decode(s.screen) ?: return null
        val origin = Origin.ofCode(s.extras[KEY_ORIGIN]) ?: return null
        if (Route.EDITOR in routes && s.editor == null) return null
        if (Route.JOIN in routes && s.join == null) return null
        if (Route.CLEAN in routes && s.clean.isEmpty()) return null
        if (BackStack.flowRoutes(routes).isEmpty()) return null
        return FlowState(
            routes = routes,
            origin = origin,
            editor = s.editor?.takeIf { Route.EDITOR in routes }?.let { EditorSnapshot(it, s.extras[KEY_TOOL]) },
            editorSavedIndex = s.extras[KEY_EDITOR_SAVED]?.toIntOrNull(),
            join = s.join?.takeIf { Route.JOIN in routes },
            joinSavedIndex = s.extras[KEY_JOIN_SAVED]?.toIntOrNull(),
            clean = if (Route.CLEAN in routes) s.clean else emptyList(),
        )
    }
}
