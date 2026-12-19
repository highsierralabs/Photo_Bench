package com.highsierralabs.photobench.feature.clean

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.MediaStoreFixtures
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * v1.3.2 (the operator's request of 2026-12-19): the notes at the top of Remove metadata can be dismissed, and once
 * dismissed they do not come back, in a later flow either. The real factory binds the preferences store.
 */
@RunWith(AndroidJUnit4::class)
class CleanNoticeTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val session: SessionId = TestServices.newSession(context)

    private fun clearNotes() {
        context.getSharedPreferences(PrefsNoticeStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Before
    fun setUp() {
        MediaStoreFixtures.deleteWithPrefix(context)
        clearNotes()
    }

    @After
    fun tearDown() {
        clearNotes()
        MediaStoreFixtures.deleteWithPrefix(context)
        runBlocking { TestServices.parts(context).sessions.delete(session) }
        FixtureUris.clear(context)
    }

    @Test
    fun dismissedNotesDoNotComeBack() {
        val served = CleanFixtures.serve(context, CleanFixtures.mixed())
        val services = TestServices.services(context, session)
        val inputs = served.map { CleanInput.FromUri(it.uri) }
        var flow by mutableIntStateOf(1)
        var vm: CleanViewModel? = null
        compose.setContent {
            PhotoBenchTheme {
                // A new key is a new flow: a new view model from the app's factory, as when the page is opened again.
                vm = viewModel(key = "flow-$flow", factory = CleanViewModel.factory(services, inputs))
                CleanScreen(vm!!, onDone = {})
            }
        }
        var last: CleanViewModel? = null
        // Waits for the flow's own view model (a new one after each key change) to finish reading.
        fun waitRead() {
            compose.waitUntil(30_000) { vm != null && vm !== last && !vm!!.state.value.reading }
            last = vm
            compose.waitForIdle()
        }
        waitRead()

        // Shown first: both notes, each with its X (labelled for TalkBack).
        for (tag in listOf(CleanTags.HDR_NOTICE, CleanTags.NAME_NOTICE)) {
            compose.onNodeWithTag(CleanTags.LIST).performScrollToNode(hasTestTag(tag))
            compose.onNodeWithTag(tag).assertIsDisplayed()
            compose.onNodeWithTag(CleanTags.dismiss(tag), useUnmergedTree = true).assertIsDisplayed()
        }

        // Dismiss the Ultra HDR note: it goes, the name note stays.
        compose.onNodeWithTag(CleanTags.LIST).performScrollToNode(hasTestTag(CleanTags.HDR_NOTICE))
        compose.onNodeWithTag(CleanTags.dismiss(CleanTags.HDR_NOTICE), useUnmergedTree = true).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(CleanTags.HDR_NOTICE).assertDoesNotExist()
        compose.onNodeWithTag(CleanTags.LIST).performScrollToNode(hasTestTag(CleanTags.NAME_NOTICE))
        compose.onNodeWithTag(CleanTags.NAME_NOTICE).assertIsDisplayed()

        // A later flow over the same pictures: the Ultra HDR note stays away, the name note is shown.
        compose.runOnIdle { flow = 2 }
        waitRead()
        compose.onNodeWithTag(CleanTags.HDR_NOTICE).assertDoesNotExist()
        compose.onNodeWithTag(CleanTags.LIST).performScrollToNode(hasTestTag(CleanTags.NAME_NOTICE))
        compose.onNodeWithTag(CleanTags.NAME_NOTICE).assertIsDisplayed()

        // Dismiss the name note too; a third flow shows neither, and the cards are still there.
        compose.onNodeWithTag(CleanTags.dismiss(CleanTags.NAME_NOTICE), useUnmergedTree = true).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(CleanTags.NAME_NOTICE).assertDoesNotExist()
        compose.runOnIdle { flow = 3 }
        waitRead()
        compose.onNodeWithTag(CleanTags.HDR_NOTICE).assertDoesNotExist()
        compose.onNodeWithTag(CleanTags.NAME_NOTICE).assertDoesNotExist()
        compose.onNodeWithTag(CleanTags.LIST).performScrollToNode(hasTestTag(CleanTags.item(0)))
        compose.onNodeWithTag(CleanTags.item(0)).assertIsDisplayed()

        // What the store holds on disk, read through a new store object.
        assertEquals(CleanNotice.entries.toSet(), PrefsNoticeStore(context).dismissed())
        TestReport.line("v1.3.2 notes: both shown with an X; HDR dismissed, gone in flow 2 while the name note stayed; name dismissed, neither in flow 3; stored ${PrefsNoticeStore(context).dismissed()}")
    }
}
