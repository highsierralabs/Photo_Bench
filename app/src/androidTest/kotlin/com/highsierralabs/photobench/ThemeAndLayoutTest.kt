package com.highsierralabs.photobench

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.feature.editor.EditorTags
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.Smoke
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.BenchPalette
import com.highsierralabs.photobench.ui.common.BenchTags
import com.highsierralabs.photobench.ui.common.ColourStyle
import com.highsierralabs.photobench.ui.common.ToolPlacement
import com.highsierralabs.photobench.ui.common.toolPlacement
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * PL-2 (1 of 1): the home follows the system's dark setting (the app's night mode set through UiModeManager, API 31 and up):
 * the background pixel matches the dark and then the light scheme within 4 of 255. Planted fault: the theme called with
 * darkTheme = false.
 *
 * v1.5: the colours choice on the home. With nothing chosen the app is neutral; Pastel recolours the home and the help
 * screen at once, in dark and in light, is stored, and is what a new start of the activity wears (those three in dark
 * only); Neutral brings the greys back. Read from pixels: the background and a home tile (the primary container), each within 4 of 255 of the style's own
 * value, which differ between the styles by more than that. Planted fault: the activity's theme not given the choice.
 */
@RunWith(AndroidJUnit4::class)
class ThemeTest {
    private val ui get() = E2E.ctx.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager

    private val pb get() = E2E.ctx.applicationContext as PhotoBenchApp

    @Before fun setUp() {
        E2E.finishAll()
        E2E.onMain { pb.chooseColours(ColourStyle.NEUTRAL) }
    }

    @After fun tearDown() {
        if (Build.VERSION.SDK_INT >= 31) ui.setApplicationNightMode(UiModeManager.MODE_NIGHT_AUTO)
        E2E.finishAll()
        E2E.onMain { pb.chooseColours(ColourStyle.NEUTRAL) }
    }

    private fun background(): Int {
        val pic = E2E.bounds(BenchTags.PICTURE)
        val shot = Screen.capture()
        try {
            return shot.getPixel(pic.left + 12, pic.top + 12)
        } finally {
            shot.recycle()
        }
    }

    /** A pixel of the first home tile's icon box (the primary container), left of its glyph. */
    private fun tile(): Int {
        val row = E2E.bounds(AppTags.OPEN_GALLERY)
        val d = E2E.ctx.resources.displayMetrics.density
        val shot = Screen.capture()
        try {
            return shot.getPixel(row.left + (21 * d).toInt(), row.centerY())
        } finally {
            shot.recycle()
        }
    }

    private fun hex(c: Int) = Integer.toHexString(c)

    private fun wears(where: String, style: ColourStyle, dark: Boolean) {
        val r = style.roles(dark)
        val bg = background()
        val t = tile()
        TestReport.line("T10 colours $where: background ${hex(bg)} tile ${hex(t)} ($style, dark $dark)")
        assertTrue("$where: the background ${hex(bg)} is not $style's ${hex(r.background)}", near(bg, r.background))
        assertTrue("$where: the home tile ${hex(t)} is not $style's ${hex(r.primaryContainer)}", near(t, r.primaryContainer))
    }

    private fun home() {
        E2E.start(E2E.home())
        E2E.waitForRoute(Route.HOME)
        E2E.find(AppTags.OPEN_ONE)
    }

    private fun choose(tag: String) {
        E2E.tap(AppTags.COLOURS)
        E2E.find(tag)
        E2E.settle(400)
        E2E.tap(tag)
        E2E.settle(900)
        assertTrue("the colours menu stayed open", !E2E.has(tag, 300))
    }

    /** [full]: also the stored word, the help screen and a new start (once is enough: they do not depend on dark or light). */
    private fun theChoice(dark: Boolean, full: Boolean) {
        val where = if (dark) "dark" else "light"
        wears("$where, nothing chosen", ColourStyle.NEUTRAL, dark)
        choose(AppTags.COLOURS_PASTEL)
        wears("$where, Pastel chosen", ColourStyle.PASTEL, dark)
        if (full) theChoiceIsKept(where, dark)
        choose(AppTags.COLOURS_NEUTRAL)
        wears("$where, Neutral chosen", ColourStyle.NEUTRAL, dark)
        assertEquals("neutral", E2E.ctx.getSharedPreferences(ColourStyleStore.FILE, Context.MODE_PRIVATE).getString(ColourStyleStore.KEY, null))
    }

