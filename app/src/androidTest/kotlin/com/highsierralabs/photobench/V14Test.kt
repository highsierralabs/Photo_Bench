package com.highsierralabs.photobench

import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.feature.gallery.GalleryTags
import com.highsierralabs.photobench.testing.DeviceShell
import com.highsierralabs.photobench.testing.MediaStoreFixtures
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.FixtureFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/**
 * Version 1.4 (DC-06, architecture.md §14.4 GL-1, and the ends of GL-4 and GL-5): the home's "Open gallery" above "Edit a
 * picture"; the gallery chosen through the real system folder picker (a folder seeded under DCIM, where the picker opens);
 * the viewer's Edit and Remove metadata, and the selection's Join in the order picked, open their flows above the gallery;
 * Back from a flow's first screen returns to the gallery; Home (ED-13) goes to the home screen.
 */
@RunWith(AndroidJUnit4::class)
class GalleryThroughTheAppTest {
    private val folder = "pbtest_e2e_gal_" + java.lang.Long.toString(System.currentTimeMillis() % 2_000_000_000L, 36)
    private val relative = "DCIM/$folder/"

    private fun forgetGallery() {
        val cr = E2E.ctx.contentResolver
        for (p in cr.persistedUriPermissions) runCatching { cr.releasePersistableUriPermission(p.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        E2E.ctx.getSharedPreferences("pb_gallery", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Before
    fun setUp() {
        forgetGallery()
        for ((n, c) in listOf("g1" to TestPictures.RED, "g2" to TestPictures.GREEN, "g3" to TestPictures.BLUE)) {
            MediaStoreFixtures.insert(E2E.ctx, Fixtures.encode(TestPictures.colourCard(600, 400, c), FixtureFormat.PNG), "$n.png", "image/png", relative)
        }
    }

    @After
    fun tearDown() {
        E2E.finishAll()
        runCatching { E2E.ctx.contentResolver.delete(MediaStore.Files.getContentUri("external"), "${MediaStore.MediaColumns.RELATIVE_PATH} = ?", arrayOf(relative)) }
        runCatching { DeviceShell.run("rm -r /sdcard/$relative") }
        forgetGallery()
    }

    private fun routes(): List<Route> = E2E.app().let { m -> E2E.onMain { m.stack.map { it.route } } }

    private fun tile(n: String) = GalleryTags.tile("pbtest_$n.png")

    /** The folder picker is on screen at DCIM: open the seeded folder, then "Use this folder" (or "Allow access to"), "Allow". */
    private fun pickTheSeededFolder() {
        val d = E2E.device
        val entry = d.wait(Until.findObject(By.text(folder)), 20_000) ?: throw AssertionError("the picker shows no $folder (package ${d.currentPackageName})")
        entry.click()
        d.wait(Until.hasObject(By.text(Pattern.compile(".*" + Pattern.quote(folder) + ".*"))), 10_000)
        E2E.settle(800)
        val use = d.wait(Until.findObject(By.text(Pattern.compile("(?i)(use this folder|allow access.*)"))), 20_000)
            ?: throw AssertionError("the picker's button did not appear")
        use.click()
        val allow = d.wait(Until.findObject(By.text(Pattern.compile("(?i)allow"))), 10_000) ?: throw AssertionError("no Allow dialog")
        allow.click()
    }

    @Test
    fun theGalleryOpensFlowsAboveItself() {
        E2E.start(E2E.home())
        E2E.waitForRoute(Route.HOME)
        // GL-1: above "Edit a picture".
        val g = E2E.bounds(AppTags.OPEN_GALLERY)
        val one = E2E.bounds(AppTags.OPEN_ONE)
        assertTrue("Open gallery ($g) is not above Edit a picture ($one)", g.bottom <= one.top)

        E2E.tap(AppTags.OPEN_GALLERY)
        E2E.waitForRoute(Route.GALLERY)
        E2E.tap(GalleryTags.CHOOSE)
        pickTheSeededFolder()
        E2E.find(tile("g1"), 30_000)
        TestReport.line("T10 v1.4: the gallery shows the folder chosen in the real picker; grants ${E2E.ctx.contentResolver.persistedUriPermissions.size}")

        // GL-4: the viewer's Edit opens the editor above the gallery; Back from it returns to the gallery.
        E2E.tap(tile("g1"))
        E2E.find(GalleryTags.VIEWER, 10_000)
        E2E.tap(GalleryTags.EDIT)
        E2E.waitForRoute(Route.EDITOR)
        assertEquals(listOf(Route.HOME, Route.GALLERY, Route.EDITOR), routes())
        val ed = E2E.app().flowForTest!!.editor!!.history.present.source as SourceRef.File
        assertEquals("the editor's picture", "pbtest_g1.png", ed.displayName)
        E2E.device.pressBack()
        E2E.waitForRoute(Route.GALLERY)
        assertEquals("Back from the editor's first screen", listOf(Route.HOME, Route.GALLERY), routes())
        assertNull("the flow ended", E2E.app().sessionForTest)

        // The viewer is still open where the user left it (review round 1, C2: required); Back closes it inside the gallery.
        assertTrue("the viewer did not come back after the editor", E2E.has(GalleryTags.VIEWER, 3000))
        E2E.device.pressBack()
        E2E.settle(600)
        assertEquals(Route.GALLERY, E2E.top())

        // GL-5: a selection of three, in the order picked, opens a join in that order.
        E2E.find(tile("g3")).longClick()
        E2E.settle(600)
        E2E.tap(tile("g1"))
        E2E.tap(tile("g2"))
        E2E.tap(GalleryTags.JOIN)
        E2E.waitForRoute(Route.JOIN, 60_000)
        val cells = E2E.app().flowForTest!!.join!!.present.cells.map { it.source.displayName }
        TestReport.line("T10 v1.4: join cells $cells")
        assertEquals("the join's order is the order picked", listOf("pbtest_g3.png", "pbtest_g1.png", "pbtest_g2.png"), cells)
        assertEquals(listOf(Route.HOME, Route.GALLERY, Route.JOIN), routes())
        E2E.device.pressBack()
        E2E.waitForRoute(Route.GALLERY)
        assertEquals(listOf(Route.HOME, Route.GALLERY), routes())

        // The selection is kept (T14 D-T14-9): Remove metadata opens the clean flow with the three; Back returns.
        E2E.tap(GalleryTags.CLEAN)
        E2E.waitForRoute(Route.CLEAN, 60_000)
        assertEquals(listOf(Route.HOME, Route.GALLERY, Route.CLEAN), routes())
        // Review round 1, C3: the real clean flow took in the three pictures (the session holds them).
        val until = android.os.SystemClock.uptimeMillis() + 30_000
        while (android.os.SystemClock.uptimeMillis() < until && (E2E.app().flowForTest?.clean?.size ?: 0) < 3) E2E.settle(300)
        val taken = E2E.app().flowForTest!!.clean.map { it.displayName }
        TestReport.line("T10 v1.4: clean flow took $taken")
        assertEquals("the clean flow's pictures", listOf("pbtest_g3.png", "pbtest_g1.png", "pbtest_g2.png"), taken)
        E2E.device.pressBack()
        E2E.waitForRoute(Route.GALLERY)

        // Home from an editor opened in the gallery goes to the home screen itself (ED-13).
        if (E2E.has(GalleryTags.SELECTION_CANCEL, 1000)) E2E.tap(GalleryTags.SELECTION_CANCEL)
        E2E.tap(tile("g2"))
        E2E.find(GalleryTags.VIEWER, 10_000)
        E2E.tap(GalleryTags.EDIT)
        E2E.waitForRoute(Route.EDITOR)
        E2E.tap("pb.editor.home")
        E2E.waitForRoute(Route.HOME)
        assertEquals("Home ends at the home screen", listOf(Route.HOME), routes())
        TestReport.line("T10 v1.4: editor, join and clean above the gallery; Back returns to it; Home goes home")
    }
}

/** Version 1.4: the home's four ways in, in order, each wholly on screen in portrait and in phone landscape (no scroll). */
@RunWith(AndroidJUnit4::class)
class HomeFourWaysInTest {
    @After
    fun tearDown() {
        E2E.device.setOrientationNatural()
        E2E.device.unfreezeRotation()
        E2E.finishAll()
    }

    @Test
    fun allFourFitBothWays() {
        E2E.start(E2E.home())
        E2E.waitForRoute(Route.HOME)
        for (turned in listOf(false, true)) {
            if (turned) E2E.device.setOrientationLeft() else E2E.device.setOrientationNatural()
            E2E.settle(1500)
            val d = E2E.device
            val tags = listOf(AppTags.OPEN_GALLERY, AppTags.OPEN_ONE, AppTags.OPEN_SEVERAL, AppTags.REMOVE_METADATA)
            val b = tags.map { t -> E2E.find(t).visibleBounds }
            TestReport.line("T10 v1.4 home ${if (turned) "landscape" else "portrait"}: ${b.joinToString { "${it.top}-${it.bottom}" }} on ${d.displayWidth}x${d.displayHeight}")
            assertTrue("not in order top to bottom: $b", b.zipWithNext().all { (a, c) -> a.bottom <= c.top })
            // Wholly on screen: the visible part is the whole button (a cut one is shorter than the others).
            val h = b.map { it.height() }
            assertTrue("a button is cut off (${if (turned) "landscape" else "portrait"}): heights $h", h.max() - h.min() <= 4 && b.last().bottom <= d.displayHeight)
        }
    }
}
