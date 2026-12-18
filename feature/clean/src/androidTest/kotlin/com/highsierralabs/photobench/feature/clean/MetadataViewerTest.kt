package com.highsierralabs.photobench.feature.clean

import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.core.model.BlockKind
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.fixtures.ViewerPlanted
import com.highsierralabs.photobench.testing.FixtureFormat
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.Formats
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.security.MessageDigest

/**
 * OUT-8's device cases (T09 M5): the metadata viewer opened from the (i) shows every planted value of the viewer fixtures
 * and writes none of them to the log; the HEIC path's ExifInterface reader finds every planted EXIF value. Only fabricated
 * values (ViewerPlanted) are used. Messages and report lines name groups, keys and counts, never a value.
 */
@RunWith(AndroidJUnit4::class)
class MetadataViewerTest {
    @get:Rule val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val session: SessionId = TestServices.newSession(context)
    private lateinit var vm: CleanViewModel

    @After
    fun tearDown() {
        runBlocking { TestServices.parts(context).sessions.delete(session) }
        FixtureUris.clear(context)
    }

    private fun sha(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** This process's log, read as the shell user (all of it, every tag). */
    private fun processLog(): String {
        val pfd = instrumentation.uiAutomation.executeShellCommand("logcat -d -v brief --pid=${Process.myPid()}")
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun viewerHas(matcher: androidx.compose.ui.test.SemanticsMatcher, what: String) {
        val list = compose.onNodeWithTag(CleanTags.VIEWER_LIST)
        try {
            list.performScrollToNode(matcher)
        } catch (e: AssertionError) {
            throw AssertionError("the viewer does not show $what")
        }
    }

    @Test
    fun showsEveryPlantedValueAndLogsNone() {
        val set = CleanFixtures.viewerSet()
        val served = CleanFixtures.serve(context, set)
        val lister = RecordingLister(ViewerListers.planted())
        val services = TestServices.services(context, session)
        compose.setContent {
            PhotoBenchTheme {
                vm = viewModel(factory = CleanViewModel.factoryWith(services, served.map { CleanInput.FromUri(it.uri) }, lister) { it })
                CleanScreen(vm, onDone = {})
            }
        }
        compose.waitUntil(30_000) { ::vm.isInitialized && !vm.state.value.reading }
        compose.waitForIdle()

        val formats = listOf(FixtureFormat.JPEG, FixtureFormat.PNG, FixtureFormat.WEBP)
        for ((i, fixture) in formats.withIndex()) {
            val file = ViewerListers.file(fixture)
            compose.onNodeWithTag(CleanTags.LIST).performScrollToNode(hasTestTag(CleanTags.info(i)))
            compose.onNodeWithTag(CleanTags.info(i)).assertIsDisplayed().performClick()
            compose.waitUntil(10_000) { vm.viewer.value?.listing != null }
            compose.waitForIdle()
            compose.onNodeWithTag(CleanTags.VIEWER).assertIsDisplayed()
            // The name at the top.
            compose.onNode(hasText(vm.state.value.items[i].name)).assertIsDisplayed()

            val listing = vm.viewer.value!!.listing!!
            assertTrue("$fixture: the listing is the planted one", file.missingFrom(listing).isEmpty())
            for (g in listing.groups) viewerHas(hasTestTag(CleanTags.viewerGroup(g.name)), "the heading of $g ($fixture)")
            for (f in file.fields) viewerHas(hasText(f.sample, substring = true), "${f.group} ${f.key} ($fixture)")
            viewerHas(hasTestTag(CleanTags.VIEWER_BLOCKS), "the blocks heading ($fixture)")
            for (b in listing.blocks) viewerHas(hasText(ViewerWording.blockLine(b, Formats::bytes)), "block ${b.kind} of ${b.bytes} bytes ($fixture)")

            // It read the session's stored copy (the same bytes as the input), off the main thread.
            val call = lister.calls.last()
            assertEquals("$fixture: format given to the lister", PictureFormat.entries.first { it.name == fixture.name }, call.format)
            assertEquals("$fixture: bytes the lister read", sha(file.bytes), call.sha256)
            assertFalse("$fixture: the lister ran on the main thread", call.onMain)
            TestReport.line("viewer $fixture: ${listing.fields.size} fields in ${listing.groups.size} groups, ${listing.blocks.size} blocks shown")

            // Back closes it: the system's Back for the first, the button for the others.
            if (i == 0) Espresso.pressBack() else compose.onNodeWithTag(CleanTags.VIEWER_BACK).performClick()
            compose.waitForIdle()
            compose.onNodeWithTag(CleanTags.VIEWER).assertDoesNotExist()
            assertEquals(null, vm.viewer.value)
            compose.onNodeWithTag(CleanTags.LIST).assertIsDisplayed()
        }

        // HEIC, where the device can make one (no EXIF in it): ExifInterface's listing, the reader's limit, nothing found.
        // v1.1 fixes: a picture whose listing is empty and complete offers no (i); the viewer still says so when opened.
        val heicAt = set.indexOfFirst { it.mime == "image/heic" }
        if (heicAt >= 0) {
            compose.onNodeWithTag(CleanTags.LIST).performScrollToNode(hasTestTag(CleanTags.item(heicAt)))
            compose.onNodeWithTag(CleanTags.info(heicAt)).assertDoesNotExist()
            compose.runOnUiThread { vm.openViewer(heicAt) }
            compose.waitUntil(10_000) { vm.viewer.value?.listing != null || vm.viewer.value?.failed == true }
            compose.waitForIdle()
            val notes = compose.onNodeWithTag(CleanTags.VIEWER_NOTES).fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("") { it.text }
            assertTrue("HEIC notes: the reader's limit", notes.contains(ViewerWording.HEIC))
            val listed = vm.viewer.value?.listing
            assertTrue("HEIC notes: nothing found (listed keys ${listed?.fields?.map { it.key }}, blocks ${listed?.blocks?.map { it.kind }})", notes.contains(ViewerWording.NOTHING))
            assertTrue("the lister is not asked for HEIF", lister.calls.none { it.format == PictureFormat.HEIF })
            compose.onNodeWithTag(CleanTags.VIEWER_BACK).performClick()
            compose.waitForIdle()
            TestReport.line("viewer HEIC: ExifInterface's listing, the reader's limit and \"nothing found\" shown")
        } else {
            TestReport.line("QUALIFY skipped: the HEIC part (${com.highsierralabs.photobench.testing.Fixtures.heicUnavailableReason})")
        }

        // Nothing planted reaches this process's log (Compose, the flow, imaging, the lister: everything in the process).
        val log = processLog()
        assertTrue("the process log could not be read", log.lines().size > 10)
        val leaked = ViewerPlanted.STRINGS.withIndex().filter { (_, s) -> log.contains(s) }.map { it.index }
        assertEquals("planted strings (by index in ViewerPlanted.STRINGS) found in the log", emptyList<Int>(), leaked)
        TestReport.line("log check: ${log.lines().size} lines of this process read, none of ${ViewerPlanted.STRINGS.size} planted strings in them")
    }

    @Test
    fun heicReaderReadsEveryExifValue() {
        val exifGroups = setOf(MetaGroup.LOCATION, MetaGroup.CAMERA, MetaGroup.DATES, MetaGroup.CAPTURE, MetaGroup.IDENTITY, MetaGroup.SOFTWARE, MetaGroup.EXIF_OTHER)
        for (fixture in listOf(FixtureFormat.JPEG, FixtureFormat.PNG, FixtureFormat.WEBP)) {
            val file = ViewerListers.file(fixture)
            val listing = HeicListing.read { ByteArrayInputStream(file.bytes) }
            assertTrue("$fixture: ExifInterface read to the end", listing.complete)
            // ExifInterface knows every planted EXIF tag but the private 0xBEEF (PNG tIME is a PNG chunk, not EXIF).
            val expected = file.fields.filter { it.group in exifGroups && it.key != ViewerPlanted.UNKNOWN_TAG_KEY && !it.key.startsWith("PNG:") }
            val missing = expected.filterNot { it.foundIn(listing) }.map { "${it.group} ${it.key}" }
            assertEquals("$fixture: planted EXIF fields not found in their group", emptyList<String>(), missing)
            for (b in file.blocks.filter { it.kind == BlockKind.MAKER_NOTES || it.kind == BlockKind.THUMBNAIL }) {
                assertTrue("$fixture: block ${b.kind} of ${b.bytes} bytes", listing.blocks.any { it.kind == b.kind && it.bytes == b.bytes })
            }
            // Every listed field is in the group MetaListing.kt's KDoc gives it (sorted by group).
            assertEquals("$fixture: fields in MetaGroup order", listing.fields.sortedBy { it.group.ordinal }, listing.fields)
            TestReport.line("HEIC reader over the $fixture viewer fixture: ${listing.fields.size} fields, ${listing.blocks.size} blocks, all ${expected.size} planted EXIF fields found")
        }
    }
}
