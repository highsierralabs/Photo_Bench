package com.highsierralabs.photobench.contracts

import androidx.compose.runtime.Composable

fun interface PickerLauncher {
    fun launch()
}

interface PicturePicker {
    /**
     * A launcher bound to this composition. maxItems 1: one picture; 2 or more: several, clamped to what the system picker allows
     * (NO_LIMIT asks for that maximum; the clean flow uses it, the join asks for Limits.JOIN_MAX_CELLS). onResult gets content URIs in the
     * order picked (empty when cancelled), on the main thread, also when the result arrives after a rotation. Implemented by ui/common's
     * SystemPicturePicker (T13).
     */
    @Composable
    fun rememberLauncher(maxItems: Int, onResult: (List<android.net.Uri>) -> Unit): PickerLauncher

    companion object {
        const val NO_LIMIT: Int = Int.MAX_VALUE
    }
}
