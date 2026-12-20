package com.highsierralabs.photobench.feature.gallery

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** GL-2, GL-3, GL-5, GL-7, GL-8: the view model over a fake system. */
@OptIn(ExperimentalCoroutinesApi::class)
class GalleryViewModelTest {
    private val main = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(main)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private class FakeStore(var tree: String? = null) : FolderStore {
        override fun read(): String? = tree
        override fun write(tree: String?) {
            this.tree = tree
        }
    }

    /** Trees are "tree:<root id>"; folders are listed by id. */
    private class FakeSource : GallerySource {
        val grants = LinkedHashSet<String>()
        val released = ArrayList<String>()
        val folders = HashMap<String, List<GalleryEntry>>()
        var refuse = false
        var lists = 0

        override val pickerStart: String = "content://com.android.externalstorage.documents/document/primary%3ADCIM"
        override fun hasReadGrant(tree: String) = tree in grants
        override fun takeGrant(tree: String) {
            if (refuse) throw SecurityException("no")
            grants += tree
        }
        override fun releaseGrant(tree: String) {
            if (grants.remove(tree)) released += tree
        }
        override fun rootId(tree: String) = tree.removePrefix("tree:")
        override fun folderName(tree: String, folderId: String) = folderId.substringAfterLast('/')
        override fun list(tree: String, folderId: String): List<GalleryEntry> {
            lists++
            if (tree !in grants) throw FolderUnreadable("no grant")
            return folders[folderId] ?: throw FolderUnreadable("gone")
        }
        override fun documentUri(tree: String, id: String) = "doc:$id"
    }

    private fun pic(folder: String, n: Int, modified: Long = n.toLong()) =
        GalleryEntry("$folder/p$n.jpg", "p$n.jpg", "image/jpeg", modified, isFolder = false)

    private fun dir(parent: String, name: String) = GalleryEntry("$parent/$name", name, GalleryRules.DIR_MIME, 0, isFolder = true)

    private val a = "tree:primary:Pictures/A"
    private val b = "tree:primary:Pictures/B"

    private fun world(): FakeSource = FakeSource().apply {
        folders["primary:Pictures/A"] = listOf(pic("A", 1), pic("A", 2), pic("A", 3), dir("primary:Pictures/A", "Sub"),
            GalleryEntry("A/x.gif", "x.gif", "image/gif", 9, false))
        folders["primary:Pictures/A/Sub"] = listOf(pic("Sub", 1), pic("Sub", 2))
        folders["primary:Pictures/B"] = listOf(pic("B", 1))
    }

    private fun vm(source: FakeSource, store: FakeStore, handle: SavedStateHandle = SavedStateHandle(), cache: ListingCache = ListingCache(), io: kotlinx.coroutines.CoroutineDispatcher = main) =
        GalleryViewModel(handle, source, store, cache, io)

    private fun afterDeath(h: SavedStateHandle) = SavedStateHandle(h.keys().associateWith { h.get<Any?>(it) })

    @Test
    fun firstRunAsksThenTheChosenFolderIsKeptWithAPersistedGrant() {
        val src = world()
        val store = FakeStore()
        val v = vm(src, store)
        assertEquals(GalleryMode.NEEDS_FOLDER, v.state.value.mode)
        assertEquals(NeedReason.FIRST, v.state.value.reason)
        assertTrue(v.pickerStart!!.endsWith("primary%3ADCIM"))
        v.onFolderPicked(null) // backed out of the picker
        assertEquals(GalleryMode.NEEDS_FOLDER, v.state.value.mode)
        v.onFolderPicked(a)
        assertEquals(setOf(a), src.grants)
        assertEquals(a, store.tree)
        val s = v.state.value
        assertEquals(GalleryMode.BROWSING, s.mode)
        assertEquals("A", s.rootName)
        assertEquals(listOf("p3.jpg", "p2.jpg", "p1.jpg"), s.listing!!.pictures.map { it.name })
        assertEquals(listOf("Sub"), s.listing!!.folders.map { it.name })
        assertFalse(s.reading)
        // A new process: the stored folder opens without asking.
        val again = vm(src, store)
        assertEquals(GalleryMode.BROWSING, again.state.value.mode)
        assertEquals(3, again.state.value.listing!!.pictures.size)
    }