    private fun theChoiceIsKept(where: String, dark: Boolean) {
        assertEquals("pastel", E2E.ctx.getSharedPreferences(ColourStyleStore.FILE, Context.MODE_PRIVATE).getString(ColourStyleStore.KEY, null))
        assertEquals(ColourStyle.PASTEL, ColourStyleStore(E2E.ctx).load())
        // Another screen wears it too: the help screen's background, sampled beside its title's row.
        E2E.tap(AppTags.HELP)
        val about = E2E.bounds(AppTags.ABOUT_ROOT)
        E2E.settle(600)
        val shot = Screen.capture()
        val helpBg = try {
            shot.getPixel(about.right - 24, about.top + about.height() / 12)
        } finally {
            shot.recycle()
        }
        assertTrue("$where: the help screen's background ${hex(helpBg)}", near(helpBg, ColourStyle.PASTEL.roles(dark).background))
        E2E.device.pressBack()
        E2E.waitForRoute(Route.HOME)
        // A new start of the activity wears the choice.
        E2E.finishAll()
        home()
        wears("$where, started again", ColourStyle.PASTEL, dark)
    }

    @Test
    fun thePastelChoiceColoursTheAppAndIsKept() {
        assumeTrue("per-app night mode needs API 31", Build.VERSION.SDK_INT >= 31)
        ui.setApplicationNightMode(UiModeManager.MODE_NIGHT_YES)
        home()
        theChoice(dark = true, full = true)
        ui.setApplicationNightMode(UiModeManager.MODE_NIGHT_NO)
        E2E.settle(2500)
        E2E.find(AppTags.OPEN_ONE)
        theChoice(dark = false, full = false)
    }

    private fun near(a: Int, b: Int) = listOf(16, 8, 0).all { s -> kotlin.math.abs(((a shr s) and 255) - ((b shr s) and 255)) <= 4 }

    @Smoke
    @Test
    fun followsTheSystemDarkSetting() {
        assumeTrue("per-app night mode needs API 31", Build.VERSION.SDK_INT >= 31)
        ui.setApplicationNightMode(UiModeManager.MODE_NIGHT_YES)
        E2E.start(E2E.home())
        E2E.waitForRoute(Route.HOME)
        E2E.find(AppTags.OPEN_ONE)
        val dark = background()
        ui.setApplicationNightMode(UiModeManager.MODE_NIGHT_NO)
        E2E.settle(2500)
        E2E.find(AppTags.OPEN_ONE)
        val light = background()
        TestReport.line("T10 theme: dark ${Integer.toHexString(dark)} light ${Integer.toHexString(light)}")
        assertTrue("dark background ${Integer.toHexString(dark)}", near(dark, BenchPalette.Dark.background))
        assertTrue("light background ${Integer.toHexString(light)}", near(light, BenchPalette.Light.background))
    }
}

/**
 * PL-1 (1 of 3, with T13's ScaffoldPlacementTest and T05's ToolsBesideOrUnderTest): home, join, editor and clean, in the
 * natural orientation and turned: the controls sit under the picture or beside it as toolPlacement says for the window's
 * size (on the phone: under in portrait, beside in landscape), and the picture slot is not blank where a picture belongs.
 * The save sheet is a bottom sheet over the editor, not a scaffold: it is looked at, not probed. Planted fault: every route
 * wrapped in a box of a fixed portrait size (411 x 914 dp), so the scaffold never sees a wide window.
 */
