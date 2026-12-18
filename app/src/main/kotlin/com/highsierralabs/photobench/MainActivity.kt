package com.highsierralabs.photobench

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme

/**
 * The one activity (T10). Started as itself (launcher, "Photo Bench" share target) or through RemoveMetadataAlias (the
 * "Remove metadata" target); intent.component tells which (D-13). Launch mode standard: a share from another app opens a new
 * instance on top of that app, so Back returns to it.
 */
class MainActivity : ComponentActivity() {
    private val app: AppViewModel by viewModels { AppViewModel.Factory }

    /** For the app's own device cases: read-only use. */
    internal val appModel: AppViewModel get() = app

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val restoredEntries = savedStateRegistry.consumeRestoredStateForKey(KEY_ENTRIES)
        savedStateRegistry.registerSavedStateProvider(KEY_ENTRIES) { app.saveEntries() }
        // With saved state the flow is restored and the launch intent is not read again (PL-4).
        app.start(if (savedInstanceState == null) launchOf(this, intent) else null, restoredEntries)
        setContent {
            PhotoBenchTheme {
                if (app.finishRequested) LaunchedEffect(Unit) { finish() }
                AppRoot(app)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        app.onNewLaunch(launchOf(this, intent))
    }

    companion object {
        private const val KEY_ENTRIES = "pb.entries"

        /** The intent as a Launch: its action, the component it arrived at, EXTRA_STREAM in order, else ClipData. */
        fun launchOf(context: android.content.Context, intent: Intent?): Launch<Uri> {
            if (intent == null) return Launch.Home
            val action = intent.action
            val stream: List<Uri> = when (action) {
                Intent.ACTION_SEND -> listOfNotNull(intent.streamExtra())
                Intent.ACTION_SEND_MULTIPLE -> intent.streamListExtra()
                else -> emptyList()
            } + DebugIntake.uris(context, intent)
            val clip = intent.clipData?.let { c -> (0 until c.itemCount).mapNotNull { c.getItemAt(it).uri } }.orEmpty()
            return IntentRouting.route(action, intent.component?.className, stream, clip)
        }

        @Suppress("DEPRECATION")
        private fun Intent.streamExtra(): Uri? = runCatching {
            if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
        }.getOrNull()

        @Suppress("DEPRECATION")
        private fun Intent.streamListExtra(): List<Uri> = runCatching {
            if (Build.VERSION.SDK_INT >= 33) getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
        }.getOrNull()?.filterNotNull().orEmpty()
    }
}
