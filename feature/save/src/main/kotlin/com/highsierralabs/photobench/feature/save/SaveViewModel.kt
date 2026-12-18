package com.highsierralabs.photobench.feature.save

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.MediaSaver
import com.highsierralabs.photobench.contracts.OutputFormat

/**
 * Holds the [SaveController] across configuration changes; the inputs also go to the SavedStateHandle so they outlive the
 * process (a running estimate or save does not, plans/T08-save.md §3).
 */
internal class SaveViewModel(
    private val handle: SavedStateHandle,
    imaging: Imaging,
    saver: MediaSaver,
    store: SaveSettingsStore,
) : ViewModel() {
    val controller = SaveController(
        scope = viewModelScope,
        imaging = imaging,
        saver = saver,
        store = store,
        restored = restore(handle),
        onInputs = { keep(handle, it) },
    )

    override fun onCleared() {
        controller.release()
    }

    companion object {
        private const val K_FORMAT = "pb.save.format"
        private const val K_QUALITY = "pb.save.quality"
        private const val K_TARGET_ON = "pb.save.targetOn"
        private const val K_PRESET = "pb.save.preset"
        private const val K_TEXT = "pb.save.otherText"
        private const val K_UNIT = "pb.save.otherUnit"

        fun restore(h: SavedStateHandle): SaveInputs? {
            val format = h.get<String>(K_FORMAT) ?: return null
            return SaveInputs(
                format = if (format == OutputFormat.PNG.name) OutputFormat.PNG else OutputFormat.JPEG,
                quality = h.get<Int>(K_QUALITY) ?: SaveSettings().quality,
                targetOn = h.get<Boolean>(K_TARGET_ON) ?: false,
                preset = h.get<Long>(K_PRESET)?.takeIf { it > 0 },
                otherText = h.get<String>(K_TEXT) ?: "",
                otherUnit = if (h.get<String>(K_UNIT) == SizeUnit.KB.name) SizeUnit.KB else SizeUnit.MB,
            )
        }

        fun keep(h: SavedStateHandle, i: SaveInputs) {
            h[K_FORMAT] = i.format.name
            h[K_QUALITY] = i.quality
            h[K_TARGET_ON] = i.targetOn
            h[K_PRESET] = i.preset ?: 0L
            h[K_TEXT] = i.otherText
            h[K_UNIT] = i.otherUnit.name
        }
    }
}