@RunWith(AndroidJUnit4::class)
class LayoutTest {
    private var before: Set<Long> = emptySet()

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
    }

    @After fun tearDown() {
        runCatching { E2E.device.setOrientationNatural() }
        runCatching { E2E.device.unfreezeRotation() }
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    private fun check(where: String) {
        E2E.settle(1200)
        val m = E2E.ctx.resources.displayMetrics
        val a = E2E.resumed()!!
        val w = a.window.decorView.width / m.density
        val h = a.window.decorView.height / m.density
        val expected = toolPlacement(w, h)
        val pic = E2E.bounds(BenchTags.PICTURE)
        val ctl = E2E.bounds(BenchTags.CONTROLS)
        val actual = when {
            ctl.top >= pic.bottom - 2 -> ToolPlacement.UNDER
            ctl.left >= pic.right - 2 -> ToolPlacement.BESIDE
            else -> null
        }
        TestReport.line("T10 layout $where: window ${w.toInt()}x${h.toInt()} dp, expected $expected, picture $pic, controls $ctl")
        assertEquals("$where: tools placement", expected, actual)
    }

    private fun bothWays(where: String, picture: String?) {
        E2E.device.setOrientationNatural()
        if (picture != null) E2E.waitForPicture(picture)
        check("$where natural")
        E2E.device.setOrientationLeft()
        E2E.settle(1500)
        if (picture != null) E2E.waitForPicture(picture)
        check("$where turned")
        E2E.device.setOrientationNatural()
        E2E.settle(1500)
    }

    /** Swipes the screen up until tag is on it. */
    private fun scrollTo(tag: String): androidx.test.uiautomator.UiObject2 {
        val d = E2E.device
        repeat(8) {
            if (E2E.has(tag, 400)) return E2E.find(tag)
            d.swipe(d.displayWidth / 2, (d.displayHeight * 0.75).toInt(), d.displayWidth / 2, (d.displayHeight * 0.3).toInt(), 20)
            E2E.settle(500)
        }
        return E2E.find(tag)
    }

    /** Opens the save panel from the editor, checks where it is, and closes it with Back. */
    private fun savePanel(where: String) {
        val m = E2E.ctx.resources.displayMetrics
        val a = E2E.resumed()!!
        val w = a.window.decorView.width / m.density
        val h = a.window.decorView.height / m.density
        val wide = toolPlacement(w, h) == ToolPlacement.BESIDE
        val pic = E2E.bounds(BenchTags.PICTURE)
        E2E.tap(EditorTags.SAVE)
        E2E.find(com.highsierralabs.photobench.feature.save.SaveTags.PANEL, 10_000)
        E2E.settle(800)
        val panel = E2E.bounds(com.highsierralabs.photobench.feature.save.SaveTags.PANEL)
        val side = E2E.has(AppTags.SAVE_SIDE, 1000)
        TestReport.line("T10 save panel $where: window ${w.toInt()}x${h.toInt()} dp, wide $wide, side $side, picture $pic, panel $panel")
        if (wide) {
            assertTrue("$where: the save panel is not in the side panel", side)
            assertTrue("$where: the panel $panel is not beside the picture $pic", panel.left >= pic.right - 2)
            // T08's bounded height: the panel fills the side panel's height, so its buttons sit at the bottom.
            assertTrue("$where: the panel's height ${panel.height()} is not the window's (${a.window.decorView.height})", panel.height() > a.window.decorView.height * 0.75)
        } else {
            assertTrue("$where: a narrow window got the side panel", !side)
        }
        val running = E2E.has(com.highsierralabs.photobench.feature.save.SaveTags.STOP, 300) || E2E.has(com.highsierralabs.photobench.feature.save.SaveTags.PROGRESS, 300)
        val keyboard = E2E.device.executeShellCommand("dumpsys input_method").contains("mInputShown=true")
        E2E.device.pressBack()
        E2E.settle(1200)
        assertTrue(
            "$where: Back did not close the save panel (before Back: an estimate or save running $running, keyboard up $keyboard)",
            !E2E.has(com.highsierralabs.photobench.feature.save.SaveTags.PANEL, 500),
        )
    }

    @Smoke
    @Test
    fun toolsBesideOnWideUnderOnNarrow() {
        E2E.start(E2E.home())
        E2E.waitForRoute(Route.HOME)
        bothWays("home", null)
        // A-2: Back from the licence text returns to the help screen, then to the home.
        E2E.tap(AppTags.HELP)
        E2E.find(AppTags.ABOUT_ROOT, 5000)
        scrollTo(AppTags.LICENCE_TOGGLE).click()
        E2E.settle(800)
        scrollTo(AppTags.LICENCE)
        E2E.device.pressBack()
        E2E.settle(1000)
        assertTrue("Back from the licence left the help screen (it is ${E2E.top()})", E2E.top() == Route.ABOUT && !E2E.has(AppTags.LICENCE, 500))
        // v1.3.4: the "Made by" section and the app's own MIT License; Back from its text returns to the help screen too.
        scrollTo(AppTags.MADE_BY)
        scrollTo(AppTags.APP_LICENCE_TOGGLE).click()
        E2E.settle(800)
        scrollTo(AppTags.APP_LICENCE)
        E2E.device.pressBack()
        E2E.settle(1000)
        assertTrue("Back from the MIT License left the help screen (it is ${E2E.top()})", E2E.top() == Route.ABOUT && !E2E.has(AppTags.APP_LICENCE, 500))
        E2E.device.pressBack()
        E2E.waitForRoute(Route.HOME)

        val a = E2E.card("layout_a", TestPictures.RED)
        val b = E2E.card("layout_b", TestPictures.BLUE)
        E2E.start(E2E.share(listOf(a, b)))
        E2E.waitForRoute(Route.JOIN)
        bothWays("join", JoinT.VIEWPORT)
        E2E.tap(JoinT.NEXT)
        E2E.waitForRoute(Route.EDITOR)
        E2E.tap(EditorTags.tool("geometry"))
        bothWays("editor", EditorTags.VIEWPORT)
        // A-6: the save panel is a sheet on a narrow window and takes the side panel's place on a wide one.
        savePanel("natural")
        E2E.device.setOrientationLeft()
        E2E.settle(1500)
        E2E.waitForPicture(EditorTags.VIEWPORT)
        savePanel("turned")
        E2E.device.setOrientationNatural()
        E2E.settle(1500)

        E2E.finishAll()
        E2E.start(E2E.share(listOf(a), alias = true))
        E2E.waitForRoute(Route.CLEAN)
        // The clean screen is a list, not a scaffold: its own layout (T09) is looked at; here only that it shows in both.
        E2E.device.setOrientationLeft()
        E2E.settle(1500)
        assertTrue(E2E.has(com.highsierralabs.photobench.feature.clean.CleanTags.LIST, 5000))
        E2E.device.setOrientationNatural()
        E2E.settle(800)
        Unit
    }
}

