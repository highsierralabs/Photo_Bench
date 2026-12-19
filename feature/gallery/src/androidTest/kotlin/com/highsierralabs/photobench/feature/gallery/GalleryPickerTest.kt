package com.highsierralabs.photobench.feature.gallery

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/**
 * GL-2 through the real system folder picker, driven with UiAutomator (phone AVD and Android 10 AVD): the first open
 * explains and opens the picker (at DCIM in the app's own factory); the chosen folder is shown and its grant persisted;
 * Change folder to a second folder gives up the first grant; a released grant, and a deleted folder, bring the
 * explanation back with a line saying why. The forced stop is [GalleryRestartTest].
 */
@RunWith(AndroidJUnit4::class)
class GalleryPickerTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val folders = ArrayList<SeededFolder>()

    @Before
    fun setUp() {
        GalleryDevice.removeStale()
        GalleryDevice.reset()
    }

    @After
    fun tearDown() {
        GalleryDevice.reset()
        for (f in folders) f.delete()
    }

    private fun seed(tag: String, n: Int): SeededFolder = SeededFolder(tag).also { f ->
        folders += f
        for (i in 1..n) f.add("$tag$i.jpg", GalleryDevice.jpeg(GalleryDevice.numbered(i)), "image/jpeg")
    }

    /** Hosts the gallery; each bump of the returned counter opens it again with a new view model (a new visit). */
    private fun host(factory: () -> ViewModelProvider.Factory): () -> Unit {
        var visit by mutableIntStateOf(0)
        compose.setContent {
            key(visit) {
                val vm: GalleryViewModel = viewModel(key = "visit$visit", factory = factory())
                PhotoBenchTheme { GalleryScreen(vm, onBack = { HostCalls.backs++ }, onEdit = {}, onJoin = {}, onClean = {}) }
            }
        }
        return { compose.runOnIdle { visit++ } }
    }

    private fun waitTag(tag: String, ms: Long = 20_000) {
        compose.waitUntil(ms) { runCatching { compose.onNodeWithTag(tag).assertExists() }.isSuccess }
    }

    @Test
    fun theAppsPickerOpensAtDcimAndBackingOutKeepsTheExplanation() {
        host { GalleryViewModel.factory() }
        waitTag(GalleryTags.CHOOSE)
        compose.onNodeWithTag(GalleryTags.EXPLAIN).assertIsDisplayed()
        compose.onNodeWithTag(GalleryTags.REASON).assertDoesNotExist()
        compose.onNodeWithTag(GalleryTags.CHOOSE).performClick()
        val d = GalleryDevice.device
        val shown = d.wait(Until.hasObject(By.text(Pattern.compile("(?i)(use this folder|allow access.*)"))), 20_000)
        val pkg = GalleryDevice.pickerPackage()
        val dcim = d.wait(Until.hasObject(By.text("DCIM")), 5_000)
        TestReport.line("GL2 picker package=$pkg shown=$shown opensAtDcim=$dcim")
        // Back climbs the picker's own folders first; it closes at its root.
        repeat(8) {
            if (d.currentPackageName?.contains("documentsui") == true) {
                d.pressBack()
                d.waitForIdle()
                Thread.sleep(300)
            }
        }
        waitTag(GalleryTags.CHOOSE)
        assertTrue("the picker did not open", shown)
        assertTrue("the picker did not open at DCIM", dcim)
        assertEquals(emptyList<String>(), GalleryDevice.persistedAnyTrees())
        assertNull(GalleryDevice.storedTree())
    }

    @Test
    fun chooseKeepChangeReleaseAndLose() {
        val a = seed("pa", 2)
        val b = seed("pb", 3)
        var start = a
        val again = host { GalleryViewModel.factoryWith({ c -> StartAt(c) { start.relative } }) }

        // First open: the explanation, then the picker, then the folder's pictures.
        waitTag(GalleryTags.CHOOSE)
        compose.onNodeWithTag(GalleryTags.CHOOSE).performClick()
        GalleryDevice.drivePicker()
        waitTag(GalleryTags.tile("pbtest_pa1.jpg"))
        compose.onNodeWithTag(GalleryTags.tile("pbtest_pa2.jpg")).assertExists()
        val treeA = GalleryDevice.storedTree()!!
        assertEquals("the grant is persisted, read only", listOf(treeA), GalleryDevice.persistedReadTrees())
        assertEquals("no other grant (write) is held", listOf(treeA), GalleryDevice.persistedAnyTrees())
        assertTrue(treeA.contains(a.name))
        val prefs = GalleryDevice.context.getSharedPreferences(PrefsFolderStore.FILE, android.content.Context.MODE_PRIVATE).all
        assertEquals("the folder's address is the one thing stored", setOf(PrefsFolderStore.KEY), prefs.keys)

        // Change folder: the picker again, at the second folder; the first grant is given up.
        start = b
        compose.onNodeWithTag(GalleryTags.CHANGE_FOLDER).performClick()
        GalleryDevice.drivePicker()
        waitTag(GalleryTags.tile("pbtest_pb3.jpg"))
        compose.onNodeWithTag(GalleryTags.tile("pbtest_pa1.jpg")).assertDoesNotExist()
        val treeB = GalleryDevice.storedTree()!!
        assertEquals(listOf(treeB), GalleryDevice.persistedReadTrees())
        assertEquals("a grant of any kind is left on the first folder, or a write grant is held", listOf(treeB), GalleryDevice.persistedAnyTrees())
        TestReport.line("GL2 change folder: grants before=1 (${a.name}) after=${GalleryDevice.persistedAnyTrees().size} (${b.name}), read-only=${GalleryDevice.persistedReadTrees().size}; first released=${treeA !in GalleryDevice.persistedAnyTrees()}")

        // The grant released from outside: the next visit explains again, saying why.
        val cr = GalleryDevice.context.contentResolver
        cr.releasePersistableUriPermission(android.net.Uri.parse(treeB), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        again()
        waitTag(GalleryTags.REASON)
        compose.onNodeWithTag(GalleryTags.CHOOSE).assertIsDisplayed()
        val grantLine = compose.onNodeWithTag(GalleryTags.REASON).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString()
        assertTrue(grantLine, grantLine.contains(b.name) && grantLine.contains("access"))

        // Chosen again, then the folder deleted: the next visit says the folder cannot be read.
        compose.onNodeWithTag(GalleryTags.CHOOSE).performClick()
        GalleryDevice.drivePicker()
        waitTag(GalleryTags.tile("pbtest_pb1.jpg"))
        b.delete()
        GalleryDevice.clearMemory()
        again()
        waitTag(GalleryTags.REASON)
        val folderLine = compose.onNodeWithTag(GalleryTags.REASON).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString()
        assertTrue(folderLine, folderLine.contains(b.name) && folderLine.contains("deleted"))
        TestReport.line("GL2 released grant -> explanation with reason; deleted folder -> explanation with reason")
    }
}
