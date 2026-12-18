package com.highsierralabs.photobench.feature.save

import android.content.Context
import android.content.SharedPreferences
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.core.model.Limits

/** The remembered choice (OUT-2): written when a save succeeds, read when the panel opens. */
internal data class SaveSettings(
    val format: OutputFormat = OutputFormat.JPEG,
    val quality: Int = Limits.DEFAULT_QUALITY,
    val targetOn: Boolean = false,
    /** The last target in bytes. */
    val targetBytes: Long = TargetInput.DEFAULT_BYTES,
)

internal interface SaveSettingsStore {
    fun read(): SaveSettings
    fun write(settings: SaveSettings)
}

/**
 * The store over SharedPreferences, file `save_settings`, private mode. The app's backup is off (D-22), so it never leaves
 * the device. Values out of range read back as the defaults.
 */
internal class PrefsSaveSettingsStore(private val prefs: SharedPreferences) : SaveSettingsStore {
    constructor(context: Context) : this(context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    override fun read(): SaveSettings {
        val d = SaveSettings()
        val format = when (prefs.getString(KEY_FORMAT, null)) {
            OutputFormat.PNG.name -> OutputFormat.PNG
            else -> OutputFormat.JPEG
        }
        val quality = prefs.getInt(KEY_QUALITY, d.quality).takeIf { it in QUALITY_MIN..Limits.QUALITY_MAX } ?: d.quality
        val target = prefs.getLong(KEY_TARGET, d.targetBytes).takeIf { it in TargetInput.MIN_BYTES..TargetInput.MAX_BYTES } ?: d.targetBytes
        return SaveSettings(format, quality, prefs.getBoolean(KEY_TARGET_ON, d.targetOn), target)
    }

    override fun write(settings: SaveSettings) {
        prefs.edit()
            .putString(KEY_FORMAT, settings.format.name)
            .putInt(KEY_QUALITY, settings.quality)
            .putBoolean(KEY_TARGET_ON, settings.targetOn)
            .putLong(KEY_TARGET, settings.targetBytes)
            .apply()
    }

    companion object {
        const val FILE: String = "save_settings"
        const val KEY_FORMAT: String = "format"
        const val KEY_QUALITY: String = "jpeg_quality"
        const val KEY_TARGET_ON: String = "target_on"
        const val KEY_TARGET: String = "target_bytes"
    }
}

/** The quality slider's range (plans/T08-save.md §10: the floor of 40 bounds the search, not the user's own choice). */
internal const val QUALITY_MIN: Int = 10
