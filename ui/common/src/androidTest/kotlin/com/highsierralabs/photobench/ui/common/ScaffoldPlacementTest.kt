package com.highsierralabs.photobench.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Text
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
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * PL-1 (1 of 3): BenchScaffold hosted in boxes of 411x914, 914x411, 599x400 and 1280x800 dp. Each box is drawn scaled down
 * to fit the screen (a graphics layer, so the scaffold still measures at the box's size). The controls are below the
 * picture on the narrow ones and to its right on the wide ones, and the screen pixel at the picture slot's centre is the
 * card's colour.
 */
@RunWith(AndroidJUnit4::class)
class ScaffoldPlacementTest {
    @get:Rule val rule = createComposeRule()

    private val card = 0xFF20A0E0.toInt()

    @Test
    fun underOnNarrowBesideOnWide() {
        val boxes = listOf(Triple(411, 914, false), Triple(914, 411, true), Triple(599, 400, false), Triple(1280, 800, true))
        var box by mutableStateOf(boxes[0])
        rule.setContent {
            PhotoBenchTheme(darkTheme = false) {
                val conf = LocalConfiguration.current
                val (w, h) = box
                val scale = minOf(1f, conf.screenWidthDp * 0.9f / w, conf.screenHeightDp * 0.8f / h)
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    Box(
                        Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
                            .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) }
                            .requiredSize(w.dp, h.dp),
                    ) {
                        BenchScaffold(
                            topBar = { Text("top", Modifier.height(48.dp)) },
                            picture = { Box(Modifier.fillMaxSize().background(argbColor(card))) },
                            controls = { Text("controls", Modifier.fillMaxWidth().height(120.dp)) },
                        )
                    }
                }
            }
        }
        for (b in boxes) {
            box = b
            rule.waitForIdle()
            val pic = rule.onNodeWithTag(BenchTags.PICTURE, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val ctl = rule.onNodeWithTag(BenchTags.CONTROLS, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val (w, h, wide) = b
            val beside = ctl.left >= pic.right - 1f && ctl.top < pic.bottom
            val under = ctl.top >= pic.bottom - 1f && ctl.left < pic.right
            TestReport.line("T13 scaffold ${w}x$h picture=${pic.short()} controls=${ctl.short()} beside=$beside under=$under")
            if (wide) assertTrue("${w}x$h: the controls are not beside the picture ($pic, $ctl)", beside)
            else assertTrue("${w}x$h: the controls are not under the picture ($pic, $ctl)", under)
            // The picture is drawn, not covered: the screen pixel at the slot's centre is the card's colour. The compose
            // root is at the screen's origin (library test APKs draw edge to edge).
            Thread.sleep(500) // the frame reaches the screen after Compose is idle
            val shot = Screen.capture()
            try {
                val px = PixelProbe.colourAt(shot, pic.center.x.toInt(), pic.center.y.toInt())
                assertTrue("${w}x$h: the picture slot's centre is %08X, not the card".format(px), PixelProbe.matches(px, card, 6))
            } finally {
                shot.recycle()
            }
        }
    }

    private fun Rect.short() = "[%.0f,%.0f,%.0f,%.0f]".format(left, top, right, bottom)
}
