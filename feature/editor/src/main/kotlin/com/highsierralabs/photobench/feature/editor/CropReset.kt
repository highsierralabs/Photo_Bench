package com.highsierralabs.photobench.feature.editor

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.Vec2

/**
 * The geometry tool's "Reset crop" (pure): the crop, quarter turns, flip and angle back to `Geometry.identity`, one document.
 *
 * Marks (R1 of the v1.1 fixes, stranger report 2 item 1.3). Every mark keeps its place on the picture: the source point of its
 * local origin does not move. A text mark also comes back upright and unmirrored in the reset frame, at its own size, which is
 * how markup placed it (upright on screen, `SizeConversion.placement`); without this a text typed on a turned and flipped
 * picture came back sideways and mirrored. Lines, arrows, freehand strokes and circles are left as they are: they behave as
 * paint on the picture (D-25), so an arrow still points at what it pointed at. Undo takes the whole step back.
 */
object CropReset {
    fun of(doc: EditDoc): EditDoc {
        val src = doc.sourceSize
        val reset = Geometry.identity(src)
        // Taking an odd number of quarter turns back is a quarter turn for the two factors too (GeometrySession.turn, R5).
        val odd = doc.geometry.quarterTurns % 2 == 1
        val frame = reset.sourceToTurned(src)
        return doc.copy(
            geometry = reset,
            scaleX = if (odd) doc.scaleY else doc.scaleX,
            scaleY = if (odd) doc.scaleX else doc.scaleY,
            marks = doc.marks.map { if (it is Mark.Text) upright(it, frame) else it },
        )
    }

    /**
     * The text at the same source point and size, its local axes those of [sourceToFrame]'s frame (no turn, no mirror there).
     * Unchanged when the frame map is not invertible.
     */
    fun upright(m: Mark.Text, sourceToFrame: Affine): Mark.Text {
        val inv = sourceToFrame.inverse() ?: return m
        val k = m.affine.meanScale / inv.meanScale
        val o = m.affine.mapPoint(Vec2.ZERO)
        return m.copy(affine = Affine(inv.sx * k, inv.kx * k, o.x, inv.ky * k, inv.sy * k, o.y))
    }
}
