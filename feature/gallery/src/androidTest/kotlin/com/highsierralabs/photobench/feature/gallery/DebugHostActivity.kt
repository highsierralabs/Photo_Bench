package com.highsierralabs.photobench.feature.gallery

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.highsierralabs.photobench.testing.host.HostActivity
import com.highsierralabs.photobench.testing.host.HostExtras
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * T14's debug host (`node scripts/device.mjs host T14 --on phone [--extra ...]`) and the device cases' host for GL-8.
 * Extras (all optional):
 * - `pb.seed=1` (look only): seeds `Pictures/pbtest_gal_look/` with generated pictures (and two subfolders) when it is
 *   absent, then shows the gallery. Never the operator's photos.
 * - `pb.pickerStart=<path under the primary volume>` (for example `Pictures/pbtest_gal_look`): the folder picker opens
 *   there instead of DCIM, so it can be driven with a few taps.
 * - `pb.theme=light|dark`, `pb.orientation=portrait|landscape` (the base applies the orientation); `pb.style=pastel` (look
 *   only, v1.5) for the pastel colours.
 * - `pb.tileDp=<dp>` (look only, 1.4.1): the grid's level, stored before the gallery opens (62, 74, 92, 104, 120, 160, 240).
 * The callbacks are logged under PB_HOST and recorded in [HostCalls] for the device cases.
 */
class DebugHostActivity : HostActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // GL-8, a killed process: a case hands over a saved state that went through a Parcel; it is restored as the
        // system restores an activity after its process was killed (a new activity, new view models, that bundle).
        val restored = HostRestore.pending
        HostRestore.pending = null
        super.onCreate(restored ?: savedInstanceState)
    }

    @Composable
    override fun Content(extras: HostExtras) {
        val context = LocalContext.current
        var ready by remember { mutableStateOf(extras.string("pb.seed") != "1") }
        if (!ready) {
            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) { LookFolder.seedIfAbsent(context) }
                ready = true
            }
            return
        }
        // 1.4.1, looking only: `pb.tileDp=<dp>` stores the grid's level before the view model reads it (a pinch is the
        // user's way; the shell cannot inject one).
        extras.string("pb.tileDp")?.toIntOrNull()?.let { dp -> remember(dp) { PrefsViewStore(context).writeTileDp(dp); dp } }
        val start = extras.string("pb.pickerStart")
        val vm: GalleryViewModel = viewModel(
            factory = if (start == null) GalleryViewModel.factory() else GalleryViewModel.factoryWith({ c -> StartAt(c, start) }),
        )
        val dark = when (extras.theme) {
            "dark" -> true
            "light" -> false
            else -> androidx.compose.foundation.isSystemInDarkTheme()
        }
        PhotoBenchTheme(darkTheme = dark, style = com.highsierralabs.photobench.testing.ui.hostStyle(extras)) {
            GalleryScreen(
                vm,
                onBack = { HostCalls.backs++; Log.i(LOG_TAG, "onBack") },
                onEdit = { HostCalls.edits += it; Log.i(LOG_TAG, "onEdit") },
                onJoin = { HostCalls.joins += listOf(it); Log.i(LOG_TAG, "onJoin ${it.size}") },
                onClean = { HostCalls.cleans += listOf(it); Log.i(LOG_TAG, "onClean ${it.size}") },
            )
        }
    }
}

/** The real source with the picker opening at another folder (tests and looking; the app's opens at DCIM). */
internal class StartAt(context: Context, private val relativePath: () -> String) : GallerySource by AndroidGallerySource(context) {
    constructor(context: Context, relativePath: String) : this(context, { relativePath })

    override val pickerStart: String
        get() = DocumentsContract.buildDocumentUri(AndroidGallerySource.EXTERNAL_STORAGE, "primary:" + relativePath().trim('/')).toString()
}

/** What the screen handed out, for the device cases. */
internal object HostCalls {
    @Volatile var backs = 0
    val edits: MutableList<Uri> = java.util.Collections.synchronizedList(ArrayList())
    val joins: MutableList<List<Uri>> = java.util.Collections.synchronizedList(ArrayList())
    val cleans: MutableList<List<Uri>> = java.util.Collections.synchronizedList(ArrayList())

    fun clear() {
        backs = 0
        edits.clear()
        joins.clear()
        cleans.clear()
    }
}

/** A saved state for the next host to restore from (GL-8, a killed process). */
internal object HostRestore {
    @Volatile var pending: Bundle? = null
}
