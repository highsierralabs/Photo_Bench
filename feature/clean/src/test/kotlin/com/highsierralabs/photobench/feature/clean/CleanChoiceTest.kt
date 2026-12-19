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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * v1.3.3 (the operator's request of 2026-12-19): with more than one picture open, the user can leave a picture out of
 * Clean. The choice is kept across process death and follows its picture when the restored list is shorter.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CleanChoiceTest {
    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private inline fun <reified T : Any> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, m, _ -> throw UnsupportedOperationException(m.name) } as T

    private val services = Services(unused<Imaging>(), unused<MediaSaver>(), unused<SessionStore>(), unused<PicturePicker>(), SessionId("s-test"))

    private fun jpeg(n: Int) = SourceRef.File("s-test/src-0$n.jpg", PictureFormat.JPEG, IntSize(40, 30), 1, "IMG_000$n.jpg", "image/jpeg")
    private val gifRef = SourceRef.File("s-test/src-09.gif", PictureFormat.OTHER, IntSize(10, 10), 1, "notes.gif", "image/gif")
    private val hdr = MetaReport(PictureFormat.JPEG, setOf(MetaKind.LOCATION, MetaKind.HDR_GAIN_MAP), 1, false, 120L, true, null)
    private val plain = MetaReport(PictureFormat.JPEG, setOf(MetaKind.LOCATION), 1, false, 120L, true, null)

    private class Engine(
        val gif: SourceRef.File,
        val hdrRef: SourceRef.File,
        val hdr: MetaReport,
        val plain: MetaReport,
        val others: Map<SourceRef.File, MetaReport> = emptyMap(),
    ) : CleanEngine {
        val cleaned = ArrayList<String>()

        override suspend fun prepare(input: CleanInput): ItemInfo {
            val ref = (input as CleanInput.FromSession).ref
            return if (ref == gif) ItemInfo("notes.gif", ItemKind.UNSUPPORTED) else report(ref, ref.displayName)
        }

        override suspend fun report(ref: SourceRef.File, name: String?): ItemInfo =
            ItemInfo(name, ItemKind.LOSSLESS, ref, others[ref] ?: if (ref == hdrRef) hdr else plain, 1000L)

        override suspend fun clean(info: ItemInfo, jpegCopy: Boolean, onProgress: (Float) -> Unit): CleanOutcome {
            val name = info.ref!!.displayName!!
            cleaned += name
            return CleanOutcome.Saved(CopyRecord("content://media/external_primary/images/media/${cleaned.size}", name, "image/jpeg", 1000L, 880L, setOf(MetaKind.LOCATION), null, false))
        }
    }

    private fun afterDeath(h: SavedStateHandle): SavedStateHandle = SavedStateHandle(h.keys().associateWith { h.get<Any?>(it) })

    @Test
    fun aPictureLeftOutIsNotCleanedAndItsNotesFollow() {
        val engine = Engine(gifRef, jpeg(1), hdr, plain)
        val vm = CleanViewModel(SavedStateHandle(), listOf(CleanInput.FromSession(jpeg(1)), CleanInput.FromSession(jpeg(2))), services, engine)
        val s0 = vm.state.value
        assertTrue("two pictures: the boxes are offered", s0.choosing)
        assertTrue(s0.items.all { it.included && it.choosable })
        assertEquals(listOf(0, 1), s0.toClean)
        assertTrue("the first carries a gain map", s0.anyGainMap)

        vm.setIncluded(0, false)
        val s1 = vm.state.value
        assertEquals("Clean counts only the ticked picture", listOf(1), s1.toClean)
        assertFalse("the Ultra HDR note is about a picture left out", s1.anyGainMap)

        vm.clean()
        assertEquals(listOf("IMG_0002.jpg"), engine.cleaned)
        assertEquals(RunState.Idle, vm.state.value.items[0].run)
        assertTrue(vm.state.value.items[1].run is RunState.Saved)
        assertFalse("a saved card offers no box", vm.state.value.items[1].choosable)

        // Ticked again after the run: Clean now writes the first picture alone.
        vm.setIncluded(0, true)
        assertEquals(listOf(0), vm.state.value.toClean)
        vm.clean()
        assertEquals(listOf("IMG_0002.jpg", "IMG_0001.jpg"), engine.cleaned)
    }

    @Test
    fun onePictureOffersNoChoice() {
        val vm = CleanViewModel(SavedStateHandle(), listOf(CleanInput.FromSession(jpeg(1))), services, Engine(gifRef, jpeg(1), hdr, plain))
        assertFalse(vm.state.value.choosing)
    }

    @Test
    fun theChoiceSurvivesProcessDeathAndFollowsItsPicture() {
        val engine = Engine(gifRef, jpeg(1), hdr, plain)
        val h1 = SavedStateHandle()
        val first = CleanViewModel(h1, listOf(CleanInput.FromSession(gifRef), CleanInput.FromSession(jpeg(1)), CleanInput.FromSession(jpeg(2))), services, engine)
        first.setIncluded(2, false)
        assertEquals(listOf(1), first.state.value.toClean)

        // The app restores the flow with only the pictures that became a ref: the GIF is gone, so IMG_0002 moves to 1.
        val restored = CleanViewModel(afterDeath(h1), first.refs.value.map { CleanInput.FromSession(it) }, services, engine)
        val items = restored.state.value.items
        assertEquals(listOf(jpeg(1), jpeg(2)), items.map { it.info?.ref })
        assertEquals(listOf(true, false), items.map { it.included })
        assertEquals(listOf(0), restored.state.value.toClean)
    }

    /** A JPEG that carries nothing, and one that carries only an orientation the copy keeps. */
    private val empty = MetaReport(PictureFormat.JPEG, emptySet(), 1, false, 0L, true, null)
    private val turnedOnly = MetaReport(PictureFormat.JPEG, setOf(MetaKind.ORIENTATION), 6, false, 40L, true, null)

    @Test
    fun picturesWithNothingToRemoveStartUntickedUntilTheUserTicksThem() {
        val engine = Engine(gifRef, jpeg(1), hdr, plain, mapOf(jpeg(2) to empty, jpeg(3) to turnedOnly))
        val h1 = SavedStateHandle()
        val inputs = listOf(CleanInput.FromSession(jpeg(1)), CleanInput.FromSession(jpeg(2)), CleanInput.FromSession(jpeg(3)))
        val vm = CleanViewModel(h1, inputs, services, engine)
        assertEquals("only the picture with something to remove starts ticked", listOf(true, false, false), vm.state.value.items.map { it.included })
        assertTrue("the unticked ones still offer their box", vm.state.value.items.all { it.choosable })
        assertEquals(listOf(0), vm.state.value.toClean)

        // The user ticks the empty one and unticks the first: their choices win over the starting state, after death too.
        vm.setIncluded(1, true)
        vm.setIncluded(0, false)
        assertEquals(listOf(1), vm.state.value.toClean)
        val restored = CleanViewModel(afterDeath(h1), inputs, services, engine)
        assertEquals(listOf(false, true, false), restored.state.value.items.map { it.included })
    }

    @Test
    fun onePictureWithNothingToRemoveIsStillCleaned() {
        val vm = CleanViewModel(SavedStateHandle(), listOf(CleanInput.FromSession(jpeg(2))), services, Engine(gifRef, jpeg(1), hdr, plain, mapOf(jpeg(2) to empty)))
        assertTrue("no box, so it stays ticked", vm.state.value.items[0].included)
        assertEquals(listOf(0), vm.state.value.toClean)
    }
}
