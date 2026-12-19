package com.highsierralabs.photobench

import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.Limits

/** One screen on the back stack (T10 §2, "Route"). code is what the session file's screen field holds. */
enum class Route(val code: String) {
    HOME("home"), JOIN("join"), EDITOR("editor"), CLEAN("clean"), ABOUT("about"),

    /** (v1.4, GL-*) The gallery: like the home and the help screen, not part of a flow; flows opened from it sit above it. */
    GALLERY("gallery");

    companion object {
        fun ofCode(code: String): Route? = entries.firstOrNull { it.code == code }
    }
}

/** How the current flow began. */
enum class Origin(val code: String) {
    HOME("home"), SHARE_EDIT("share"), SHARE_CLEAN("shareClean");

    val isShare: Boolean get() = this != HOME

    companion object {
        fun ofCode(code: String?): Origin? = entries.firstOrNull { it.code == code }
    }
}

/** Why a launch carries a message. */
enum class LaunchNote { NONE, JOIN_TRIMMED_TO_NINE, NOTHING_SHARED }

/** What an intent asks for (pure: the URIs are of any type, so the JVM tests need no android.net.Uri). */
sealed interface Launch<out U> {
    data object Home : Launch<Nothing>
    data class Edit<U>(val uri: U) : Launch<U>
    data class Join<U>(val uris: List<U>, val note: LaunchNote = LaunchNote.NONE) : Launch<U>
    data class Clean<U>(val uris: List<U>) : Launch<U>

    /** A share with no stream: the home, with a message. */
    data object Empty : Launch<Nothing>
}

object IntentRouting {
    const val ACTION_MAIN = "android.intent.action.MAIN"
    const val ACTION_SEND = "android.intent.action.SEND"
    const val ACTION_SEND_MULTIPLE = "android.intent.action.SEND_MULTIPLE"
    const val ALIAS_CLASS = "com.highsierralabs.photobench.RemoveMetadataAlias"

    /** The component a share arrived at is the alias: intent.component.className, D-13. */
    fun isAlias(componentClass: String?): Boolean = componentClass == ALIAS_CLASS

    /**
     * MAIN (or anything that is not a share) gives Home. SEND or SEND_MULTIPLE: the URIs are EXTRA_STREAM in the order received,
     * or ClipData's when EXTRA_STREAM is absent; to the alias every URI goes to the clean flow; otherwise one opens the editor,
     * two to nine a join, more than nine the first nine and a note.
     */
    fun <U> route(action: String?, componentClass: String?, stream: List<U>, clip: List<U>): Launch<U> {
        if (action != ACTION_SEND && action != ACTION_SEND_MULTIPLE) return Launch.Home
        val uris = (if (stream.isNotEmpty()) stream else clip).distinct()
        if (uris.isEmpty()) return Launch.Empty
        if (isAlias(componentClass)) return Launch.Clean(uris)
        return when {
            uris.size == 1 -> Launch.Edit(uris[0])
            uris.size <= Limits.JOIN_MAX_CELLS -> Launch.Join(uris)
            else -> Launch.Join(uris.take(Limits.JOIN_MAX_CELLS), LaunchNote.JOIN_TRIMMED_TO_NINE)
        }
    }
}

/** One route on the stack with the id of its entry (its ViewModelStore and saved state). */
data class StackItem(val id: String, val route: Route)

/** What Back does on the top of a stack. */
enum class BackAction {
    /** Pop the top route; the flow goes on. */
    POP,

    /** The top is the flow's first route and the flow began at the home: end the flow, show the home. */
    END_FLOW_TO_HOME,

    /** (v1.4) The top is the flow's first route and the flow began in the gallery: end the flow, show the gallery. */
    END_FLOW_TO_GALLERY,

    /** The top is the flow's first route of a share, or the home itself: end the flow and finish the activity. */
    FINISH,
}

object BackStack {
    /** "home>join>editor". */
    fun encode(routes: List<Route>): String = routes.joinToString(">") { it.code }

    /** Null when empty or any part is unknown. */
    fun decode(text: String): List<Route>? {
        if (text.isBlank()) return null
        val parts = text.split('>').map { Route.ofCode(it) ?: return null }
        return parts.ifEmpty { null }
    }

    /** What Back does with this stack (never empty). */
    fun backAction(routes: List<Route>): BackAction {
        if (routes.size <= 1) return BackAction.FINISH
        val top = routes.last()
        if (top == Route.ABOUT || top == Route.GALLERY) return BackAction.POP
        val below = routes[routes.size - 2]
        return when (below) {
            Route.HOME -> BackAction.END_FLOW_TO_HOME
            Route.GALLERY -> BackAction.END_FLOW_TO_GALLERY
            else -> BackAction.POP
        }
    }

    /** The routes that are not part of a flow: the home, the help screen and (v1.4) the gallery. */
    fun isBase(route: Route): Boolean = route == Route.HOME || route == Route.ABOUT || route == Route.GALLERY

    /**
     * (v1.4, review round 1, number 4) What a stack keeps when its flow cannot be restored: its routes that are not part of a
     * flow (the home, and the gallery a flow was opened from, with their saved state), or the home alone.
     */
    fun <T> keepBase(items: List<T>, route: (T) -> Route): List<T> = items.filter { isBase(route(it)) && route(it) != Route.ABOUT }

    /** The flow's routes: everything above the home (and the gallery). */
    fun flowRoutes(routes: List<Route>): List<Route> = routes.filter { !isBase(it) }
}

/** One line of the message bar (pb.message). An error (a refusal, a failed restore) stays until dismissed; information times out. */
data class AppMessage(val text: String, val error: Boolean) {
    companion object {
        fun info(text: String) = AppMessage(text, error = false)
        fun error(text: String) = AppMessage(text, error = true)
    }
}

/** When the message bar's lines go by themselves (pre-review fix A-5: the bar covered the bottom controls). Pure. */
object AppMessages {
    /** About 4 s for information. */
    const val INFO_TIMEOUT_MS: Long = 4_000

    /** How long until the information lines go, or null when there are none (errors never time out). */
    fun timeoutMs(messages: List<AppMessage>): Long? = if (messages.any { !it.error }) INFO_TIMEOUT_MS else null

    /** What is left once the information lines have timed out: the errors. */
    fun afterTimeout(messages: List<AppMessage>): List<AppMessage> = messages.filter { it.error }
}

/** The guard's conditions (T10 §5 M3). Pure. */
object Guard {
    /** All the history's documents, oldest first. */
    fun <T : Any> all(h: History<T>): List<T> = h.past + h.present + h.future

    /**
     * An editor asks before its document is dropped when the current document differs from the last saved one, or from the
     * start when it was never saved (so at least one commit was made).
     */
    fun editorDirty(h: History<EditDoc>, saved: EditDoc?): Boolean = h.present != (saved ?: all(h).first())

    /** A join asks when it has a commit that has not reached a save (from an editor opened on the join as it then stood). */
    fun joinDirty(h: History<JoinDoc>, saved: JoinDoc?): Boolean = h.present != all(h).first() && h.present != saved

    /** The index of doc in the history (the last one equal), or null: what the session file keeps of the saved document. */
    fun <T : Any> indexOf(h: History<T>, doc: T?): Int? = doc?.let { d -> all(h).indexOfLast { it == d }.takeIf { it >= 0 } }

    /** The document at index in the history, or null. */
    fun <T : Any> at(h: History<T>, index: Int?): T? = index?.let { all(h).getOrNull(it) }
}
