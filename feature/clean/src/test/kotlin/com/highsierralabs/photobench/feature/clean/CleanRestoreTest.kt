package com.highsierralabs.photobench.feature.clean

import androidx.lifecycle.SavedStateHandle
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.MediaSaver
import com.highsierralabs.photobench.contracts.PicturePicker
import com.highsierralabs.photobench.contracts.Services
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.contracts.SessionStore
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.MetaReport
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SourceRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * R8a (PL-4): a mixed batch keeps its finished results across process death, when the app restores the flow with only
 * the pictures that became a SourceRef (the unsupported ones are gone from the list).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CleanRestoreTest {
    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private inline fun <reified T : Any> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, m, _ -> throw UnsupportedOperationException(m.name) } as T

    private val services = Services(unused<Imaging>(), unused<MediaSaver>(), unused<SessionStore>(), unused<PicturePicker>(), SessionId("s-test"))

    private val jpegRef = SourceRef.File("s-test/src-01.jpg", PictureFormat.JPEG, IntSize(40, 30), 1, "IMG_0001.jpg", "image/jpeg")
    private val gifRef = SourceRef.File("s-test/src-02.gif", PictureFormat.OTHER, IntSize(10, 10), 1, "notes.gif", "image/gif")
    private val report = MetaReport(PictureFormat.JPEG, setOf(MetaKind.LOCATION), 1, false, 120L, true, null)
    private val copy = CopyRecord("content://media/external_primary/images/media/7", "IMG_0001_clean.jpg", "image/jpeg", 1000L, 880L, setOf(MetaKind.LOCATION), null, false)

    /** The GIF stands for a picture Imaging.open called Unsupported: it gets no ref, so the app does not persist it. */
    private val engine = object : CleanEngine {
        var cleans = 0

        override suspend fun prepare(input: CleanInput): ItemInfo {
            val ref = (input as CleanInput.FromSession).ref
            return if (ref == gifRef) ItemInfo("notes.gif", ItemKind.UNSUPPORTED) else report(ref, ref.displayName)
        }

        override suspend fun report(ref: SourceRef.File, name: String?): ItemInfo = ItemInfo(name, ItemKind.LOSSLESS, ref, report, 1000L)

        override suspend fun clean(info: ItemInfo, jpegCopy: Boolean, onProgress: (Float) -> Unit): CleanOutcome {
            cleans++
            return CleanOutcome.Saved(copy)
        }
    }

    /** What a process death keeps: the handle's values, in a fresh handle. */
    private fun afterDeath(h: SavedStateHandle): SavedStateHandle = SavedStateHandle(h.keys().associateWith { h.get<Any?>(it) })

    @Test
    fun aMixedBatchKeepsItsResultsWhenTheUnsupportedInputIsGone() {
        val h1 = SavedStateHandle()
        val first = CleanViewModel(h1, listOf(CleanInput.FromSession(gifRef), CleanInput.FromSession(jpegRef)), services, engine)
        first.clean()
        assertEquals(listOf(copy), first.state.value.copies)
        assertEquals(listOf(jpegRef), first.refs.value)

        // Process death: the saved state survives; the app restores the flow from the refs it persisted (onCleanRefs).
        val saved = afterDeath(h1)
        val restored = CleanViewModel(saved, first.refs.value.map { CleanInput.FromSession(it) }, services, engine)

        val items = restored.state.value.items
        assertEquals(1, items.size)
        assertTrue("restored item is ${items[0].run}", items[0].run is RunState.Saved)
        assertEquals("the share list", listOf(copy), restored.state.value.copies)
        assertEquals("nothing left to clean", emptyList<Int>(), restored.state.value.toClean)
        restored.clean()
        assertEquals("cleaning again writes no second copy", 1, engine.cleans)
    }

    @Test
    fun theJpegCopyChoiceAndAFailureFollowTheirPicture() {
        val heicRef = SourceRef.File("s-test/src-03.heic", PictureFormat.HEIF, IntSize(40, 30), 1, "IMG_0003.HEIC", "image/heic")
        val heicEngine = object : CleanEngine by engine {
            override suspend fun prepare(input: CleanInput): ItemInfo {
                val ref = (input as CleanInput.FromSession).ref
                return if (ref == heicRef) report(ref, ref.displayName) else engine.prepare(input)
            }

            override suspend fun report(ref: SourceRef.File, name: String?): ItemInfo =
                if (ref == heicRef) ItemInfo(name, ItemKind.HEIC, ref, report.copy(format = PictureFormat.HEIF, cleanable = false), 1000L) else engine.report(ref, name)

            override suspend fun clean(info: ItemInfo, jpegCopy: Boolean, onProgress: (Float) -> Unit): CleanOutcome =
                if (info.ref == heicRef) CleanOutcome.Failed("the JPEG copy could not be made") else engine.clean(info, jpegCopy, onProgress)
        }
        val h1 = SavedStateHandle()
        val first = CleanViewModel(h1, listOf(CleanInput.FromSession(gifRef), CleanInput.FromSession(heicRef), CleanInput.FromSession(jpegRef)), services, heicEngine)
        first.setJpegCopy(1, true)
        first.clean()

        val saved = afterDeath(h1)
        val restored = CleanViewModel(saved, first.refs.value.map { CleanInput.FromSession(it) }, services, heicEngine)
        val items = restored.state.value.items
        assertEquals(listOf(heicRef, jpegRef), items.map { it.info?.ref })
        assertTrue("HEIC choice kept", items[0].jpegCopy)
        assertEquals(RunState.Failed("the JPEG copy could not be made"), items[0].run)
        assertEquals(RunState.Saved(copy), items[1].run)
    }
}
