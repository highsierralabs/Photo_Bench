package com.highsierralabs.photobench.feature.save

import com.highsierralabs.photobench.contracts.EncodedFile
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.OutputPlan
import com.highsierralabs.photobench.contracts.SavedPicture

/** What the controls hold. The target is a preset or the typed "Other" value. */
internal data class SaveInputs(
    val format: OutputFormat = OutputFormat.JPEG,
    val quality: Int = SaveSettings().quality,
    val targetOn: Boolean = false,
    /** The chosen preset in bytes; null when "Other" is chosen. */
    val preset: Long? = TargetInput.DEFAULT_BYTES,
    val otherText: String = "",
    val otherUnit: SizeUnit = SizeUnit.MB,
) {
    /** The target in bytes, or null when "Other" holds no valid value. */
    val targetBytes: Long? get() = preset ?: TargetInput.parse(otherText, otherUnit)

    /** "Other" is chosen and its text is not a valid target (the field says so; no estimate runs). */
    val otherInvalid: Boolean get() = preset == null && targetBytes == null

    fun toSettings(fallbackTarget: Long): SaveSettings = SaveSettings(format, quality, targetOn, targetBytes ?: fallbackTarget)

    companion object {
        fun from(s: SaveSettings): SaveInputs {
            val preset = s.targetBytes.takeIf { it in TargetInput.presets }
            val (text, unit) = if (preset == null) TargetInput.textFor(s.targetBytes) else "" to SizeUnit.MB
            return SaveInputs(s.format, s.quality, s.targetOn, preset, text, unit)
        }
    }
}

/** Which search an estimate is running. */
internal enum class EstimateKind {
    /** The highest JPEG quality under the target. */
    QUALITY,

    /** The target was not reachable at full size: the downscale that fits at quality 80. */
    DOWNSCALE,

    /** "Make it smaller and keep PNG". */
    PNG,
}

internal enum class SaveStep { DECODING, DRAWING, ENCODING, STRIPPING, WRITING }

/** The panel's state machine (plans/T08-save.md M1). */
internal sealed interface SavePhase {
    /** Controls only. stopped: target mode is on but its estimate was stopped; "Find size" restarts it. */
    data class Editing(val stopped: Boolean = false) : SavePhase

    data class Estimating(
        val kind: EstimateKind,
        val step: Int = 0,
        val of: Int = 0,
        val lastQuality: Int? = null,
        val lastBytes: Long? = null,
        /** 0..1 for the bar. */
        val fraction: Float = 0f,
    ) : SavePhase

    /** The measured encode, held until saved or discarded; its quality, size and bytes are what is saved (D-06). */
    data class Fits(val encoded: EncodedFile, val bytes: Long) : SavePhase

    /** Even the floor is over the target. offer: the measured downscale that fits, or null. */
    data class Unreachable(val format: OutputFormat, val floorBytes: Long, val offer: EncodedFile?, val offerBytes: Long?) : SavePhase

    /** PNG with a target: the explanation and its two offers; nothing is encoded. */
    data object PngTarget : SavePhase

    data class Saving(val step: SaveStep, val fraction: Float) : SavePhase

    /** asked: the name handed to the saver; the stored name ([SavedPicture.displayName]) may carry a number. */
    data class Saved(val picture: SavedPicture, val asked: String? = null) : SavePhase

    data class Failed(val message: String) : SavePhase
}

internal data class SaveUiState(
    val inputs: SaveInputs,
    val plan: OutputPlan?,
    val isJoin: Boolean,
    val phase: SavePhase,
    /** The file name field (M5): not in [SaveInputs], so it is never kept for process death (PL-4) nor remembered. */
    val name: NameField = NameField.of(""),
) {
    val running: Boolean get() = phase is SavePhase.Estimating || phase is SavePhase.Saving

    /** The suffix beside the name field, from the format choice. */
    val suffix: String get() = "." + inputs.format.extension

    /** Controls that change the output are locked while a save runs or after it is done. */
    val controlsLocked: Boolean get() = phase is SavePhase.Saving || phase is SavePhase.Saved
}
