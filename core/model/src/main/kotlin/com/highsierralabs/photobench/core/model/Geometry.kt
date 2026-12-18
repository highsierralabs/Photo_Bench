package com.highsierralabs.photobench.core.model

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Crop, rotate, flip and straighten as one value (D-02). The conventions, stated once (this file wins over any plan):
 *
 * - Every space is y-down pixels, origin top left. **A positive angle turns the picture clockwise as seen on screen**
 *   (in y-down coordinates the matrix [[cos, -sin], [sin, cos]]).
 * - **Source px:** the stored picture after EXIF orientation, size W x H ([SourceRef.size]).
 * - **Flip, then quarter turns** (one horizontal-flip flag covers all eight orientations): (1) flip, if set:
 *   (x, y) -> (W - x, y); (2) k = [quarterTurns] clockwise turns into the **turned frame**, size W' x H' (H x W when k is
 *   odd): k=1: (x, y) -> (H - y, x); k=2: (x, y) -> (W - x, H - y); k=3: (x, y) -> (y, W - x). This map is
 *   [sourceToOriented]. T01 calls the frame "oriented", T05 "turned": the same coordinates.
 * - **Straighten:** the picture turns by [angleDeg] about the turned frame's centre O = (W'/2, H'/2); the frame's
 *   coordinates stay put. sourceToTurned = sourceToOriented then rotateDegrees(angleDeg, W'/2, H'/2). The straightened
 *   picture is [0, W'] x [0, H'] turned about O; its corners may leave the frame.
 * - **Crop:** an upright (screen-aligned) rectangle in turned-frame px. Keeping it inside the straightened picture is
 *   T01's job, not an invariant of this type. sourceToOutput = sourceToTurned then translate(-crop.left, -crop.top).
 * - **Scale** lives in [EditDoc] (scaleX, scaleY), after sourceToOutput: [EditDoc.sourceToOutput] scales the crop
 *   onto the rounded output size exactly (ED-7), so this file's sourceToOutput and [outputSize] may differ by the
 *   rounding of a fractional crop side.
 * - **User operations** are T01's: a rotate carries the crop; a user flip changes [flip] and [quarterTurns] by T01 §2.1's
 *   identities and **negates [angleDeg]**; [cropAuto] says whether the crop is the automatic one (D-18).
 */
data class Geometry(
    /** 0..3 clockwise quarter turns. */
    val quarterTurns: Int,
    /** Horizontal, in source px, applied before the turns. */
    val flip: Boolean,
    /** Finite, |angleDeg| <= [Limits.STRAIGHTEN_MAX_DEG]. */
    val angleDeg: Double,
    /** Turned-frame px; finite and non-empty. */
    val crop: RectD,
    /** The automatic crop of ED-4 until the user drags it. */
    val cropAuto: Boolean = true,
) {
    init {
        require(quarterTurns in 0..3) { "quarterTurns must be 0..3, got $quarterTurns" }
        require(angleDeg.isFinite() && abs(angleDeg) <= Limits.STRAIGHTEN_MAX_DEG) { "angleDeg must be finite and within +-${Limits.STRAIGHTEN_MAX_DEG}, got $angleDeg" }
        require(crop.left.isFinite() && crop.top.isFinite() && crop.right.isFinite() && crop.bottom.isFinite()) { "crop must be finite" }
        require(!crop.isEmpty) { "crop must be non-empty, got $crop" }
    }

    fun turnedFrameSize(source: IntSize): IntSize = if (quarterTurns % 2 == 1) source.swapped() else source

    /** Flip, then turns. */
    fun sourceToOriented(source: IntSize): Affine {
        val w = source.width.toDouble()
        val h = source.height.toDouble()
        val flipped = if (flip) Affine.mirrorX(w) else Affine.IDENTITY
        val turn = when (quarterTurns) {
            0 -> Affine.IDENTITY
            1 -> Affine(0.0, -1.0, h, 1.0, 0.0, 0.0)
            2 -> Affine(-1.0, 0.0, w, 0.0, -1.0, h)
            else -> Affine(0.0, 1.0, 0.0, -1.0, 0.0, w)
        }
        return flipped then turn
    }

    /** Flip, turns, straighten. */
    fun sourceToTurned(source: IntSize): Affine {
        val f = turnedFrameSize(source)
        val oriented = sourceToOriented(source)
        if (angleDeg == 0.0) return oriented
        return oriented then Affine.rotateDegrees(angleDeg, f.width / 2.0, f.height / 2.0)
    }

    /** Flip, turns, straighten, then minus the crop's top left. */
    fun sourceToOutput(source: IntSize): Affine = sourceToTurned(source) then Affine.translate(-crop.left, -crop.top)

    /** IntSize(max(1, round(crop.width)), max(1, round(crop.height))); T01 snaps committed crops to whole pixels. */
    fun outputSize(source: IntSize): IntSize =
        IntSize(max(1, crop.width.roundToInt()), max(1, crop.height.roundToInt()))

    /** No turn, no flip, 0 degrees and the crop is the whole turned frame (cropAuto is not looked at). */
    fun isIdentity(source: IntSize): Boolean =
        quarterTurns == 0 && !flip && angleDeg == 0.0 && crop == RectD.of(source)

    companion object {
        /** No turn, no flip, 0 degrees, the whole turned frame, cropAuto. The source must not be empty. */
        fun identity(source: IntSize): Geometry = Geometry(0, false, 0.0, RectD.of(source), true)
    }
}
