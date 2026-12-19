package com.highsierralabs.photobench.feature.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.MediaSaver
import com.highsierralabs.photobench.contracts.PicturePicker
import com.highsierralabs.photobench.contracts.Services
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.contracts.SessionStore
import com.highsierralabs.photobench.contracts.ToolHost
import com.highsierralabs.photobench.contracts.ToolSession
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SourceRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * v1.3 review repairs, finding 1 (ED-13, data loss): Home after typing a text without Done. The editor's home() commits the
 * draft through finishPending(), but an app that learns of commits only through its collector of [EditorViewModel.snapshot]
 * (AppRoot's LaunchedEffect: its resumption is queued, it does not run inside the click) judges Home on the history from
 * before the text. The collector here runs on a queued test dispatcher, as the app's does on the UI dispatcher.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeSnapshotTest {
    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private inline fun <reified T : Any> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, m, _ -> throw UnsupportedOperationException(m.name) } as T

    private val services = Services(unused<Imaging>(), unused<MediaSaver>(), unused<SessionStore>(), unused<PicturePicker>(), SessionId("s-test"))
    private val source = SourceRef.File("s-test/src-01.png", PictureFormat.PNG, IntSize(1200, 800), 1, "card.png", "image/png")
    private val start = EditDoc.unedited(source)

    /** Markup's text draft, as far as the host sees it: typing proposes the document with the text; finishPending commits it. */
    private class TextDraft(private val host: ToolHost) : ToolSession {
        private var draft: EditDoc? = null

        fun type(text: String) {
            val mark = Mark.Text(1, Affine.translate(600.0, 400.0), 0xFFFFFFFF.toInt(), 3.0, text, 80.0, Backing.NONE)
            draft = host.committed.copy(marks = host.committed.marks + mark).also { host.propose(it) }
        }

        @Composable
        override fun Overlay(modifier: Modifier) = Unit

        @Composable
        override fun Controls(modifier: Modifier) = Unit

        override fun finishPending() {
            val d = draft ?: return
            draft = null
            host.commit(d)
        }
    }

    private fun EditorSnapshot.holdsText(text: String): Boolean = history.present.marks.any { it is Mark.Text && it.content == text }

    @Test
    fun homeAfterTypingWithoutDoneCarriesTheTypedText() = runTest {
        val vm = EditorViewModel(services, EditorSnapshot(History.of(start), "markup"))
        var collected: EditorSnapshot? = null
        backgroundScope.launch { vm.snapshot.collect { collected = it } }
        runCurrent()
        val tool = TextDraft(vm.host)
        vm.attach(tool)

        tool.type("Hello")
        runCurrent()
        assertNotNull("typing did not propose", vm.session.proposal)

        // The tap on Home, as the screen makes it (onEvent(vm.home())); the app judges on the event's snapshot.
        val event = vm.home()
        val judged = event.snapshot
        assertTrue("the app judges Home on a history without the typed text: $judged (collector holds $collected)", judged.holdsText("Hello"))
        assertEquals("the event's snapshot is not the editor's", vm.snapshot.value, judged)
        assertEquals("one step: the text", 2, judged.history.size)
        assertEquals("Home closed the tool", "markup", judged.toolId)
        assertEquals("markup", vm.toolId)
        assertNull(vm.session.proposal)
    }

    /**
     * Back has no such path: with a tool open, Back closes it (selectTool runs finishPending, the text is committed) and
     * returns false, so nothing is raised; Back is raised only by a later press with no tool, when no session is attached and
     * finishPending commits nothing. By then the collector has had the commit (a frame lies between two presses).
     */
    @Test
    fun backRaisesOnlyAfterTheToolClosedSoTheCollectorAlreadyHasTheText() = runTest {
        val vm = EditorViewModel(services, EditorSnapshot(History.of(start), "markup"))
        var collected: EditorSnapshot? = null
        backgroundScope.launch { vm.snapshot.collect { collected = it } }
        runCurrent()
        val tool = TextDraft(vm.host)
        vm.attach(tool)
        tool.type("Hello")

        assertEquals("the first Back left the screen with a text draft open", false, vm.back())
        assertNull(vm.toolId)
        val afterFirst = vm.snapshot.value
        assertTrue(afterFirst.holdsText("Hello"))
        // The screen recomposes with no tool (SideEffect attach(null)); the collector runs before the next press.
        vm.attach(null)
        runCurrent()

        assertEquals("the second Back did not leave", true, vm.back())
        assertEquals("the second Back committed something", afterFirst, vm.snapshot.value)
        assertEquals("the collector does not hold what Back leaves with", vm.snapshot.value, collected)
    }
}
