package com.highsierralabs.photobench

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.feature.clean.CleanTags
import com.highsierralabs.photobench.feature.editor.EditorTags
import com.highsierralabs.photobench.core.model.fixtures.FabricatedMeta
import com.highsierralabs.photobench.testing.FixtureFormat
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.Smoke
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * IN-3 (3 of 3) and IN-4 (with T04's two): real SEND and SEND_MULTIPLE intents to the installed app's two components.
 * Planted faults (each seen to fail once, plans/T10-integration.md Progress): SEND routed to the join flow; the list reversed;
 * the alias check comparing the wrong class name; Unsupported handled as Unreadable.
 */
@RunWith(AndroidJUnit4::class)
class ShareTest {
    private var before: Set<Long> = emptySet()

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
    }

    @After fun tearDown() {
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    @Smoke
    @Test
    fun sendOneOpensEditor() {
        val red = E2E.card("share_red", TestPictures.RED)
        E2E.start(E2E.share(listOf(red)))
        E2E.waitForRoute(Route.EDITOR)
        E2E.waitForPicture(EditorTags.VIEWPORT)
        val b = E2E.capture(EditorTags.VIEWPORT)
        val c = b.getPixel(b.width / 2, b.height / 2)
        TestReport.line("T10 share one: editor viewport centre ${Integer.toHexString(c)}")
        assertTrue("the editor shows the shared red card", PixelProbe.matches(c, TestPictures.RED, 40))
        // Straight to the editor: not through the join flow (which would open one picture on its own, with a note).
        assertEquals(listOf(Route.EDITOR), E2E.app().stack.map { it.route })
        assertFalse("no message on the way", E2E.has(AppTags.MESSAGE, 500))
        // Back from a share's first route finishes the activity: the user is back in the sending app.
        E2E.device.pressBack()
        E2E.settle(1200)
        assertEquals("back finished the activity", null, E2E.resumed())
    }

    @Smoke
    @Test
    fun sendMultipleOpensJoinInOrderReceived() {
        // Names in alphabetical order a..d; sent in the order green, blue, yellow, red (not the names' order).
        val a = E2E.card("share_a", TestPictures.RED)
        val b = E2E.card("share_b", TestPictures.BLUE)
        val c = E2E.card("share_c", TestPictures.GREEN)
        val d = E2E.card("share_d", TestPictures.YELLOW)
        E2E.start(E2E.share(listOf(c, b, d, a)))
        E2E.waitForRoute(Route.JOIN)
        E2E.waitForPicture(JoinT.VIEWPORT)
        // Four pictures open as a 2x2 grid first; the 1x4 row puts them left to right.
        E2E.tap(JoinT.layout(1, 4))
        E2E.settle(800)
        val shot = E2E.capture(JoinT.VIEWPORT)
        val colours = listOf(TestPictures.RED, TestPictures.GREEN, TestPictures.BLUE, TestPictures.YELLOW)
        val order = E2E.colourOrder(shot, colours)
        TestReport.line("T10 share four: join order ${order.map { Integer.toHexString(it) }}")
        assertEquals("the join's cells are in the order received", listOf(TestPictures.GREEN, TestPictures.BLUE, TestPictures.YELLOW, TestPictures.RED), order)
        val refs = E2E.app().flowForTest!!.join!!.present.cells.map { it.source.displayName }
        assertEquals(listOf("pbtest_share_c.png", "pbtest_share_b.png", "pbtest_share_d.png", "pbtest_share_a.png"), refs)
    }

    @Smoke
    @Test
    fun aliasOpensCleanFlow() {
        val jpeg = Fixtures.encode(TestPictures.card(800, 600), FixtureFormat.JPEG)
        val one = E2E.insert("alias_1.jpg", Fixtures.withMeta(jpeg, FixtureFormat.JPEG, FabricatedMeta.FULL), "image/jpeg")
        val two = E2E.insert("alias_2.jpg", Fixtures.withMeta(jpeg, FixtureFormat.JPEG, FabricatedMeta.FULL), "image/jpeg")
        E2E.start(E2E.share(listOf(one, two), alias = true))
        E2E.waitForRoute(Route.CLEAN)
        val r0 = E2E.find(CleanTags.report(0), 15_000).text ?: ""
        TestReport.line("T10 alias: clean report 0 has ${r0.length} chars")
        val all = E2E.device.findObjects(androidx.test.uiautomator.By.textContains("ocation")).size
        assertTrue("the clean screen names the location", all >= 1)
        assertFalse("no editor on the stack", Route.EDITOR in E2E.app().stack.map { it.route })
        assertEquals(listOf(Route.CLEAN), E2E.app().stack.map { it.route })
        E2E.device.pressBack()
        E2E.settle(1500)
        assertEquals("back finished the activity", null, E2E.resumed())
    }

    @Smoke
    @Test
    fun unsupportedTypeShowsMessage() {
        val gif = E2E.insert("share.gif", Fixtures.gif(), "image/gif")
        E2E.start(E2E.share(listOf(gif), mime = "image/gif"))
        E2E.waitForRoute(Route.HOME)
        val msg = E2E.find(AppTags.MESSAGE, 10_000).text ?: ""
        TestReport.line("T10 unsupported: message \"$msg\"")
        assertTrue("the message names the file", msg.contains("pbtest_share.gif"))
        assertTrue("the message names the supported types", msg.contains("JPEG, PNG, WebP and HEIC"))
        assertFalse("no editor opened", Route.EDITOR in E2E.app().stack.map { it.route })
        assertFalse(E2E.has(EditorTags.ROOT, 500))
    }
}
