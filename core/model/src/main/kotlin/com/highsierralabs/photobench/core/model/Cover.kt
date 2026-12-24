package com.highsierralabs.photobench.core.model

import kotlin.math.abs

/** The shape of an area of the blur tool (BL-2, BL-3). Persisted by name: never rename one. */
enum class CoverKind {
    /** The outline a finger drew, closed with a straight line ([Cover.outline]). */
    FREEHAND,
    CIRCLE,

    /** An ellipse, its long side along local x. */
    OVAL,
    SQUARE,

    /** A rectangle with sharp corners, its long side along local x. */
    BAR,

    /** Five points, the first straight up (local -y) at angle 0; inner radius [Limits.COVER_STAR_INNER_RADIUS] of the outer. */
    STAR,
}

/**
 * What an area does to the picture under it (BL-5). Value equality. [CoverGeometry.scale] turns a strength into picture
 * pixels; nobody else does.
 */
sealed interface CoverEffect {
    /**
     * The effects with a strength: [strength] is a whole number from [Limits.COVER_STRENGTH_MIN] (1, still a visible
     * change) to [Limits.COVER_STRENGTH_MAX] (100); anything else is an IllegalArgumentException. They are painted under
     * every [Solid] ([CoverGeometry.paintOrder]).
     */
    sealed interface Graded : CoverEffect {
        val strength: Int
    }

    /** Gaussian blur. */
    data class Gaussian(override val strength: Int) : Graded {
        init { checkStrength(strength) }
    }

    /** Square blocks of one colour each, lined up with the area's own frame. */
    data class Pixelate(override val strength: Int) : Graded {
        init { checkStrength(strength) }
    }

    /** Frosted glass: small cells, each showing the picture a fixed pseudo-random step away. */
    data class Frosted(override val strength: Int) : Graded {
        init { checkStrength(strength) }
    }

    /** One flat colour, ARGB. Its alpha must be 255: a Solid is never see-through (BL-7, A3). */
    data class Solid(val colour: Int) : CoverEffect {
        init { require(Argb.alpha(colour) == 255) { "a solid area's colour must be opaque" } }
    }
}

/**
 * An area of the blur tool (v1.6, BL-2 to BL-7): a shape placed on the picture and what it does there. [EditDoc.covers]
 * holds them in the order made. A value like every other part of the document: moving, sizing, turning or restyling one
 * is a `copy` with the same [id].
 *
 * **Frames.** Everything is in upright **source px** (y down), like a mark's affine target, so a later crop, turn, flip,
 * straighten or resize carries the area with the picture (D-03).
 * - The *unit frame*: the box -1..1 on both axes, y down. [outline] is in it.
 * - The *local frame*: the unit frame scaled by ([halfWidth], [halfHeight]); 1 local unit is 1 source px, the origin is
 *   the area's centre.
 * - Source: the local frame turned by [angle] about its origin, then moved to [centre].
 *
 * [CoverGeometry] has the maps and the one outline.
 *
 * **Required** (IllegalArgumentException otherwise):
 * - [centre] finite. It may lie off the picture (the tool, not the model, keeps an area reachable).
 * - [halfWidth], [halfHeight] finite and > 0, in source px. CIRCLE, SQUARE and STAR: exactly equal. OVAL and BAR:
 *   halfWidth >= halfHeight. FREEHAND: free.
 * - [angle] in (-180, 180], degrees, clockwise for > 0 on the upright source (as [Affine.rotateDegrees]). On a picture
 *   that is flipped, a clockwise turn on the screen is therefore a negative change here. [CoverGeometry.wrapDegrees]
 *   brings any angle into the range.
 * - [outline] empty, except for FREEHAND: three or more points in the unit frame, each coordinate in -1..1 (1e-6 spare for
 *   rounding), in the order drawn, the first not repeated at the end. Make one with [CoverGeometry.freehand].
 *
 * [halfWidth] and [halfHeight] are half the box of CIRCLE, OVAL, SQUARE, BAR and FREEHAND; for STAR they are its outer
 * radius (a star does not touch all four sides of that box).
 *
 * Equality is a data class's: it tells -0.0 from +0.0, so add 0.0 to a computed value that may be a negated zero.
 */
data class Cover(
    /** Unique in [EditDoc.covers] ([EditDoc.nextCoverId]); mark ids are a separate series. */
    val id: Long,
    val kind: CoverKind,
    val centre: Vec2,
    val halfWidth: Double,
    val halfHeight: Double,
    val angle: Double,
    val outline: List<Vec2>,
    val effect: CoverEffect,
) {
    init {
        require(centre.x.isFinite() && centre.y.isFinite()) { "an area's centre must be finite" }
        require(halfWidth.isFinite() && halfWidth > 0.0 && halfHeight.isFinite() && halfHeight > 0.0) {
            "an area's half-extents must be finite and > 0, got $halfWidth x $halfHeight"
        }
        require(angle > -180.0 && angle <= 180.0) { "an area's angle must be in (-180, 180], got $angle" }
        when (kind) {
            CoverKind.CIRCLE, CoverKind.SQUARE, CoverKind.STAR ->
                require(halfWidth == halfHeight) { "a $kind needs equal half-extents, got $halfWidth x $halfHeight" }
            CoverKind.OVAL, CoverKind.BAR ->
                require(halfWidth >= halfHeight) { "a $kind needs halfWidth >= halfHeight, got $halfWidth x $halfHeight" }
            CoverKind.FREEHAND -> Unit
        }
        if (kind == CoverKind.FREEHAND) {
            require(outline.size >= 3) { "a freehand area needs three or more points" }
            // Written so that a NaN fails.
            require(outline.all { abs(it.x) <= UNIT_EDGE && abs(it.y) <= UNIT_EDGE }) { "a freehand area's points must be in the unit frame" }
        } else {
            require(outline.isEmpty()) { "only a freehand area has outline points" }
        }
    }

    private companion object {
        const val UNIT_EDGE = 1.0 + 1e-6
    }
}

private fun checkStrength(strength: Int) {
    require(strength in Limits.COVER_STRENGTH_MIN..Limits.COVER_STRENGTH_MAX) { "a strength must be 1..100, got $strength" }
}
