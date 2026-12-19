package com.highsierralabs.photobench.feature.clean

import androidx.lifecycle.SavedStateHandle
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.MediaSaver
import com.highsierralabs.photobench.contracts.PicturePicker
import com.highsierralabs.photobench.contracts.Services
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.contracts.SessionStore
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.MetaField
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.MetaListing
import com.highsierralabs.photobench.core.model.MetaReport
import com.highsierralabs.photobench.core.model.MetadataLister
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SourceRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.lang.reflect.Proxy

/** The viewer's state in the view model (OUT-8): read from the session copy, kept open across a recreate, nothing saved but the index. */
@OptIn(ExperimentalCoroutinesApi::class)
class CleanViewerStateTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private inline fun <reified T : Any> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, m, _ -> throw UnsupportedOperationException(m.name) } as T

    private val stored = byteArrayOf(1, 2, 3, 4, 5)
    private val opened = ArrayList<String>()

    /** Imaging whose openInput serves the session copy's bytes and records the key. */
    private val imaging: Imaging = Proxy.newProxyInstance(Imaging::class.java.classLoader, arrayOf(Imaging::class.java)) { _, m, args ->
        if (m.name == "openInput") {
            opened += (args!![0] as SourceRef.File).key
            if ((args[0] as SourceRef.File).key.contains("broken")) throw IOException("gone")
            ByteArrayInputStream(stored)
        } else {
            throw UnsupportedOperationException(m.name)
        }
    } as Imaging

    private val services = Services(imaging, unused<MediaSaver>(), unused<SessionStore>(), unused<PicturePicker>(), SessionId("s-test"))
    private val jpegRef = SourceRef.File("s-test/src-01.jpg", PictureFormat.JPEG, IntSize(40, 30), 1, "IMG_0001.jpg", "image/jpeg")
    private val gifRef = SourceRef.File("s-test/src-02.gif", PictureFormat.OTHER, IntSize(10, 10), 1, "notes.gif", "image/gif")
    private val brokenRef = SourceRef.File("s-test/broken-03.png", PictureFormat.PNG, IntSize(10, 10), 1, "b.png", "image/png")
    private val report = MetaReport(PictureFormat.JPEG, setOf(MetaKind.CAMERA), 1, false, 120L, true, null)

    private val engine = object : CleanEngine {
        override suspend fun prepare(input: CleanInput): ItemInfo = (input as CleanInput.FromSession).ref.let { report(it, it.displayName) }
        override suspend fun report(ref: SourceRef.File, name: String?): ItemInfo =
            if (ref == gifRef) ItemInfo(name, ItemKind.UNSUPPORTED, ref) else ItemInfo(name, ItemKind.LOSSLESS, ref, report, 1000L)
        override suspend fun clean(info: ItemInfo, jpegCopy: Boolean, onProgress: (Float) -> Unit): CleanOutcome = CleanOutcome.Failed("unused")
    }

    private val listing = MetaListing(PictureFormat.JPEG, listOf(MetaField(MetaGroup.CAMERA, "Make", "Camera maker", "V")), emptyList())
    private val read = ArrayList<ByteArray>()
    private val lister = MetadataLister { open, format ->
        read += open().use { it.readBytes() }
        listing.copy(format = format)
    }

    private fun vm(h: SavedStateHandle, refs: List<SourceRef.File>, l: MetadataLister? = lister) =
        CleanViewModel(h, refs.map { CleanInput.FromSession(it) }, services, engine, l, dispatcher)

    /** v1.3.2: a dismissed note is written to the store at once and is dismissed in a later flow over the same store. */
    @Test
    fun dismissedNotesStayDismissedInALaterFlow() {
        val store = NoticeStore.InMemory()
        val first = CleanViewModel(SavedStateHandle(), listOf(CleanInput.FromSession(jpegRef)), services, engine, lister, dispatcher, store)
        assertEquals(emptySet<CleanNotice>(), first.dismissedNotices.value)
        first.dismissNotice(CleanNotice.ULTRA_HDR)
        assertEquals(setOf(CleanNotice.ULTRA_HDR), first.dismissedNotices.value)
        assertEquals(setOf(CleanNotice.ULTRA_HDR), store.dismissed())
        val second = CleanViewModel(SavedStateHandle(), listOf(CleanInput.FromSession(jpegRef)), services, engine, lister, dispatcher, store)
        assertEquals(setOf(CleanNotice.ULTRA_HDR), second.dismissedNotices.value)
        second.dismissNotice(CleanNotice.FILE_NAME)
        second.dismissNotice(CleanNotice.FILE_NAME)
        assertEquals(CleanNotice.entries.toSet(), store.dismissed())
    }

    @Test
    fun opensFromTheSessionCopyAndCloses() {
        val h = SavedStateHandle()
        val v = vm(h, listOf(jpegRef, gifRef))
        assertTrue(v.viewerAvailable)
        assertTrue(v.state.value.items[0].viewable)
        assertFalse("an OTHER format is not offered", v.state.value.items[1].viewable)
        // v1.1 fixes 1.9: the card's summary read the session copy once through the lister; only flags were kept.
        assertEquals(listOf(jpegRef.key), opened)
        assertEquals(MetaDetail.of(listing), v.state.value.items[0].detail)
        opened.clear()
        read.clear()
        v.openViewer(0)
        val s = v.viewer.value!!
        assertEquals(0, s.index)
        assertEquals("IMG_0001.jpg", s.name)
        assertFalse(s.heic)
        assertEquals(listing, s.listing)
        assertEquals(listOf(jpegRef.key), opened)
        assertArrayEquals(stored, read.single())
        assertEquals(0, h.get<Int>(CleanViewModel.KEY_VIEWER))
        v.closeViewer()
        assertNull(v.viewer.value)
        assertEquals(-1, h.get<Int>(CleanViewModel.KEY_VIEWER))
        v.openViewer(1)
        assertNull("the GIF has no viewer", v.viewer.value)
    }

    @Test
    fun aRecreateKeepsItOpenAndOnlyTheIndexIsSaved() {
        val h = SavedStateHandle()
        vm(h, listOf(gifRef, jpegRef)).openViewer(1)
        // Nothing of the listing is in the saved state: only the index.
        for (k in h.keys()) assertFalse("$k holds a value", h.get<Any?>(k).toString().contains("Camera maker") || h.get<Any?>(k).toString().contains("Make"))
        val again = vm(SavedStateHandle(h.keys().associateWith { h.get<Any?>(it) }), listOf(gifRef, jpegRef))
        assertEquals(1, again.viewer.value?.index)
        assertEquals(listing, again.viewer.value?.listing)
    }

    @Test
    fun aRestoreWithFewerPicturesFollowsThePicture() {
        val h = SavedStateHandle()
        val first = vm(h, listOf(gifRef, jpegRef))
        first.openViewer(1)
        // The app restores only the pictures that became refs; the GIF here had one but say it is gone.
        val restored = vm(SavedStateHandle(h.keys().associateWith { h.get<Any?>(it) }), listOf(jpegRef))
        assertEquals(0, restored.viewer.value?.index)
    }

    @Test
    fun aFileThatCannotBeReadSaysSo() {
        val v = vm(SavedStateHandle(), listOf(brokenRef))
        v.openViewer(0)
        assertTrue(v.viewer.value!!.failed)
        assertNull(v.viewer.value!!.listing)
    }

    @Test
    fun noListerNoViewer() {
        val v = vm(SavedStateHandle(), listOf(jpegRef), l = null)
        assertFalse(v.viewerAvailable)
        v.openViewer(0)
        assertNull(v.viewer.value)
    }
}
