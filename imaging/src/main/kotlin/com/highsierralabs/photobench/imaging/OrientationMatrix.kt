package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.IntSize

/**
 * EXIF orientation as an [Affine] (pure). The stored pixels of size sw x sh, turned by orientation n (1..8), show the picture
 * upright; [storedToUpright] maps stored px to upright px, the space every SourceRef works in (T00 §4.2.3).
 */
object OrientationMatrix {
    /** Undefined (0), out of range or unreadable values count as 1. */
    fun normalize(value: Int?): Int = if (value != null && value in 1..8) value else 1

    /** 5 to 8 swap the sides. */
    fun uprightSize(orientation: Int, stored: IntSize): IntSize = if (normalize(orientation) >= 5) stored.swapped() else stored

    /** The stored size an upright size came from. */
    fun storedSize(orientation: Int, upright: IntSize): IntSize = if (normalize(orientation) >= 5) upright.swapped() else upright

    fun storedToUpright(orientation: Int, stored: IntSize): Affine {
        val sw = stored.width.toDouble()
        val sh = stored.height.toDouble()
        return when (normalize(orientation)) {
            1 -> Affine.IDENTITY
            2 -> Affine(-1.0, 0.0, sw, 0.0, 1.0, 0.0) // mirror horizontal
            3 -> Affine(-1.0, 0.0, sw, 0.0, -1.0, sh) // 180
            4 -> Affine(1.0, 0.0, 0.0, 0.0, -1.0, sh) // mirror vertical
            5 -> Affine(0.0, 1.0, 0.0, 1.0, 0.0, 0.0) // transpose: (x, y) -> (y, x)
            6 -> Affine(0.0, -1.0, sh, 1.0, 0.0, 0.0) // 90 clockwise: (x, y) -> (sh - y, x)
            7 -> Affine(0.0, -1.0, sh, -1.0, 0.0, sw) // transverse: (x, y) -> (sh - y, sw - x)
            else -> Affine(0.0, 1.0, 0.0, -1.0, 0.0, sw) // 8, 270 clockwise: (x, y) -> (y, sw - x)
        }
    }

    fun uprightToStored(orientation: Int, stored: IntSize): Affine = storedToUpright(orientation, stored).inverse()!!
}
