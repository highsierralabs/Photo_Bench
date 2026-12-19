package com.highsierralabs.photobench.feature.gallery

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.testing.TwoPhase
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * GL-2, the grant kept after a forced stop (`node scripts/device.mjs two-phase`, which runs phase1, then Home and
 * `am kill`; each `am instrument` also force-stops the package first). phase1 chooses a seeded folder through the real
 * picker; phase2, in a new process, opens the gallery with the app's own factory: the folder's pictures, no explanation.
 * phase2 releases the grant and deletes the folder; phase1 does so itself when it fails.
 */
@TwoPhase
@RunWith(AndroidJUnit4::class)
class GalleryRestartTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val marker: File get() = File(GalleryDevice.context.filesDir, "pbtest-gallery-restart")
    private var cleanUp = true
    private var folder: SeededFolder? = null

    @After
    fun tearDown() {
        if (!cleanUp) return
        GalleryDevice.reset()
        folder?.delete()
        marker.delete()
    }

    private fun waitTag(tag: String) {
        compose.waitUntil(20_000) { runCatching { compose.onNodeWithTag(tag).assertExists() }.isSuccess }
    }

    @Test
    fun phase1() {
        GalleryDevice.removeStale()
        GalleryDevice.reset()
        val f = SeededFolder("restart").also { folder = it }
        for (i in 1..3) f.add("r$i.jpg", GalleryDevice.jpeg(GalleryDevice.numbered(i)), "image/jpeg")
        compose.setContent {
            val vm: GalleryViewModel = viewModel(factory = GalleryViewModel.factoryWith({ c -> StartAt(c, f.relative) }))
            PhotoBenchTheme { GalleryScreen(vm, onBack = {}, onEdit = {}, onJoin = {}, onClean = {}) }
        }
        waitTag(GalleryTags.CHOOSE)
        compose.onNodeWithTag(GalleryTags.CHOOSE).performClick()
        GalleryDevice.drivePicker()
        waitTag(GalleryTags.tile("pbtest_r1.jpg"))
        val tree = GalleryDevice.storedTree()!!
        assertEquals(listOf(tree), GalleryDevice.persistedReadTrees())
        assertEquals(listOf(tree), GalleryDevice.persistedAnyTrees())
        marker.writeText("${android.os.Process.myPid()}\n${f.name}")
        TestReport.line("GL2 restart phase1: chose ${f.name}, pid=${android.os.Process.myPid()}, grants=${GalleryDevice.persistedReadTrees().size}")
        cleanUp = false
    }

    @Test
    fun phase2() {
        assertTrue("phase1's marker is missing", marker.exists())
        val (pid, name) = marker.readLines()
        folder = SeededFolder.existing(name, listOf("r1.jpg", "r2.jpg", "r3.jpg"))
        assertNotEquals("phase2 ran in phase1's process", pid.toInt(), android.os.Process.myPid())
        val grants = GalleryDevice.persistedReadTrees()
        TestReport.line("GL2 restart phase2: pid=${android.os.Process.myPid()} grants=${grants.size} stored=${GalleryDevice.storedTree() != null}")
        compose.setContent {
            val vm: GalleryViewModel = viewModel(factory = GalleryViewModel.factory())
            PhotoBenchTheme { GalleryScreen(vm, onBack = {}, onEdit = {}, onJoin = {}, onClean = {}) }
        }
        waitTag(GalleryTags.GRID)
        compose.onNodeWithTag(GalleryTags.CHOOSE).assertDoesNotExist()
        for (i in 1..3) compose.onNodeWithTag(GalleryTags.tile("pbtest_r$i.jpg")).assertExists()
        compose.onNodeWithTag(GalleryTags.TITLE).assertIsDisplayed()
        assertEquals(1, grants.size)
        assertEquals(grants, GalleryDevice.persistedAnyTrees())
        TestReport.line("GL2 restart phase2: the gallery opened on ${name} without asking")
    }
}
