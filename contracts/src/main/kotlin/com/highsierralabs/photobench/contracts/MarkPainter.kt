package com.highsierralabs.photobench.contracts

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Mark

/** Draws marks (T06). Imaging receives it from T04's factory. */
interface MarkPainter {
    /**
     * Called from the main thread and an export thread at once: re-entrant. What it draws is what is saved (no selection decoration).
     * Imaging calls it after the picture, under the same source-to-canvas matrix.
     */
    fun draw(canvas: android.graphics.Canvas, marks: List<Mark>, sourceToCanvas: Affine)

    /** The id of the topmost mark (last in the list first) within tolerancePx of (x, y), canvas px; null if none. */
    fun hitTest(marks: List<Mark>, sourceToCanvas: Affine, x: Float, y: Float, tolerancePx: Float): Long?
}
