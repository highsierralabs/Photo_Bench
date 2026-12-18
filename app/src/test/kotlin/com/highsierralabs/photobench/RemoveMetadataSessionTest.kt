package com.highsierralabs.photobench

import androidx.compose.runtime.MutableState
import androidx.lifecycle.SavedStateHandle
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.contracts.SessionStore
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SessionCodec
import com.highsierralabs.photobench.core.model.SessionState
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.feature.editor.EditorSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * R8b (PL-4): Remove metadata from the editor must leave a session that restores. The real AppViewModel is driven here with
 * its private flow state put in place by reflection (no Android looper is available on the JVM, so no RouteEntry is made:
 * noEntriesForTest) and a session store that records what the process-wide writer writes.
 */
class RemoveMetadataSessionTest {
    private class RecordingStore : SessionStore {
        val writes = CopyOnWriteArrayList<SessionState>()
        override val root: File get() = File(".")
        override suspend fun create(): SessionId = error("not used")
        override fun folder(id: SessionId): File = error("not used")
        override suspend fun write(id: SessionId, state: SessionState) { writes += state }
        override suspend fun read(id: SessionId): SessionState? = null
        override suspend fun latest(): SessionId? = null
        override suspend fun delete(id: SessionId) = Unit
        override suspend fun deleteOlderThan(maxAgeDays: Int): Int = 0
    }

    private class Rig {
        val store = RecordingStore()
        val ref = SourceRef.File("s-1/p.jpg", PictureFormat.JPEG, IntSize(400, 300), 1, "p.jpg", "image/jpeg")
        val editor = EditorSnapshot.start(ref)
        val vm: AppViewModel

        init {
            val app = PhotoBenchApp()
            poke(app, "writer\$delegate", lazyOf(SessionWriter(store, CoroutineScope(Dispatchers.Unconfined))))
            vm = AppViewModel(SavedStateHandle(), app)
            vm.noEntriesForTest = true
            // An editor flow begun at the home, as openPictures leaves it.
            val f = vm.javaClass.getDeclaredField("session").also { it.isAccessible = true }
            f.set(vm, if (f.type == String::class.java) "s-1" else SessionId("s-1"))
            poke(vm, "editor", editor)
            @Suppress("UNCHECKED_CAST")
            (peek(vm, "stack\$delegate") as MutableState<List<StackItem>>).value =
                listOf(StackItem("e1", Route.HOME), StackItem("e2", Route.EDITOR))
        }

        /** The flow the session file would restore to, from the latest state the writer wrote. */
        fun restored(): FlowState? {
            Thread.sleep(100)
            val state = store.writes.lastOrNull() ?: return null
            return SessionMapping.fromState(SessionCodec.decode(SessionCodec.encode(state)))
        }

        companion object {
            private fun peek(target: Any, name: String): Any? = target.javaClass.getDeclaredField(name).also { it.isAccessible = true }.get(target)
            private fun poke(target: Any, name: String, value: Any?) = target.javaClass.getDeclaredField(name).also { it.isAccessible = true }.set(target, value)
        }
    }

    @Test
    fun theSessionRightAfterRemoveMetadataRestoresToTheCleanScreenOverTheEditor() {
        val r = Rig()
        r.vm.onEditorRemoveMetadata(r.ref)
        val flow = r.restored()
        assertNotNull("the persisted session cannot be restored (a clean flow with no picture)", flow)
        assertEquals(listOf(Route.HOME, Route.EDITOR, Route.CLEAN), flow!!.routes)
        assertEquals(r.editor.history.present, flow.editor!!.history.present)
        assertEquals(listOf(r.ref), flow.clean)
    }

    /** The clean screen's refs flow starts as an empty list, and AppRoot collects it from the start: that first report must not wipe the picture. */
    @Test
    fun theCleanScreensFirstEmptyReportThenItsRefLoseNothingAndDoubleNothing() {
        val r = Rig()
        r.vm.onEditorRemoveMetadata(r.ref)
        val cleanEntry = r.vm.stack.last().id
        r.vm.onCleanRefs(cleanEntry, emptyList())
        val afterEmpty = r.restored()
        assertNotNull("after the clean screen's first (empty) report the session cannot be restored", afterEmpty)
        assertEquals(listOf(r.ref), afterEmpty!!.clean)
        r.vm.onCleanRefs(cleanEntry, listOf(r.ref))
        assertEquals(listOf(r.ref), r.restored()!!.clean)
    }
}
