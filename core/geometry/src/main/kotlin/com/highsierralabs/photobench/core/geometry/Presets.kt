package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.IntSize

/** The parts of a crop box a finger can hold: four corners, four edges, or the whole box. */
enum class CropHandle {
    TOP_LEFT, TOP, TOP_RIGHT, RIGHT, BOTTOM_RIGHT, BOTTOM, BOTTOM_LEFT, LEFT, MOVE;

    /** -1 when the handle moves the left edge, +1 the right edge, 0 neither (TOP, BOTTOM, MOVE). */
    internal val sx: Int
        get() = when (this) {
            TOP_LEFT, LEFT, BOTTOM_LEFT -> -1
            TOP_RIGHT, RIGHT, BOTTOM_RIGHT -> 1
            else -> 0
        }

    /** -1 when the handle moves the top edge, +1 the bottom edge, 0 neither (LEFT, RIGHT, MOVE). */
    internal val sy: Int
        get() = when (this) {
            TOP_LEFT, TOP, TOP_RIGHT -> -1
            BOTTOM_LEFT, BOTTOM, BOTTOM_RIGHT -> 1
            else -> 0
        }
}

/** ED-2's aspect presets. `R4_3` is 4 wide by 3 tall. */
enum class AspectPreset {
    FREE, ORIGINAL, R1_1, R4_3, R3_4, R3_2, R2_3, R16_9, R9_16;

    /** Width over height: null for [FREE]; W'/H' of the turned frame for [ORIGINAL] (1 when that frame is empty). */
    fun ratio(oriented: IntSize): Double? = when (this) {
        FREE -> null
        ORIGINAL -> if (oriented.isEmpty) 1.0 else oriented.width.toDouble() / oriented.height.toDouble()
        R1_1 -> 1.0
        R4_3 -> 4.0 / 3.0
        R3_4 -> 3.0 / 4.0
        R3_2 -> 3.0 / 2.0
        R2_3 -> 2.0 / 3.0
        R16_9 -> 16.0 / 9.0
        R9_16 -> 9.0 / 16.0
    }

    /** The preset after a quarter turn: 4:3 <-> 3:4, 3:2 <-> 2:3, 16:9 <-> 9:16; the others are their own. */
    fun turned(): AspectPreset = when (this) {
        R4_3 -> R3_4
        R3_4 -> R4_3
        R3_2 -> R2_3
        R2_3 -> R3_2
        R16_9 -> R9_16
        R9_16 -> R16_9
        else -> this
    }
}
