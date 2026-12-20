package com.highsierralabs.photobench

import android.app.Application
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.highsierralabs.photobench.contracts.PicturePicker
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.contracts.SessionStore
import com.highsierralabs.photobench.core.model.SessionState
import com.highsierralabs.photobench.imaging.ImagingParts
import com.highsierralabs.photobench.ui.common.ColourStyle
import com.highsierralabs.photobench.ui.common.SystemPicturePicker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * The process's parts, built once (T10 M2): imaging with T06's painter and T02's stripper, so the screen and every saved file
 * draw marks the same way (ED-7) and every saved file is stripped (OUT-4); one system picker; the one session writer (D-28).
 */
class PhotoBenchApp : Application() {
    /** Work that must outlive a screen: session writes and the start-up clean-up. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val parts: ImagingParts by lazy { AppWiring.imagingParts(this) }

    /**
     * Set by an instance the launcher started on top of an existing task of this app (A-4), which then finishes; the
     * instance below takes it on resume and shows its flow as one begun at the home.
     */
    @Volatile var launcherReturn: Boolean = false

    val picker: PicturePicker = SystemPicturePicker()

    val writer: SessionWriter by lazy { SessionWriter(parts.sessions, appScope) }

    private val colourStore by lazy { ColourStyleStore(this) }

    /**
     * (v1.5) The colours the user chose on the home, neutral until they choose. Compose state for the whole process, so
     * every open instance of the activity changes at once; read from the preferences before the first screen is drawn.
     */
    var colourStyle: ColourStyle by mutableStateOf(ColourStyle.NEUTRAL)
        private set

    fun chooseColours(style: ColourStyle) {
        colourStyle = style
        colourStore.save(style)
    }

    override fun onCreate() {
        super.onCreate()
        colourStyle = colourStore.load()
        appScope.launch {
            runCatching { parts.sessions.deleteOlderThan() }
                .onSuccess { if (it > 0) Log.i(TAG, "deleted $it old session(s)") }
                .onFailure { Log.w(TAG, "session clean-up failed: ${it.javaClass.simpleName}") }
        }
    }

    companion object {
        const val TAG = "PhotoBench"
    }
}

/**
 * The one writer of session files (architecture.md D-28). write() and delete() return at once; a single coroutine applies them
 * in order, and of several writes waiting for one session only the latest is written. A session deleted is never written again.
 */
class SessionWriter(private val sessions: SessionStore, scope: CoroutineScope) {
    private sealed interface Op {
        val id: SessionId
        data class Write(override val id: SessionId, val state: SessionState) : Op
        data class Delete(override val id: SessionId) : Op
    }

    private val ops = Channel<Op>(Channel.UNLIMITED)
    private val deleted = HashSet<String>()

    init {
        scope.launch {
            for (first in ops) {
                val batch = ArrayList<Op>()
                batch += first
                while (true) batch += ops.tryReceive().getOrNull() ?: break
                // The last op of each session wins; a delete anywhere in the batch wins over its writes.
                val last = LinkedHashMap<String, Op>()
                for (op in batch) {
                    val prev = last[op.id.value]
                    last[op.id.value] = if (prev is Op.Delete) prev else op
                }
                for (op in last.values) {
                    try {
                        when (op) {
                            is Op.Write -> if (op.id.value !in deleted) sessions.write(op.id, op.state)
                            is Op.Delete -> {
                                deleted += op.id.value
                                sessions.delete(op.id)
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(PhotoBenchApp.TAG, "session ${if (op is Op.Write) "write" else "delete"} failed: ${e.javaClass.simpleName}")
                    }
                }
            }
        }
    }

    fun write(id: SessionId, state: SessionState) {
        ops.trySend(Op.Write(id, state))
    }

    fun delete(id: SessionId) {
        ops.trySend(Op.Delete(id))
    }
}
