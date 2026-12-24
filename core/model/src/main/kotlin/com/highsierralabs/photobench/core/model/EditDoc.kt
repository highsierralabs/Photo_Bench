package com.highsierralabs.photobench.core.model

import kotlin.math.max
import kotlin.math.roundToInt

/** One picture's edit: a description applied to the original (D-01). Immutable; undo is a stack of these. */
data class EditDoc(
    val source: SourceRef,
    val geometry: Geometry,
    /** > 0, output px per geometry-output px. */
    val scaleX: Double = 1.0,
    /** Equal to scaleX while the aspect is locked. */
    val scaleY: Double = 1.0,
    /** Drawing order: later on top. */
    val marks: List<Mark> = emptyList(),
    /**
     * (v1.6) The blur tool's areas, in the order made, each id once. Drawn between the picture and the marks, in
     * [CoverGeometry.paintOrder] (D-43), not simply in this order.
     */
    val covers: List<Cover> = emptyList(),
) {
    init {
        require(scaleX.isFinite() && scaleX > 0.0) { "scaleX must be finite and > 0, got $scaleX" }
        require(scaleY.isFinite() && scaleY > 0.0) { "scaleY must be finite and > 0, got $scaleY" }
    }

    val sourceSize: IntSize get() = source.size

    /** The one formula for the shown and the saved size, before the pixel cap. */
    fun outputPixelSize(): IntSize = outputPixelSize(geometry.outputSize(sourceSize), scaleX, scaleY)

    /**
     * Source px to output px: geometry.sourceToOutput(sourceSize), which puts the crop at 0,0 .. crop.width x
     * crop.height, then scale(out.width / crop.width, out.height / crop.height) with out = [outputPixelSize]. The crop
     * lands exactly on the output rectangle 0,0 .. out, however [outputPixelSize] (and [Geometry.outputSize]) rounded,
     * so the last row and column are painted whole (ED-7). With whole-pixel crop sides this is scale(scaleX, scaleY)
     * whenever base * scale is whole, and exactly scale(1, 1) when both factors are 1. Every painter, export and
     * hit-test goes through this one map (D-01).
     */
    fun sourceToOutput(): Affine {
        val out = outputPixelSize()
        val crop = geometry.crop
        return geometry.sourceToOutput(sourceSize) then Affine.scale(out.width / crop.width, out.height / crop.height)
    }

    /** geometry.isIdentity, scales 1, no marks, no areas. */
    val isUnedited: Boolean
        get() = geometry.isIdentity(sourceSize) && scaleX == 1.0 && scaleY == 1.0 && marks.isEmpty() && covers.isEmpty()

    /** 1 + the largest id, 1 when there is no mark. */
    fun nextMarkId(): Long = (marks.maxOfOrNull { it.id } ?: 0L) + 1L

    /** 1 + the largest area id, 1 when there is no area. Marks have their own series. */
    fun nextCoverId(): Long = (covers.maxOfOrNull { it.id } ?: 0L) + 1L

    companion object {
        /** IntSize(max(1, round(base.width * scaleX)), max(1, round(base.height * scaleY))). For T01's resize arithmetic. */
        fun outputPixelSize(base: IntSize, scaleX: Double, scaleY: Double): IntSize =
            IntSize(max(1, (base.width * scaleX).roundToInt()), max(1, (base.height * scaleY).roundToInt()))

        /** Geometry.identity(source.size), scales 1, no marks, no areas. */
        fun unedited(source: SourceRef): EditDoc = EditDoc(source, Geometry.identity(source.size))
    }
}

/** What an edit is applied to: a stored file, or a join (D-04). */
sealed interface SourceRef {
    /** Upright source px. */
    val size: IntSize

    data class File(
        /**
         * '/'-separated path of the copy relative to SessionStore.root, e.g. "s-20261217-0001/src-01.jpg". Imaging
         * resolves it there; no other module builds paths from it.
         */
        val key: String,
        val format: PictureFormat,
        /** Upright (orientation applied). */
        override val size: IntSize,
        /** EXIF 1..8, 1 when absent. */
        val orientation: Int,
        /** As the sender gave it; null when unknown. */
        val displayName: String?,
        /** As sniffed, e.g. "image/jpeg". */
        val mimeType: String,
    ) : SourceRef {
        init {
            require(orientation in 1..8) { "orientation must be 1..8, got $orientation" }
        }
    }

    /** A join as a picture (D-04). layout is core/join's capped layout of doc, computed by whoever makes the ref (the app, from T07's doc). */
    data class Join(val doc: JoinDoc, val layout: JoinLayout) : SourceRef {
        /** layout.canvas. */
        override val size: IntSize get() = layout.canvas
    }
}
