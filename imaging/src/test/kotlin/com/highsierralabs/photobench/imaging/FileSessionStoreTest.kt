package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SessionState
import com.highsierralabs.photobench.core.model.SourceRef
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class FileSessionStoreTest {
    private val tmp: File = Files.createTempDirectory("pb-t04-sessions").toFile()
    private val root = File(tmp, "sessions")
    private val cache = File(tmp, "export")
    private val logged = ArrayList<String>()
    private var clock = 1_800_000_000_000L
    private val store = FileSessionStore(root, cache, { logged += it }, { clock })

    @After
    fun clean() {
        tmp.deleteRecursively()
    }

    private fun state(screen: String): SessionState {
        val ref = SourceRef.File("s-1/src-01.jpg", PictureFormat.JPEG, IntSize(40, 30), 6, "a.jpg", "image/jpeg")
        return SessionState(screen, editor = History.of(EditDoc.unedited(ref)), extras = mapOf("k" to "v"))
    }

    @Test
    fun writeThenReadRoundTrips() = runBlocking {
        val id = store.create()
        assertTrue(store.folder(id).isDirectory)
        assertEquals(File(root, id.value), store.folder(id))
        val s = state("editor")
        store.write(id, s)
        assertEquals(s, store.read(id))
        assertFalse(File(store.folder(id), FileSessionStore.STATE_NEW).exists())
    }

    @Test
    fun interruptedWriteLeavesOldState() = runBlocking {
        val id = store.create()
        store.write(id, state("one"))
        // A crash after the .new file was half written: the old state stays the one read.
        File(store.folder(id), FileSessionStore.STATE_NEW).writeText("{\"format\":\"photobench-sess")
        assertEquals("one", store.read(id)?.screen)
        store.write(id, state("two"))
        assertEquals("two", store.read(id)?.screen)
        assertFalse(File(store.folder(id), FileSessionStore.STATE_NEW).exists())
    }

    @Test
    fun missingIsNull() = runBlocking {
        assertNull(store.read(SessionId("s-none")))
        val id = store.create()
        assertNull(store.read(id))
        assertNull(FileSessionStore(File(tmp, "nothing"), null).latest())
    }

    @Test
    fun corruptIsNullAndNotThrown() = runBlocking {
        val id = store.create()
        File(store.folder(id), FileSessionStore.STATE).writeText("{\"format\":\"photobench-session\",\"version\":1,\"kind\":\"state\",\"secret\":\"VALUE-123\"")
        assertNull(store.read(id))
        assertEquals(1, logged.size)
        assertFalse("the log carries content", logged[0].contains("VALUE-123"))
    }

    @Test
    fun latestIsNewest() = runBlocking {
        val a = store.create(); store.write(a, state("a"))
        val b = store.create(); store.write(b, state("b"))
        File(store.folder(a), FileSessionStore.STATE).setLastModified(clock - 10_000)
        File(store.folder(b), FileSessionStore.STATE).setLastModified(clock - 5_000)
        assertEquals(b, store.latest())
        File(store.folder(a), FileSessionStore.STATE).setLastModified(clock - 1_000)
        assertEquals(a, store.latest())
        store.create() // a folder with no state does not count
        assertEquals(a, store.latest())
    }

    @Test
    fun deleteOlderThanSevenDaysKeepsRecent() = runBlocking {
        val day = 24L * 60 * 60 * 1000
        val old = store.create(); store.write(old, state("old"))
        val recent = store.create(); store.write(recent, state("recent"))
        File(store.folder(old), "src-01.jpg").writeText("x")
        store.folder(old).walkTopDown().forEach { it.setLastModified(clock - 8 * day) }
        store.folder(recent).walkTopDown().forEach { it.setLastModified(clock - 6 * day) }
        cache.mkdirs(); File(cache, "pb-out-1.jpg").writeText("y")
        assertEquals(1, store.deleteOlderThan())
        assertFalse(store.folder(old).exists())
        assertTrue(store.folder(recent).exists())
        assertTrue(cache.listFiles()!!.isEmpty())
    }

    @Test
    fun deleteRemovesFolder() = runBlocking {
        val id = store.create()
        store.write(id, state("x"))
        File(store.folder(id), "src-01.jpg").writeText("x")
        store.delete(id)
        assertFalse(store.folder(id).exists())
        assertNull(store.read(id))
    }
}
