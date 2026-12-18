package com.highsierralabs.photobench.ui.common

import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Build
import android.os.ext.SdkExtensions
import android.provider.MediaStore
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.highsierralabs.photobench.contracts.PickerLauncher
import com.highsierralabs.photobench.contracts.PicturePicker

/**
 * The real PicturePicker (contracts' PicturePicker). rememberLauncher uses rememberLauncherForActivityResult with PickVisualMedia
 * (maxItems 1) or PickMultipleVisualMedia (2 or more), images only, so a result that arrives after a rotation reaches the
 * recomposed callback. maxItems above what the system picker allows (MediaStore.getPickImagesMaxLimit() where the Photo
 * Picker exists) is clamped to it; NO_LIMIT asks for that maximum. On a fallback picker (API 29 without the Photo Picker)
 * that ignores the limit, results beyond maxItems are dropped, keeping the first ones. A launcher that finds no picker
 * activity reports it through onResult(emptyList()) and logs it (tag PB_PICKER); T10 shows its message. Stateless: T10
 * creates one and puts it in Services.
 */
class SystemPicturePicker : PicturePicker {
    @Composable
    override fun rememberLauncher(maxItems: Int, onResult: (List<Uri>) -> Unit): PickerLauncher {
        val current by rememberUpdatedState(onResult)
        val request = remember(maxItems) { pickRequestFor(maxItems, systemMaxItems()) }
        val images = remember { PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly) }
        return key(request) {
            when (request) {
                PickRequest.Single -> {
                    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                        current(listOfNotNull(uri))
                    }
                    remember(launcher) { PickerLauncher { launchOrReport(current) { launcher.launch(images) } } }
                }
                is PickRequest.Multiple -> {
                    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(request.max)) { uris ->
                        current(keepFirst(uris, maxItems.coerceAtMost(request.max)))
                    }
                    remember(launcher) { PickerLauncher { launchOrReport(current) { launcher.launch(images) } } }
                }
            }
        }
    }

    private inline fun launchOrReport(noinline report: (List<Uri>) -> Unit, launch: () -> Unit) {
        try {
            launch()
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "no picker activity: ${e.javaClass.simpleName}")
            report(emptyList())
        }
    }

    companion object {
        private const val TAG = "PB_PICKER"

        /** What the system Photo Picker allows at once; Int.MAX_VALUE where there is none (a fallback picker ignores limits). */
        internal fun systemMaxItems(): Int = when {
            Build.VERSION.SDK_INT >= 33 -> MediaStore.getPickImagesMaxLimit()
            Build.VERSION.SDK_INT >= 30 && SdkExtensions.getExtensionVersion(Build.VERSION_CODES.R) >= 2 -> pickLimitOnR()
            else -> Int.MAX_VALUE
        }

        @android.annotation.SuppressLint("NewApi") // guarded by the R extension check above
        private fun pickLimitOnR(): Int = MediaStore.getPickImagesMaxLimit()
    }
}
