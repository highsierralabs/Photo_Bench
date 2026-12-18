package com.highsierralabs.photobench.core.model

import kotlin.math.abs

/** How a text mark stands off the picture. */
enum class Backing { NONE, OUTLINE, BOX }

/**
 * A mark is drawn in **mark-local units** and placed by [affine], which maps them to source px (D-03). Stroke width, text
 * size and points are mark-local, so the canvas matrix scales them on screen and in the export. T06 §2 defines the
 * placement. [affine] must be invertible and may contain rotation and reflection (a later flip mirrors a mark as if
 * painted in, D-03). Value equality.
 */
sealed interface Mark {
    val id: Long
    val affine: Affine
    /** ARGB. */
    val colour: Int
    /** > 0, mark-local. Text: unused (1.0). */
    val strokeWidth: Double

    data class Line(
        override val id: Long, override val affine: Affine, override val colour: Int,
        override val strokeWidth: Double, val start: Vec2, val end: Vec2,
    ) : Mark {
        init { checkMark(affine, strokeWidth) }
    }

    /** Head at end. */
    data class Arrow(
        override val id: Long, override val affine: Affine, override val colour: Int,
        override val strokeWidth: Double, val start: Vec2, val end: Vec2,
    ) : Mark {
        init { checkMark(affine, strokeWidth) }
    }

    /** Two or more points. */
    data class Freehand(
        override val id: Long, override val affine: Affine, override val colour: Int,
        override val strokeWidth: Double, val points: List<Vec2>,
    ) : Mark {
        init {
            checkMark(affine, strokeWidth)
            require(points.size >= 2) { "a freehand mark needs two or more points" }
        }
    }

    /** A block centred on the local origin; content may hold '\n'. size > 0, mark-local. */
    data class Text(
        override val id: Long, override val affine: Affine, override val colour: Int,
        override val strokeWidth: Double, val content: String, val size: Double, val backing: Backing,
    ) : Mark {
        init {
            checkMark(affine, strokeWidth)
            require(size.isFinite() && size > 0.0) { "text size must be finite and > 0" }
        }
    }

    /**
     * (v1.1, ED-8) A circle centred on the local origin, [radius] mark-local units across from it. The ring is drawn on the
     * circle of [radius] with [strokeWidth], so its outer edge is at radius + strokeWidth / 2. [filled]: the whole disc out
     * to that outer edge in [colour] (Paint.Style.FILL_AND_STROKE), so turning fill on or off keeps the circle's size.
     * Resizing changes [radius], never [affine], so the stroke keeps its width. radius finite and > 0.
     */
    data class Circle(
        override val id: Long, override val affine: Affine, override val colour: Int,
        override val strokeWidth: Double, val radius: Double, val filled: Boolean,
    ) : Mark {
        init {
            checkMark(affine, strokeWidth)
            require(radius.isFinite() && radius > 0.0) { "a circle's radius must be finite and > 0" }
        }
    }
}

private fun checkMark(affine: Affine, strokeWidth: Double) {
    require(strokeWidth.isFinite() && strokeWidth > 0.0) { "strokeWidth must be finite and > 0" }
    require(abs(affine.det) >= 1e-12) { "a mark's affine must be invertible" }
}
