package com.highsierralabs.photobench.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.contracts.LocalServices
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.Services
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.testing.FakePicturePicker
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.BenchTags
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

/**
 * PL-1 (1 of 3, with T13's ScaffoldPlacementTest and T10's LayoutTest): the editor with the geometry tool active inside a
 * 411 x 914 dp box has its controls under the picture, and the geometry controls inside the controls slot; inside 914 x 411
 * dp the controls sit at or right of the picture's right edge; at both the viewport shows picture pixels. Each box is drawn
 * scaled to fit the screen (a graphics layer, so the editor still measures at the box's size). Planted fault: the editor
 * lays its tool controls out in its own column under the scaffold instead of the scaffold's controls slot.
 */
@RunWith(AndroidJUnit4::class)
class ToolsBesideOrUnderTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun layoutFollowsWindowShape() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val parts = EditorHostProbe.parts(ctx)
        val (services, ref) = runBlocking {
            val session = parts.sessions.create()
            val bmp = TestPictures.card(1500, 1000)
            val fx = FixtureUris.png(ctx, "layout-card.png", bmp)
            bmp.recycle()
            val opened = parts.imaging.open(fx.uri, session) as OpenResult.Opened
            Services(parts.imaging, parts.mediaSaver, parts.sessions, FakePicturePicker(emptyList()), session) to opened.ref
        }
        val vm = EditorViewModel(services, EditorSnapshot(EditorSnapshot.start(ref).history, GeometryTool.ID))
        val boxes = listOf(Triple(411, 914, false), Triple(914, 411, true))
        var box by mutableStateOf(boxes[0])
        rule.setContent {
            PhotoBenchTheme(darkTheme = false) {
                val conf = LocalConfiguration.current
                val (w, h) = box
                val scale = minOf(1f, conf.screenWidthDp * 0.95f / w, conf.screenHeightDp * 0.85f / h)
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    Box(
                        Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
                            .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) }
                            .requiredSize(w.dp, h.dp),
                    ) {
                        CompositionLocalProvider(LocalServices provides services) {
                            EditorScreen(vm, editorOwnTools(), onEvent = {})
                        }
                    }
                }
            }
        }
        rule.waitUntil(30_000) { vm.preview != null }
        for (b in boxes) {
            box = b
            rule.waitForIdle()
            Thread.sleep(500)
            fun bounds(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val pic = bounds(BenchTags.PICTURE)
            val ctl = bounds(BenchTags.CONTROLS)
            val dial = bounds("pb.geometry.dial")
            val (w, h, wide) = b
            val beside = ctl.left >= pic.right - 1f && ctl.top < pic.bottom
            val under = ctl.top >= pic.bottom - 1f && ctl.left < pic.right
            val dialInside = dial.left >= ctl.left - 1f && dial.right <= ctl.right + 1f && dial.top >= ctl.top - 1f && dial.bottom <= ctl.bottom + 1f
            TestReport.line("T05 layout ${w}x$h picture=$pic controls=$ctl dial=$dial beside=$beside under=$under")
            if (wide) assertTrue("${w}x$h: the controls are not beside the picture ($pic, $ctl)", beside)
            else assertTrue("${w}x$h: the controls are not under the picture ($pic, $ctl)", under)
            assertTrue("${w}x$h: the geometry controls are not in the controls slot ($dial, $ctl)", dialInside)
            // The viewport is not blank: the card's saturated corner and dot colours are on screen inside the picture slot.
            val shot = Screen.capture()
            try {
                val region = IntRect(pic.left.roundToInt(), pic.top.roundToInt(), pic.right.roundToInt(), pic.bottom.roundToInt())
                val n = (TestPictures.CARD_CORNERS.values + TestPictures.CARD_DOTS).sumOf { PixelProbe.countOf(shot, it, 30, region) }
                TestReport.line("T05 layout ${w}x$h picture pixels=$n")
                assertTrue("${w}x$h: the viewport shows no picture", n > 200)
            } finally {
                shot.recycle()
            }
        }
    }
}
