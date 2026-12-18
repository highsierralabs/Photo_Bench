package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import kotlin.math.hypot
import kotlin.math.max

/**
 * How a source is brought to a scale s (output px per source px), architecture.md §5 "Downscaling at export" (pure):
 * the decoder's power-of-two [sampleSize] (JPEG and HEIF: DCT scaling, at most 8; PNG and WebP: 1, because their sampled
 * decode skips pixels), then [halvings] exact 2x2-averaging halvings, then the painter's own filtered draw by [finalFactor],
 * in (0.5, 1] for a reduction, above 1 for an enlargement.
 */
data class ReductionPlan(val sampleSize: Int, val halvings: Int, val finalFactor: Double) {
    /** Source px per bitmap px after the decode and the halvings. */
    val reduction: Int get() = sampleSize shl halvings

    companion object {
        /** Largest power-of-two sample the JPEG decoder's DCT scaling gives [M: libjpeg 1/2, 1/4, 1/8]. */
        const val MAX_DECODER_SAMPLE: Int = 8

        /**
         * A PNG or WebP whose full decode would pass this many pixels is sampled to fit. A named limit: such a picture's
         * reduction is point-sampled by the decoder, not averaged, so it may alias. Starting value, plan §10.
         */
        const val NON_JPEG_FULL_DECODE_PX: Long = 100_000_000

        /** The scale a map applies to source px: the longer of the two mapped unit axes. */
        fun axisScale(sourceToOutput: Affine): Double =
            max(hypot(sourceToOutput.sx, sourceToOutput.ky), hypot(sourceToOutput.kx, sourceToOutput.sy))

        fun plan(stored: IntSize, format: PictureFormat, scale: Double, nonJpegBudgetPx: Long = NON_JPEG_FULL_DECODE_PX): ReductionPlan {
            require(scale.isFinite() && scale > 0.0) { "scale must be finite and > 0, got $scale" }
            if (scale >= 1.0) {
                val sample = if (format == PictureFormat.JPEG || format == PictureFormat.HEIF) 1 else budgetSample(stored, nonJpegBudgetPx)
                return ReductionPlan(sample, 0, scale * sample)
            }
            var sample = 1
            when (format) {
                PictureFormat.JPEG, PictureFormat.HEIF -> {
                    // The largest power of two not above 1/s, at most 8 (a 1e-9 slack keeps s = 0.25 exactly at sample 4).
                    while (sample < MAX_DECODER_SAMPLE && sample * 2 <= 1.0 / scale + 1e-9) sample *= 2
                }
                else -> sample = budgetSample(stored, nonJpegBudgetPx)
            }
            var r = scale * sample
            var halvings = 0
            while (r <= 0.5 + 1e-12) {
                r *= 2.0
                halvings++
            }
            return ReductionPlan(sample, halvings, r)
        }

        /** 1, or the power of two that brings a full decode under the budget. */
        private fun budgetSample(stored: IntSize, budgetPx: Long): Int {
            var sample = 1
            while (stored.pixels / (sample.toLong() * sample) > budgetPx) sample *= 2
            return sample
        }
    }
}
