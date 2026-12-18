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
 */
@RunWith(AndroidJUnit4::class)
class ThemeTest {
    private val ui get() = E2E.ctx.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager

    @Before fun setUp() = E2E.finishAll()

    @After fun tearDown() {
        if (Build.VERSION.SDK_INT >= 31) ui.setApplicationNightMode(UiModeManager.MODE_NIGHT_AUTO)
        E2E.finishAll()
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

    @Smoke
    @Test
    fun toolsBesideOnWideUnderOnNarrow() {
        E2E.start(E2E.home())
        E2E.waitForRoute(Route.HOME)
        bothWays("home", null)

        val a = E2E.card("layout_a", TestPictures.RED)
        val b = E2E.card("layout_b", TestPictures.BLUE)
        E2E.start(E2E.share(listOf(a, b)))
        E2E.waitForRoute(Route.JOIN)
        bothWays("join", JoinT.VIEWPORT)
        E2E.tap(JoinT.NEXT)
        E2E.waitForRoute(Route.EDITOR)
        E2E.tap(EditorTags.tool("geometry"))
        bothWays("editor", EditorTags.VIEWPORT)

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