    @Test
    fun changeFolderGivesUpTheOldGrantAndTheSameFolderKeepsIt() {
        val src = world()
        val store = FakeStore()
        val v = vm(src, store)
        v.onFolderPicked(a)
        v.onFolderPicked(a)
        assertEquals(emptyList<String>(), src.released)
        assertEquals(setOf(a), src.grants)
        v.onFolderPicked(b)
        assertEquals(listOf(a), src.released)
        assertEquals(setOf(b), src.grants)
        assertEquals(b, store.tree)
        assertEquals(listOf("p1.jpg"), v.state.value.listing!!.pictures.map { it.name })
    }

    @Test
    fun aGrantThatIsGoneBringsTheExplanationBackWithItsReason() {
        val src = world()
        val store = FakeStore(a) // remembered, but no grant
        val v = vm(src, store)
        assertEquals(GalleryMode.NEEDS_FOLDER, v.state.value.mode)
        assertEquals(NeedReason.GRANT_GONE, v.state.value.reason)
        assertEquals("A", v.state.value.lostName)
        // Revoked while the gallery is open: noticed on the next return to the screen.
        v.onFolderPicked(a)
        assertEquals(GalleryMode.BROWSING, v.state.value.mode)
        src.grants.clear()
        v.recheck()
        assertEquals(NeedReason.GRANT_GONE, v.state.value.reason)
    }

    @Test
    fun aFolderThatCannotBeReadSaysSo() {
        val src = world()
        val store = FakeStore()
        val v = vm(src, store)
        src.folders.remove("primary:Pictures/B")
        v.onFolderPicked(b)
        assertEquals(GalleryMode.NEEDS_FOLDER, v.state.value.mode)
        assertEquals(NeedReason.FOLDER_GONE, v.state.value.reason)
        assertEquals("B", v.state.value.lostName)
    }

    @Test
    fun aRefusedGrantIsSaidAndNothingIsStored() {
        val src = world().apply { refuse = true }
        val store = FakeStore()
        val v = vm(src, store)
        v.onFolderPicked(a)
        assertEquals(NeedReason.REFUSED, v.state.value.reason)
        assertNull(store.tree)
    }

    @Test
    fun subfoldersOpenAndBackClimbsToTheChosenFolderNeverAbove() {
        val src = world()
        val v = vm(src, FakeStore())
        v.onFolderPicked(a)
        v.longPressPicture("A/p1.jpg")
        assertTrue(v.state.value.selection.active)
        v.openFolder(v.state.value.listing!!.folders.single())
        val s = v.state.value
        assertFalse("opening a subfolder ends the selection", s.selection.active)
        assertEquals("Sub", s.folderName)
        assertEquals(listOf("p2.jpg", "p1.jpg"), s.listing!!.pictures.map { it.name })
        assertTrue(v.back())
        assertTrue(v.state.value.path.atRoot)
        assertEquals(3, v.state.value.listing!!.pictures.size)
        assertFalse("Back at the chosen folder leaves the gallery", v.back())
    }

    @Test
    fun backClosesTheViewerThenTheSelectionFirst() {
        val src = world()
        val v = vm(src, FakeStore())
        v.onFolderPicked(a)
        v.tapPicture("A/p2.jpg")
        assertEquals("A/p2.jpg", v.state.value.viewer)
        v.showInViewer("A/p1.jpg")
        assertEquals("A/p1.jpg", v.state.value.viewer)
        assertTrue(v.back())
        assertNull(v.state.value.viewer)
        v.longPressPicture("A/p2.jpg")
        assertTrue(v.back())
        assertFalse(v.state.value.selection.active)
        assertFalse(v.back())
    }

