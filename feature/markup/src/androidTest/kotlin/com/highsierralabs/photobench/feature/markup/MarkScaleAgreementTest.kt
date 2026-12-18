package com.highsierralabs.photobench.feature.markup

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.TestArgs
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * ED-7 (1 of 3, with T05's ScreenMatchesExportTest and T10's WysiwygTest): marks drawn at preview scale on the hardware
 * screen canvas and at full scale on the export's software canvas land in the same relative place, size and look.
 * A 4000 x 3000 neutral picture with a crop, a quarter turn and +7 degrees; a red boxed two-line text, a green arrow, a blue
 * line, a magenta freehand loop, placed through the document. The viewport at fit is cut to the picture; the PNG export is
 * reduced to the same size. For each colour: centroids within 1% of the picture's width, bounding-box edges within 1%, pixel
 * counts within 15%. Planted fault: strokes drawn with points mapped by hand and the unscaled width.
 */
@RunWith(AndroidJUnit4::class)
class MarkScaleAgreementTest {
    @Test
    fun previewAndFullScaleAgree() {
        Dev.launch("pb.geometry" to "rotated", "pb.marks" to "sample").use { sc ->
            val state = MarkupHostProbe.state!!
            val doc = Dev.onMain(sc) { it.session.committed }
            // The four of 1.0 and (ED-8) a cyan outline circle and a yellow filled one.
            assertEquals(6, doc.marks.size)
            val screen = Dev.picture(sc)
            val full = Dev.export(state, doc)
            assertEquals("export size", doc.outputPixelSize().width, full.width)
            val reduced = PixelProbe.reduceTo(full, screen.width, screen.height)
            full.recycle()
            TestReport.line("T06 ED7 picture on screen ${Dev.pictureRect(sc)}; output ${doc.outputPixelSize()}")
            if (TestArgs.string("pb.dump") == "true") {
                Dev.dump("ed7-screen", screen)
                Dev.dump("ed7-export", reduced)
            }
            val w = screen.width.toDouble()
            val fails = ArrayList<String>()
            for ((name, colour) in listOf("text" to HostMarks.RED, "arrow" to HostMarks.GREEN, "line" to HostMarks.BLUE, "freehand" to HostMarks.MAGENTA,
                "outline circle" to HostMarks.CYAN, "filled circle" to HostMarks.YELLOW)) {
                val a = Dev.blob(screen, colour)
                val b = Dev.blob(reduced, colour)
                assertNotNull("$name not on the screen", a)
                assertNotNull("$name not in the export", b)
                a!!; b!!
                val dc = (a.centroid - b.centroid).length / w * 100
                val de = listOf(
                    abs(a.bounds.left - b.bounds.left), abs(a.bounds.top - b.bounds.top),
                    abs(a.bounds.right - b.bounds.right), abs(a.bounds.bottom - b.bounds.bottom),
                ).max() / w * 100
                val dn = abs(a.count - b.count).toDouble() / b.count * 100
                TestReport.line(
                    "T06 ED7 $name screen=${screen.width}x${screen.height} centroid=%.2f%% edges=%.2f%% count=%.1f%% (screen %d, export %d)"
                        .format(dc, de, dn, a.count, b.count),
                )
                if (dc > 1.0) fails += "$name centroid %.2f%%".format(dc)
                if (de > 1.0) fails += "$name edges %.2f%%".format(de)
                if (dn > 15.0) fails += "$name count %.1f%%".format(dn)
            }
            screen.recycle()
            reduced.recycle()
            assertTrue("screen and export disagree: $fails", fails.isEmpty())
        }
    }
}
