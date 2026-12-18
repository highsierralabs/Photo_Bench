package com.highsierralabs.photobench.feature.join

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * The join screen's one message at a time for the snackbar, shown once (T07 J-4): [say] puts a message in and bumps [id]
 * (so the same text twice shows twice); the screen [take]s it when it shows it, which empties the slot. A screen that
 * leaves composition (to the editor) and comes back runs its effect again with the same id and finds nothing to replay.
 */
internal class MessageSlot {
    /** Changes with each message; the screen's effect is keyed on it. */
    var id by mutableIntStateOf(0)
        private set

    private var pending: String? = null

    fun say(text: String) {
        pending = text
        id++
    }

    /** The message not yet shown, once; null after that. */
    fun take(): String? {
        val m = pending
        pending = null
        return m
    }
}
