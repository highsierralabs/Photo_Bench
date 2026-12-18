package com.highsierralabs.photobench.core.model

/**
 * The undo and redo stack over any immutable value. No depth limit: ED-6 says "every edit in the session" (D-T00-10).
 * future.first() is what redo returns to.
 */
class History<T : Any> private constructor(val past: List<T>, val present: T, val future: List<T>) {
    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()
    val size: Int get() = past.size + 1 + future.size

    /** (v1.1, ED-9) The value the history was opened with: the oldest in [past], or [present] when past is empty. */
    val first: T get() = if (past.isEmpty()) present else past[0]

    /** (v1.1) Whether [reset] would add a step: [first] differs from [present]. */
    val canReset: Boolean get() = first != present

    /** (v1.1, ED-9) push(first): one undoable step back to the opened value, the future cleared as by any push; this when !canReset. */
    fun reset(): History<T> = push(first)

    /** this when next == present; otherwise next becomes present and the future is cleared. */
    fun push(next: T): History<T> = if (next == present) this else History(past + present, next, emptyList())

    /** this at the start. */
    fun undo(): History<T> = if (past.isEmpty()) this else History(past.dropLast(1), past.last(), listOf(present) + future)

    /** this at the end. */
    fun redo(): History<T> = if (future.isEmpty()) this else History(past + present, future.first(), future.drop(1))

    /** No undo step. */
    fun replacePresent(value: T): History<T> = History(past, value, future)

    override fun equals(other: Any?): Boolean =
        other is History<*> && other.past == past && other.present == present && other.future == future

    override fun hashCode(): Int = (past.hashCode() * 31 + present.hashCode()) * 31 + future.hashCode()

    override fun toString(): String = "History(past=${past.size}, present=$present, future=${future.size})"

    companion object {
        fun <T : Any> of(initial: T): History<T> = History(emptyList(), initial, emptyList())
        fun <T : Any> restore(past: List<T>, present: T, future: List<T>): History<T> = History(past.toList(), present, future.toList())
    }
}

/** A history plus a live proposal: the semantics of ToolHost (contracts) as one pure value. */
data class EditSession<T : Any>(val history: History<T>, val proposal: T? = null) {
    /** The proposal while there is one, else the committed value. */
    val shown: T get() = proposal ?: history.present
    val committed: T get() = history.present
    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo

    /** Leaves the history alone. */
    fun propose(value: T): EditSession<T> = copy(proposal = value)

    /** Pushes unless equal to committed; the proposal is dropped. */
    fun commit(value: T): EditSession<T> = EditSession(history.push(value), null)

    fun cancel(): EditSession<T> = if (proposal == null) this else copy(proposal = null)

    /** The proposal is dropped. */
    fun undo(): EditSession<T> = EditSession(history.undo(), null)

    /** The proposal is dropped. */
    fun redo(): EditSession<T> = EditSession(history.redo(), null)

    /** (v1.1) history.canReset: the committed value differs from the first. */
    val canReset: Boolean get() = history.canReset

    /** (v1.1, ED-9) history.reset(); the proposal is dropped. */
    fun reset(): EditSession<T> = EditSession(history.reset(), null)

    companion object {
        fun <T : Any> of(initial: T): EditSession<T> = EditSession(History.of(initial))
    }
}
