package com.highsierralabs.photobench.feature.clean

import android.content.Context
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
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
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * v1.3.3 (the operator's request of 2026-12-19): with several pictures open, each cleanable card has a "Clean this
 * picture" box; a picture left out gets no copy. One picture alone has no box. A picture with nothing to remove starts
 * unticked (CleanFlowTest's plain JPEG among four).
 */
@RunWith(AndroidJUnit4::class)
class CleanChoiceFlowTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val session: SessionId = TestServices.newSession(context)
    private lateinit var vm: CleanViewModel

    @Before
    fun setUp() {
        MediaStoreFixtures.deleteWithPrefix(context)
        context.getSharedPreferences(PrefsNoticeStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        context.getSharedPreferences(PrefsNoticeStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
        MediaStoreFixtures.deleteWithPrefix(context)
        runBlocking { TestServices.parts(context).sessions.delete(session) }
        FixtureUris.clear(context)
    }

    private fun start(inputs: List<CleanFixtures.Input>) {
        val served = CleanFixtures.serve(context, inputs)
        val services = TestServices.services(context, session)
        compose.setContent {
            PhotoBenchTheme {
                vm = viewModel(factory = CleanViewModel.factory(services, served.map { CleanInput.FromUri(it.uri) }))
                CleanScreen(vm, onDone = {})
            }
        }
        compose.waitUntil(30_000) { ::vm.isInitialized && !vm.state.value.reading }
        compose.waitForIdle()
    }

    private fun box(i: Int) = compose.onNodeWithTag(CleanTags.LIST).performScrollToNode(hasTestTag(CleanTags.include(i))).let { compose.onNodeWithTag(CleanTags.include(i)) }

    @Test
    fun aPictureLeftOutGetsNoCopy() {
        start(CleanFixtures.mixed())
        for (i in 0 until 4) box(i).assertIsOn()
        compose.onNodeWithTag(CleanTags.CLEAN).assertTextContains(MetaWording.cleanButton(4))

        box(0).performClick()
        compose.waitForIdle()
        box(0).assertIsOff()
        assertEquals(listOf(1, 2, 3), vm.state.value.toClean)
        compose.onNodeWithTag(CleanTags.CLEAN).assertTextContains(MetaWording.cleanButton(3))

        compose.onNodeWithTag(CleanTags.CLEAN).performClick()
        compose.waitUntil(5_000) { vm.state.value.running || vm.state.value.copies.isNotEmpty() }
        compose.waitUntil(60_000) { !vm.state.value.running }
        compose.waitForIdle()

        assertEquals(3, vm.state.value.copies.size)
        assertEquals("rows written", 3, MediaStoreFixtures.rowsWithPrefix(context).size)
        assertEquals(RunState.Idle, vm.state.value.items[0].run)
        assertTrue((1..3).all { vm.state.value.items[it].run is RunState.Saved })
        // The saved cards drop their box; the one left out keeps it, so it can still be cleaned.
        for (i in 1..3) compose.onNodeWithTag(CleanTags.include(i)).assertDoesNotExist()
        box(0).assertIsOff()
        // Nothing ticked is left to clean, so the bar offers Share and Done only; ticking the picture again brings Clean back.
        compose.onNodeWithTag(CleanTags.CLEAN).assertDoesNotExist()
        box(0).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(CleanTags.CLEAN).assertTextContains(MetaWording.cleanButton(1))
    }

    @Test
    fun onePictureHasNoBox() {
        start(listOf(CleanFixtures.plain()))
        compose.onNodeWithTag(CleanTags.report(0)).assertExists()
        compose.onNodeWithTag(CleanTags.include(0)).assertDoesNotExist()
    }
}
