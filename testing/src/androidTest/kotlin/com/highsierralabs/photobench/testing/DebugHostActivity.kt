package com.highsierralabs.photobench.testing

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import com.highsierralabs.photobench.testing.host.HostActivity
import com.highsierralabs.photobench.testing.host.HostExtras

/**
 * T00's own debug host, over a bare Material 3 theme (D-T00-16). Scenes by `pb.scene`:
 * - `card` (default): TestPictures.card(1200, 800) fitted to the window; `pb.touches=true` draws a dot at every pointer
 *   position it receives;
 * - `dirty-files`: what CleanCheck finds in each dirty fixture, kinds only;
 * - `orientations`: the eight oriented JPEG fixtures decoded without orientation, in a grid.
 */
class DebugHostActivity : HostActivity() {
    @Composable
    override fun Content(extras: HostExtras) {
        val dark = when (extras.theme) {
            "dark" -> true
            "light" -> false
            else -> isSystemInDarkTheme()
        }
        MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
            Surface(Modifier.fillMaxSize()) {
                when (extras.string("pb.scene") ?: "card") {
                    "dirty-files" -> DirtyFilesScene()
                    "orientations" -> OrientationsScene()
                    else -> CardScene(touches = extras.string("pb.touches") == "true")
                }
            }
        }
    }
}

@Composable
private fun CardScene(touches: Boolean) {
    val card = remember { TestPictures.card(1200, 800).asImageBitmap() }
    val points = remember { mutableStateListOf<Offset>() }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Image(card, contentDescription = "test card", contentScale = ContentScale.Fit, filterQuality = FilterQuality.None,
            modifier = Modifier.fillMaxSize())
        if (touches) {
            Canvas(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent()
                            for (c in e.changes) {
                                for (h in c.historical) points.add(h.position)
                                points.add(c.position)
                            }
                        }
                    }
                },
            ) {
                for (p in points) drawCircle(Color.White, radius = 6.dp.toPx(), center = p)
            }
        }
    }
}