    @Test
    fun theSelectionIsInTheOrderPickedAndTheUrisFollowIt() {
        val src = world()
        val v = vm(src, FakeStore())
        v.onFolderPicked(a)
        v.longPressPicture("A/p1.jpg")
        v.tapPicture("A/p3.jpg")
        v.tapPicture("A/p2.jpg")
        assertNull("taps in a selection do not open the viewer", v.state.value.viewer)
        assertEquals(listOf("doc:A/p1.jpg", "doc:A/p3.jpg", "doc:A/p2.jpg"), v.selectedUris())
        v.tapPicture("A/p3.jpg")
        assertEquals(listOf("doc:A/p1.jpg", "doc:A/p2.jpg"), v.selectedUris())
        v.cancelSelection()
        assertFalse(v.state.value.selection.active)
    }

    @Test
    fun aFolderReadOnceIsShownAtOnceAndReplacedOnlyWhenItChanged() {
        val src = world()
        val store = FakeStore()
        val cache = ListingCache()
        vm(src, store, cache = cache).onFolderPicked(a)
        // The second open: the listing on a dispatcher that has not run yet, so only the cache can fill the grid.
        val io = StandardTestDispatcher(main.scheduler)
        val second = vm(src, store, cache = cache, io = io)
        val shown = second.state.value.listing
        assertEquals(3, shown!!.pictures.size)
        assertFalse(second.state.value.reading)
        io.scheduler.advanceUntilIdle()
        assertSame("an unchanged re-read does not replace the list", shown, second.state.value.listing)
        // A new picture: the quiet re-read replaces the list.
        src.folders["primary:Pictures/A"] = src.folders["primary:Pictures/A"]!! + pic("A", 4)
        val third = vm(src, store, cache = cache, io = io)
        assertEquals(3, third.state.value.listing!!.pictures.size)
        io.scheduler.advanceUntilIdle()
        assertEquals("p4.jpg", third.state.value.listing!!.pictures.first().name)
        // A first open with no cache shows the progress line until the read ends.
        val fresh = vm(src, store, cache = ListingCache(), io = io)
        assertTrue(fresh.state.value.reading)
        assertNull(fresh.state.value.listing)
        io.scheduler.advanceUntilIdle()
        assertFalse(fresh.state.value.reading)
    }

    @Test
    fun aKilledProcessComesBackToTheSubfolderTheViewerAndTheSelection() {
        val src = world()
        val store = FakeStore()
        val h1 = SavedStateHandle()
        val v = vm(src, store, h1)
        v.onFolderPicked(a)
        v.openFolder(v.state.value.listing!!.folders.single())
        v.tapPicture("Sub/p1.jpg")
        val back = vm(src, store, afterDeath(h1), cache = ListingCache())
        assertEquals("Sub", back.state.value.folderName)
        assertEquals("Sub/p1.jpg", back.state.value.viewer)

        val h2 = SavedStateHandle()
        val w = vm(src, store, h2)
        w.longPressPicture("A/p2.jpg")
        w.tapPicture("A/p3.jpg")
        w.tapPicture("A/p1.jpg")
        val back2 = vm(src, store, afterDeath(h2), cache = ListingCache())
        assertEquals(listOf("A/p2.jpg", "A/p3.jpg", "A/p1.jpg"), back2.state.value.selection.ids)
        assertTrue(back2.state.value.path.atRoot)
    }

    /** Review 13 #5: at most 500 selected ids go into saved state; a bigger selection is not restored after process death. */
    @Test
    fun theSavedSelectionIsCappedAt500() {
        val src = world()
        src.folders["primary:Pictures/A"] = (1..501).map { pic("A", it) }
        val store = FakeStore()
        val h = SavedStateHandle()
        val v = vm(src, store, h)
        v.onFolderPicked(a)
        v.longPressPicture("A/p1.jpg")
        for (i in 2..500) v.tapPicture("A/p$i.jpg")
        assertEquals(500, vm(src, store, afterDeath(h), cache = ListingCache()).state.value.selection.size)
        v.tapPicture("A/p501.jpg")
        assertEquals("the live selection is not capped", 501, v.state.value.selection.size)
        val back = vm(src, store, afterDeath(h), cache = ListingCache())
        assertFalse("a selection over 500 is not restored", back.state.value.selection.active)
        assertEquals(0, h.get<ArrayList<String>>(GalleryViewModel.K_SELECTION)!!.size)
    }

