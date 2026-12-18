package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.core.model.CellPlacement
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Trim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** T04 F-1: the save sheet's sizes come from the layout itself, so they agree with the join screen's. */
class OutputPlansTest {
    private fun file(n: Int) = SourceRef.File("s-1/src-0$n.jpg", PictureFormat.JPEG, IntSize(12000, 9000), 1, "p$n.jpg", "image/jpeg")

    /**
     * A row of two 12,000 x 9,000 pictures, the first trimmed by 500 px on its right, gap 96 with a border, capped at
     * content scale 0.53. The gap and border stay 96 px after the cap, so natural / canvas is not 1 / scale.
     * Natural: (11,500 + 12,000 + 3 x 96) x (9,000 + 2 x 96) = 23,788 x 9,192.
     * Canvas: (round(23,500 x 0.53) + 288) x (round(9,000 x 0.53) + 192) = 12,743 x 4,962 (63.2 MP).
     */
    private val join: SourceRef.Join = run {
        val doc = JoinDoc(
            cells = listOf(JoinCell("c1", file(1), trim = Trim(right = 500)), JoinCell("c2", file(2))),
            grid = JoinGrid(1, 2),
            gap = 96,
            border = true,
        )
        val layout = JoinLayout(
            canvas = IntSize(12743, 4962),
            natural = IntSize(23788, 9192),
            scale = 0.53,
            capped = true,
            cells = listOf(
                CellPlacement(0, "c1", IntRect(96, 96, 6191, 4866), IntRect(96, 96, 6191, 4866), RectD(0.0, 0.0, 11500.0, 9000.0)),
                CellPlacement(1, "c2", IntRect(6287, 96, 12647, 4866), IntRect(6287, 96, 12647, 4866), RectD(0.0, 0.0, 12000.0, 9000.0)),
            ),
            emptySlots = emptyList(),
        )
        SourceRef.Join(doc, layout)
    }

    @Test
    fun uneditedCappedJoinPlansTheLayoutsOwnSizes() {
        val p = OutputPlans.of(EditDoc.unedited(join))
        assertEquals("the save sheet's 'from' size is the layout's natural size", join.layout.natural, p.uncapped)
        assertEquals("the saved size is the layout's canvas", join.layout.canvas, p.size)
        assertTrue(p.capped)
    }

    @Test
    fun editedCappedJoinCarriesNaturalThroughGeometryAndScale() {
        // A quarter turn (the turned frame is 4,962 x 12,743), cropped to its top half, then scaled by a half.
        val g = Geometry(1, false, 0.0, RectD(0.0, 0.0, 4962.0, 6371.5), cropAuto = false)
        val doc = EditDoc(join, g, scaleX = 0.5, scaleY = 0.5)
        val p = OutputPlans.of(doc)
        assertEquals(doc.outputPixelSize(), p.size)
        // Per axis in the turned frame: width by natural.height / canvas.height, height by natural.width / canvas.width.
        assertEquals(IntSize(Math.round(4962 * 0.5 * 9192.0 / 4962).toInt(), Math.round(6371.5 * 0.5 * 23788.0 / 12743).toInt()), p.uncapped)
        assertTrue(p.capped)
    }

    @Test
    fun uncappedJoinAndSingleFileAreTheirOwnSize() {
        val open = SourceRef.Join(join.doc, join.layout.copy(natural = join.layout.canvas, scale = 1.0, capped = false))
        val pj = OutputPlans.of(EditDoc.unedited(open))
        assertEquals(open.layout.canvas, pj.size)
        assertEquals(open.layout.canvas, pj.uncapped)
        assertFalse(pj.capped)

        val small = SourceRef.File("s-1/src-03.jpg", PictureFormat.JPEG, IntSize(4000, 3000), 1, null, "image/jpeg")
        val pf = OutputPlans.of(EditDoc.unedited(small))
        assertEquals(IntSize(4000, 3000), pf.size)
        assertEquals(IntSize(4000, 3000), pf.uncapped)
        assertFalse(pf.capped)
        // A single 108 MP file is capped by Limits.capToPixels, as before.
        val pb = OutputPlans.of(EditDoc.unedited(file(1)))
        assertTrue(pb.capped)
        assertEquals(IntSize(12000, 9000), pb.uncapped)
    }
}
