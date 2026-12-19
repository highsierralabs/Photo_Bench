package com.highsierralabs.photobench.ui.common

import androidx.compose.ui.geometry.Offset
import kotlin.math.sqrt

/** The parts of the loupe's drawing area that something covers (system bars, a cutout, a bar drawn over it), in px. */
data class LoupeInsets(val left: Float = 0f, val top: Float = 0f, val right: Float = 0f, val bottom: Float = 0f) {
    companion object {
        val Zero: LoupeInsets = LoupeInsets()
    }
}

/**
 * Where the crop magnifier sits (ED-11, `architecture.md` §12.1), pure. Every value in px of the area the loupe is drawn in
 * (the host's canvas: for a viewport, the viewport's own size).
 */
object LoupePlacement {
    private val DIAGONAL = 1.0f / sqrt(2.0f)

    /**
     * The loupe's centre for a finger at [finger] in an area of [width] x [height] with [insets], for a loupe [diameterPx]
     * across whose centre sits [offsetPx] from the finger:
     * - by default up and left of the finger, on the 45 degree diagonal;
     * - to the right of the finger instead when the loupe would pass the left inset;
     * - below the finger instead when it would pass the top inset;
     * - then always fully inside the area less its insets (clamped), and centred on an axis where it does not fit at all.
     * No allocation.
     */
    fun centre(width: Float, height: Float, finger: Offset, insets: LoupeInsets, diameterPx: Float, offsetPx: Float): Offset {
        val r = diameterPx / 2f
        val d = offsetPx * DIAGONAL
        val minX = insets.left + r
        val maxX = width - insets.right - r
        val minY = insets.top + r
        val maxY = height - insets.bottom - r
        var x = finger.x - d
        if (x < minX) x = finger.x + d
        var y = finger.y - d
        if (y < minY) y = finger.y + d
        x = if (minX <= maxX) x.coerceIn(minX, maxX) else (insets.left + width - insets.right) / 2f
        y = if (minY <= maxY) y.coerceIn(minY, maxY) else (insets.top + height - insets.bottom) / 2f
        return Offset(x, y)
    }
}