    /** Review 13 #8: an Edit, Remove metadata or Join that arrives after the folder was lost is ignored, not a crash. */
    @Test
    fun aStaleActionAfterTheFolderIsLostIsIgnored() {
        val src = world()
        val v = vm(src, FakeStore())
        v.onFolderPicked(a)
        v.tapPicture("A/p2.jpg")
        v.longPressPicture("A/p3.jpg")
        src.folders.remove("primary:Pictures/A")
        v.recheck() // the quiet re-read fails: the explanation replaces the gallery
        assertEquals(GalleryMode.NEEDS_FOLDER, v.state.value.mode)
        val one = runCatching { v.documentUri("A/p2.jpg") }
        assertTrue("documentUri threw ${one.exceptionOrNull()}", one.isSuccess)
        assertNull(one.getOrNull())
        val many = runCatching { v.selectedUris() }
        assertTrue("selectedUris threw ${many.exceptionOrNull()}", many.isSuccess)
        assertEquals(emptyList<String>(), many.getOrNull())
    }

    @Test
    fun aRestoreReopensOnlyWhatStillExists() {
        val src = world()
        val store = FakeStore()
        val h = SavedStateHandle()
        val v = vm(src, store, h)
        v.onFolderPicked(a)
        v.openFolder(v.state.value.listing!!.folders.single())
        v.tapPicture("Sub/p2.jpg")
        // The subfolder was deleted meanwhile: the gallery opens on its parent, with no viewer.
        src.folders.remove("primary:Pictures/A/Sub")
        val back = vm(src, store, afterDeath(h), cache = ListingCache())
        assertTrue(back.state.value.path.atRoot)
        assertNull(back.state.value.viewer)
        assertEquals(GalleryMode.BROWSING, back.state.value.mode)
        // A picture gone from a folder that still exists: the selection keeps the others in order.
        val h2 = SavedStateHandle()
        val w = vm(src, store, h2)
        w.longPressPicture("A/p3.jpg")
        w.tapPicture("A/p1.jpg")
        w.tapPicture("A/p2.jpg")
        src.folders["primary:Pictures/A"] = src.folders["primary:Pictures/A"]!!.filter { it.id != "A/p1.jpg" }
        val back2 = vm(src, store, afterDeath(h2), cache = ListingCache())
        assertEquals(listOf("A/p3.jpg", "A/p2.jpg"), back2.state.value.selection.ids)
        // A saved state from another folder is not applied to the one now stored.
        val h3 = SavedStateHandle()
        val x = vm(src, store, h3)
        x.tapPicture("A/p3.jpg")
        store.tree = b
        src.grants += b
        val back3 = vm(src, store, afterDeath(h3), cache = ListingCache())
        assertNull(back3.state.value.viewer)
        assertEquals("B", back3.state.value.rootName)
    }

    /** 1.4.1: the level starts at 1.4.0's grid, is stored on every step, comes back in a new view model, and stays apart from the folder. */
    @Test
    fun theGridLevelIsStoredApartFromTheFolder() {
        val src = world()
        val store = FakeStore(a).also { src.grants += a }
        val view = ViewStore.InMemory()
        val first = GalleryViewModel(SavedStateHandle(), src, store, ListingCache(), main, view)
        assertEquals(GridLevels.DEFAULT_TILE_DP, first.tileDp.value)
        assertNull(view.readTileDp())
        first.setTileDp(240)
        assertEquals(240, first.tileDp.value)
        assertEquals(240, view.readTileDp())
        first.setTileDp(61) // not a level: the nearest one
        assertEquals(62, view.readTileDp())
        val again = GalleryViewModel(SavedStateHandle(), src, store, ListingCache(), main, view)
        assertEquals(62, again.tileDp.value)
        assertEquals(a, store.tree)
        assertEquals(GalleryMode.BROWSING, again.state.value.mode)
    }
}
