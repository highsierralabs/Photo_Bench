package com.highsierralabs.photobench.testing.host

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * The base of every module's debug host (plans/T00-foundation.md §4.1, §4.6.9). A module declares
 * `<namespace>.DebugHostActivity` in its androidTest manifest, exported, extending this class; `node scripts/device.mjs host`
 * builds the module's test APK, installs it and starts the activity with each `--extra key=value` as a string extra.
 *
 * The base applies `pb.orientation`, draws [Content], adds a small "Recreate" button in the top end corner (bare Material 3,
 * test tag `pb.host.recreate`) and logs `PB_HOST ready` when the first frame is drawn.
 */
abstract class HostActivity : ComponentActivity() {

    /** Wrap it in your module's theme yourself (ui/common's PhotoBenchTheme, or testing-ui's HostTheme). */
    @Composable
    abstract fun Content(extras: HostExtras)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val extras = HostExtras(intent)
        when (extras.orientation) {
            "portrait" -> requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            "landscape" -> requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        setContent {
            Box(Modifier.fillMaxSize()) {
                Content(extras)
                MaterialTheme {
                    FilledTonalButton(
                        onClick = { recreate() },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .safeDrawingPadding()
                            .padding(4.dp)
                            .testTag(RECREATE_TAG),
                    ) { Text("Recreate") }
                }
            }
            LaunchedEffect(Unit) {
                withFrameNanos { }
                Log.i(LOG_TAG, "ready")
            }
        }
    }

    companion object {
        const val RECREATE_TAG: String = "pb.host.recreate"
        const val LOG_TAG: String = "PB_HOST"
    }
}

/** The extras a host was started with. Any thread. */
class HostExtras(intent: Intent) {
    private val values: Map<String, String> = buildMap {
        val b = intent.extras ?: return@buildMap
        for (key in b.keySet()) {
            @Suppress("DEPRECATION")
            val v = b.get(key)
            if (v != null) put(key, v.toString())
        }
    }

    /** Any "pb.*" extra the module defines. */
    fun string(key: String): String? = values[key]

    /** "pb.theme": light | dark | system (the default). */
    val theme: String = values["pb.theme"]?.takeIf { it == "light" || it == "dark" } ?: "system"

    /** "pb.orientation": portrait | landscape; applied by the base. Null when not given. */
    val orientation: String? = values["pb.orientation"]?.takeIf { it == "portrait" || it == "landscape" }
}
