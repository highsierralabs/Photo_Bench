package com.highsierralabs.photobench.ui.common

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.highsierralabs.photobench.testing.host.HostActivity
import com.highsierralabs.photobench.testing.host.HostExtras

/**
 * T13's debug host. `node scripts/device.mjs host T13 --module ui/common --on phone --extra pb.scene=<scene> [--extra pb.theme=dark]`.
 * Scenes: viewport (default; `pb.immediate=true` for the startImmediately variant), scaffold, pickers, icons, formats, theme,
 * picker; since version 1.2 preview (`pb.doc=edited|checker|light|card`, `pb.open=true`) and loupe; since 1.6 blur.
 * `pb.style=pastel` draws any scene in the pastel colours.
 */
class DebugHostActivity : HostActivity() {
    @Composable
    override fun Content(extras: HostExtras) {
        val dark = when (extras.theme) {
            "dark" -> true
            "light" -> false
            else -> isSystemInDarkTheme()
        }
        PhotoBenchTheme(darkTheme = dark, style = if (extras.string("pb.style") == "pastel") ColourStyle.PASTEL else ColourStyle.NEUTRAL) {
            Surface(Modifier.fillMaxSize()) {
                when (extras.string("pb.scene") ?: "viewport") {
                    "scaffold" -> ScaffoldScene(extras)
                    "pickers" -> PickersScene()
                    "icons" -> IconsScene()
                    "blur" -> BlurScene()
                    "formats" -> FormatsScene()
                    "theme" -> ThemeScene()
                    "picker" -> PickerScene()
                    "preview" -> PreviewScene(extras)
                    "loupe" -> LoupeScene()
                    else -> ViewportScene(
                        immediate = extras.string("pb.immediate") == "true",
                        startZoom = extras.string("pb.zoom")?.toFloatOrNull() ?: 1f,
                    )
                }
            }
        }
    }
}
