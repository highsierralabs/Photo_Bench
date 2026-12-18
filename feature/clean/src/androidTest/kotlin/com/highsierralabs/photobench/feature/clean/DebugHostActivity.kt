package com.highsierralabs.photobench.feature.clean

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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * T09's debug host (`node scripts/device.mjs host T09 --on phone4 --extra pb.scene=<s> ...`), for looking only. Scenes:
 * `mixed` (default: Ultra HDR-like JPEG, the same stored sideways, PNG and WebP with everything), `bad` (HEIC when the device
 * can make one, truncated JPEG, GIF, plain JPEG), `six` (six of them), `one` (the Ultra HDR-like JPEG). Extras:
 * `pb.theme=light|dark`, `pb.orientation=portrait|landscape`, `pb.heic=1` ticks every JPEG-copy box, `pb.autoclean=1` starts
 * Clean once everything is read, `pb.slowMs=<n>` spends n ms on each item first so "Cleaning" can be seen, `pb.bare=<n>`
 * gives the first n pictures bare numbers for names, as the Photo Picker does (look only: do not clean with it).
 * v1.1 (OUT-8): scene `viewer` (`Fixtures.viewer` JPEG, PNG and WebP, and the HEIC when the device can make one), and
 * `pb.viewer=<i>` opens the metadata viewer on card i once it is read. The lister is core/meta's MetaLister, or with
 * `pb.lister=fake` the planted listing (fabricated values only either way: the host serves only generated fixtures).
 */
class DebugHostActivity : HostActivity() {
    @Composable
    override fun Content(extras: HostExtras) {
        val context = LocalContext.current
        val scene = extras.string("pb.scene") ?: "mixed"
        var inputs by remember { mutableStateOf(HostState.inputs) }
        LaunchedEffect(Unit) {
            if (inputs == null) {
                val made = withContext(Dispatchers.Default) {
                    val set = when (scene) {
                        "bad" -> CleanFixtures.bad()
                        "six" -> CleanFixtures.six()
                        "one" -> listOf(CleanFixtures.ultra())
                        "viewer" -> CleanFixtures.viewerSet()
                        else -> CleanFixtures.mixed()
                    }
                    CleanFixtures.serve(context, set).map { CleanInput.FromUri(it.uri) }
                }
                HostState.inputs = made
                inputs = made
            }
        }
        val list = inputs ?: return
        // OUT-8: core/meta's MetaLister, as the app binds it; pb.lister=fake gives the viewer fixtures' planted listing instead.
        val lister = remember {
            HostState.lister ?: (if (extras.string("pb.lister") == "fake") ViewerListers.planted() else com.highsierralabs.photobench.core.meta.MetaLister)
                .also { HostState.lister = it }
        }
        val services = remember { HostState.services ?: TestServices.services(context, TestServices.newSession(context)).also { HostState.services = it } }
        val slow = extras.string("pb.slowMs")?.toLongOrNull() ?: 0L
        val bare = extras.string("pb.bare")?.toIntOrNull() ?: 0
        val vm: CleanViewModel = viewModel(factory = CleanViewModel.factoryWith(services, list, lister) { real ->
            val named = if (bare > 0) BareNames(real, bare) else real
            if (slow > 0) SlowEngine(named, slow) else named
        })
        LaunchedEffect(vm) {
            val open = extras.string("pb.viewer")?.toIntOrNull()
            if (open != null && !HostState.viewerOpened) {
                vm.state.first { s -> s.items.getOrNull(open)?.info != null }
                HostState.viewerOpened = true
                vm.openViewer(open)
            }
            if (extras.string("pb.heic") == "1" || extras.string("pb.autoclean") == "1") {
                vm.state.first { !it.reading }
                if (extras.string("pb.heic") == "1") vm.state.value.items.filter { it.info?.kind == ItemKind.HEIC }.forEach { vm.setJpegCopy(it.index, true) }
                if (extras.string("pb.autoclean") == "1" && !HostState.autocleaned) {
                    HostState.autocleaned = true
                    vm.clean()
                }
            }
        }
        val dark = when (extras.theme) {
            "dark" -> true
            "light" -> false
            else -> androidx.compose.foundation.isSystemInDarkTheme()
        }
        PhotoBenchTheme(darkTheme = dark) {
            CleanScreen(vm, onDone = { Log.i(HostActivity.LOG_TAG, "onDone"); finish() })
        }
    }

    /** Survives a recreate, as the app's own state would. */
    private object HostState {
        var inputs: List<CleanInput>? = null
        var services: com.highsierralabs.photobench.contracts.Services? = null
        var autocleaned = false
        var viewerOpened = false
        var lister: com.highsierralabs.photobench.core.model.MetadataLister? = null
    }
}
