package com.highsierralabs.photobench.feature.editor

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ED-3 (1 of 3, with T04's ExportGeometryTest): through the geometry tool's buttons on a 1200 x 800 card, right once, twice,
 * three times, left once, flip horizontal, flip vertical, each from the start (undo between): each export has the corner
 * colours where they belong and its sides swapped after an odd number of turns. Planted fault: rotate left and rotate right
 * call the same direction.
 */
@RunWith(AndroidJUnit4::class)
class TurnsAndFlipsExportTest {
    private val r = TestPictures.RED
    private val g = TestPictures.GREEN
    private val b = TestPictures.BLUE
    private val y = TestPictures.YELLOW

    /** Expected corner colours: top left, top right, bottom right, bottom left. */
    private data class Case(val name: String, val taps: List<String>, val corners: List<Int>, val swapped: Boolean)

    @Test
    fun cornersLandWhereTheyBelong() {
        val cases = listOf(
            Case("right x1", listOf("pb.geometry.rotateRight"), listOf(y, r, g, b), true),
            Case("right x2", List(2) { "pb.geometry.rotateRight" }, listOf(b, y, r, g), false),
            Case("right x3", List(3) { "pb.geometry.rotateRight" }, listOf(g, b, y, r), true),
            Case("left x1", listOf("pb.geometry.rotateLeft"), listOf(g, b, y, r), true),
            Case("flip horizontal", listOf("pb.geometry.flipH"), listOf(g, r, y, b), false),
            Case("flip vertical", listOf("pb.geometry.flipV"), listOf(y, b, g, r), false),
        )
        EditorRig("pb.tool" to "geometry", "pb.size" to "1200x800").use { rig ->
            val start = rig.committed()
            for (c in cases) {
                for (t in c.taps) rig.click(t)
                assertEquals("${c.name}: not one entry a tap", 1 + c.taps.size, rig.historySize())
                val e = rig.export(rig.committed())
                try {
                    val got = corners(e)
                    TestReport.line("T05 turns ${c.name}: ${e.width}x${e.height} corners=${got.joinToString { Integer.toHexString(it) }}")
                    assertEquals("${c.name}: size", if (c.swapped) 800 to 1200 else 1200 to 800, e.width to e.height)
                    for ((i, want) in c.corners.withIndex()) {
                        assertTrue("${c.name}: corner $i is ${Integer.toHexString(got[i])}, not ${Integer.toHexString(want)}", PixelProbe.matches(got[i], want, 12))
                    }
                } finally {
                    e.recycle()
                }
                repeat(c.taps.size) { rig.click(EditorTags.UNDO) }
                assertEquals("${c.name}: undo did not return to the start", start, rig.committed())
            }
        }
    }

    private fun corners(e: Bitmap): List<Int> {
        val k = 6
        return listOf(
            PixelProbe.colourAt(e, k, k), PixelProbe.colourAt(e, e.width - 1 - k, k),
            PixelProbe.colourAt(e, e.width - 1 - k, e.height - 1 - k), PixelProbe.colourAt(e, k, e.height - 1 - k),
        )
    }
}
