package com.highsierralabs.photobench.feature.markup

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ED-5 (3 of 3): the export shows exactly what was placed and stops showing what was deleted. A document with one mark of
 * each kind under a crop, a quarter turn and +7 degrees; the PNG export has each colour at its mark's position mapped
 * through the full output matrix. The text and the freehand are deleted through the UI; the next export lacks those two
 * colours and keeps the other two. Planted fault: the painter skips text on a canvas that is not hardware-accelerated.
 */
@RunWith(AndroidJUnit4::class)
class MarkupExportTest {
    /** A point on each mark's paint, local units: inside the text's first line, on the shaft, on the line, the loop's start. */
    private fun probePoint(m: Mark): Vec2 = when (m) {
        is Mark.Text -> Vec2(0.0, -0.6 * m.size)
        is Mark.Arrow -> (m.start + m.end) * 0.4
        is Mark.Line -> (m.start + m.end) * 0.5
        is Mark.Freehand -> m.points[0]
        // (ED-8) An outline circle on its ring, a filled one at its centre (no ring paint there when outline only).
        is Mark.Circle -> if (m.filled) Vec2.ZERO else Vec2(m.radius, 0.0)
    }

    /** Pixels of the mark's colour within r of its probe point in the export. */
    private fun countAt(out: Bitmap, doc: EditDoc, m: Mark, r: Double): Int {
        val p = (m.affine then doc.sourceToOutput()).mapPoint(probePoint(m))
        return PixelProbe.countOf(out, m.colour, Dev.TOL, Dev.rectAround(p, r))
    }

    @Test
    fun exportShowsMarksUntilDeleted() {
        Dev.launch("pb.geometry" to "rotated", "pb.marks" to "sample", "pb.size" to "2000x1500").use { sc ->
            val state = MarkupHostProbe.state!!
            val doc = Dev.onMain(sc) { it.session.committed }
            val (text, arrow, line, free) = doc.marks
            // (ED-8) The sample's two circles: a cyan outline and a yellow filled one.
            val ring = doc.marks[4] as Mark.Circle
            val disc = doc.marks[5] as Mark.Circle
            assertTrue("the sample has one outline and one filled circle", !ring.filled && disc.filled)
            val r = 0.03 * doc.outputPixelSize().width
            val first = Dev.export(state, doc)
            for (m in doc.marks) {
                val n = countAt(first, doc, m, r)
                TestReport.line("T06 export ${m.javaClass.simpleName}: $n px of its colour at its place")
                assertTrue("${m.javaClass.simpleName} is not in the export at its place ($n px)", n > 20)
            }
            first.recycle()

            // Delete the text and the freehand through the UI.
            var h = Dev.history(sc)
            for (m in listOf(text, free)) {
                val at = Dev.markOnWindow(sc, m, if (m is Mark.Text) Vec2.ZERO else probePoint(m))
                Dev.tapAt(at)
                assertEquals("the tap did not select the ${m.javaClass.simpleName}", m.id, Dev.onMain(sc) { MarkupProbe.session!!.interaction.state.selectedId })
                Dev.tapTag(MarkupTags.DELETE)
                assertEquals("a delete is one entry", h + 1, Dev.history(sc))
                h++
            }
            val after = Dev.onMain(sc) { it.session.committed }
            assertEquals(listOf(arrow.id, line.id, ring.id, disc.id), after.marks.map { it.id })
            val second = Dev.export(state, after)
            val red = PixelProbe.countOf(second, text.colour, Dev.TOL)
            val magenta = PixelProbe.countOf(second, free.colour, Dev.TOL)
            val green = countAt(second, after, arrow, r)
            val blue = countAt(second, after, line, r)
            val cyan = countAt(second, after, ring, r)
            val yellow = countAt(second, after, disc, r)
            // The outline circle's inside stays the picture: no cyan at its centre.
            val ringCentre = (ring.affine then after.sourceToOutput()).mapPoint(Vec2.ZERO)
            val cyanInside = PixelProbe.countOf(second, ring.colour, Dev.TOL, Dev.rectAround(ringCentre, r))
            TestReport.line("T06 export after deleting: red $red, magenta $magenta, green $green, blue $blue, cyan $cyan (inside $cyanInside), yellow $yellow")
            second.recycle()
            assertEquals("the deleted text is still in the export", 0, red)
            assertEquals("the deleted freehand is still in the export", 0, magenta)
            assertTrue("the arrow is gone from the export", green > 20)
            assertTrue("the line is gone from the export", blue > 20)
            assertTrue("the outline circle is gone from the export", cyan > 20)
            assertEquals("the outline circle is filled in the export", 0, cyanInside)
            assertTrue("the filled circle is gone from the export", yellow > 20)
        }
    }
}
