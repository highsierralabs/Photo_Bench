package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.join.seams
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.1 fixes, R1 (stranger report 2, item 1.1): a column of three 1080x2000 screenshots on a phone in portrait showed no
 * handle at all, because a handle was hidden on an edge under 64 dp on screen and the column is about 57 dp wide there.
 */
class SmallPicturesTest {
    /** The phone emulator: 1080 px wide, density 2.625; the viewport about 1,060 px tall in portrait (shot-085: the canvas 168 x 940 px). */
    private val density = 2.625f

    private fun tall(n: Int, grid: JoinGrid): JoinDoc =
        JoinDoc((0 until n).map { i -> JoinCell("c${i + 1}", TestDocs.ref(i, 1080, 2000)) }, grid)

    /** The canvas fitted to a viewport of w x h px. */
    private fun fit(doc: JoinDoc, w: Double, h: Double): Affine {
        val c = layout(doc).canvas
        return Affine.scale(minOf(w / c.width, h / c.height))
    }

    @Test
    fun aColumnOfThreeShowsItsEndAndSeamHandlesOnAPhone() {
        val col = tall(3, JoinGrid(3, 1))
        val l = layout(col)
        val m = fit(col, 1080.0, 930.0)
        // Precondition: the pictures are narrower than the old 64 dp on screen.
        val w = m.mapRect(l.cells[0].dst.toRectD()).width / density
        assertTrue("the column is $w dp wide", w < 64.0)
        val hs = HandlePlacement.place(col, l, m, density, null)
        val ends = hs.filter { it.kind == HandleKind.END }.map { it.cell to it.edge }.toSet()
        assertEquals("the column's two ends", setOf(0 to Edge.TOP, 2 to Edge.BOTTOM), ends)
        assertEquals("both sides of both seams", 2 * seams(col, l).size, hs.count { it.kind == HandleKind.SEAM })
        // A selected picture shows all four crop handles, the top and bottom ones too.
        val sel = HandlePlacement.place(col, l, m, density, 1).filter { it.cell == 1 }
        assertEquals(Edge.values().toSet(), sel.filter { it.kind == HandleKind.CROP }.map { it.edge }.toSet())
        // Every handle lies inside its own picture, and nothing was left out for lack of room.
        for (h in hs) assertTrue("$h inside its picture", m.mapRect(l.cells[h.cell].dst.toRectD()).contains(h.centre.x, h.centre.y))
        assertEquals(0, HandlePlacement.dropped(col, l, m, density, null))
    }

    @Test
    fun inLandscapeToo() {
        // Landscape: the viewport about 1,300 x 860 px beside the tools; the column is then about 35 dp wide.
        val col = tall(3, JoinGrid(3, 1))
        val l = layout(col)
        val m = fit(col, 1300.0, 860.0)
        val hs = HandlePlacement.place(col, l, m, density, null)
        assertEquals(2, hs.count { it.kind == HandleKind.END })
        assertEquals(4, hs.count { it.kind == HandleKind.SEAM })
    }

    @Test
    fun aHandleWithNoRoomIsNeitherDrawnNorActiveAndTheScreenSaysSo() {
        // A 3x3 shown 150 px wide at density 2.625: cells about 19 dp, under the 24 dp a handle needs.
        val g = TestDocs.doc(9, JoinGrid(3, 3))
        val l = layout(g)
        val m = Affine.scale(150.0 / l.canvas.width)
        val hs = HandlePlacement.place(g, l, m, density, null)
        assertTrue("no room: $hs", hs.isEmpty())
        assertTrue(HandlePlacement.dropped(g, l, m, density, null) > 0)
        // Where the top end handle of the first picture would be, the hit test finds no handle.
        val d = m.mapRect(l.cells[0].dst.toRectD())
        assertNull(HandlePlacement.nearest(hs, Vec2(d.centerX, d.top + 3.0), 24.0 * density))
    }

    @Test
    fun pillsFollowTheirEdge() {
        assertEquals(HandlePlacement.PILL_MAX_DP, HandlePlacement.pillLengthDp(200.0), 1e-9)
        assertEquals(HandlePlacement.PILL_MIN_DP, HandlePlacement.pillLengthDp(24.0), 1e-9)
        val mid = HandlePlacement.pillLengthDp(57.0)
        assertTrue("$mid", mid > HandlePlacement.PILL_MIN_DP && mid < HandlePlacement.PILL_MAX_DP && mid + 8 <= 57.0)
    }
}
