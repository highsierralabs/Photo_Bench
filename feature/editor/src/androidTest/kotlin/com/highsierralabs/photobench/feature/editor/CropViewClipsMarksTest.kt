package com.highsierralabs.photobench.feature.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.geometry.AspectPreset
import com.highsierralabs.photobench.core.geometry.GeometryOps
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R2 of the v1.1 fixes (stranger report 2, item 1.4; ED-7): the Crop & turn view shows marks as the file has them, clipped to
 * the picture. On a 1200 x 800 card straightened +7.5 degrees, a filled circle centred near the right edge whose disc reaches
 * 250 px past it: in the geometry tool no pixel of its colour lies outside the straightened picture, and some lie inside.
 * Planted fault: the editor paints the turned frame without the clip (as before the fix).
 */
@RunWith(AndroidJUnit4::class)
class CropViewClipsMarksTest {
    @Test
    fun marksAreClippedToThePictureInTheCropView() {
        EditorRig("pb.size" to "1200x800", "pb.tool" to GeometryTool.ID).use { rig ->
            rig.main { vm ->
                val d = vm.committed
                val src = d.sourceSize
                val g = GeometryOps.snap(GeometryOps.straighten(d.geometry, src, 7.5, AspectPreset.FREE), src)
                val circle = Mark.Circle(1, Affine.translate(1150.0, 400.0), MARK, 4.0, 300.0, true)
                vm.host.commit(d.copy(geometry = g, marks = listOf(circle)))
            }
            rig.settle(600)
            val toScreen = rig.main { it.host.sourceToScreen }
            val toSource = toScreen.inverse()!!
            val src = rig.committed().sourceSize
            val margin = 3.0 / toScreen.meanScale // 3 screen px, in source px
            val view = rig.viewportPixels()
            var inside = 0
            var outside = 0
            for (y in 0 until view.height) for (x in 0 until view.width) {
                // 20, not 40: at 40 the crop box's anti-aliased white (0xd8d8d8) where its corner marks lie just off the
                // straightened picture counted as the mark (seen after the M11 margin moved the box by a fraction of a px).
                if (!PixelProbe.matches(view.getPixel(x, y), MARK, 20)) continue
                val p = toSource.mapPoint(com.highsierralabs.photobench.core.model.Vec2(x + 0.5, y + 0.5))
                val onPicture = p.x >= -margin && p.y >= -margin && p.x <= src.width + margin && p.y <= src.height + margin
                if (onPicture) inside++ else {
                    if (outside < 5) TestReport.line("CROPCLIP outside at ($x,$y) source $p colour ${Integer.toHexString(view.getPixel(x, y))}")
                    outside++
                }
            }
            TestReport.line("CROPCLIP inside=$inside outside=$outside")
            assertTrue("the circle is not on screen at all ($inside pixels on the picture)", inside > 500)
            assertEquals("mark pixels drawn outside the picture in the crop view", 0, outside)
        }
    }

    private companion object {
        /** On no part of the card (TestPictures), and not the overlay's white. */
        val MARK: Int = 0xFFFFC0FF.toInt()
    }
}
