package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.contracts.OutputPlan
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.SourceRef

/**
 * The export's own sizes (pure, any thread): `size` is what [Exporter] renders, `uncapped` what the document would give
 * without the pixel cap.
 *
 * For a [SourceRef.Join] whose layout was capped, `uncapped` is taken from the layout's own natural size, carried through
 * the document's geometry and scale the same way [EditDoc.outputPixelSize] carries the capped canvas: the turned frame's
 * output is scaled per axis by natural / canvas (sides swapped for an odd number of quarter turns). The cap does not scale a
 * join's gap and border (they are output px), so natural / canvas is not 1 / layout.scale; dividing by the scale gave a
 * size the join screen never showed (T04 F-1). A join with no geometry and scale 1 plans exactly `layout.natural` and
 * `layout.canvas`.
 */
internal object OutputPlans {
    fun of(doc: EditDoc): OutputPlan {
        val base = doc.outputPixelSize()
        val size = Limits.capToPixels(base)
        val src = doc.source
        if (src is SourceRef.Join && src.layout.capped) {
            val canvas = src.layout.canvas
            val natural = src.layout.natural
            val uncapped = if (doc.geometry.isIdentity(doc.sourceSize) && doc.scaleX == 1.0 && doc.scaleY == 1.0) {
                natural
            } else {
                var rx = natural.width.toDouble() / canvas.width
                var ry = natural.height.toDouble() / canvas.height
                if (doc.geometry.quarterTurns % 2 != 0) {
                    val t = rx
                    rx = ry
                    ry = t
                }
                EditDoc.outputPixelSize(doc.geometry.outputSize(doc.sourceSize), doc.scaleX * rx, doc.scaleY * ry)
            }
            return OutputPlan(size, uncapped, true)
        }
        return OutputPlan(size, base, size != base)
    }
}
