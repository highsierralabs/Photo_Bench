package com.highsierralabs.photobench.feature.editor

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.geometry.AspectPreset
import com.highsierralabs.photobench.core.geometry.GeometryOps
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

/**
 * ED-7 (1 of 3, with T06's MarkScaleAgreementTest and T10's WysiwygTest): a 3000 x 2000 card with a turn, +7.5 degrees, a
 * hand-made crop and a resize to 60%, no tool active (the OUTPUT frame). The viewport as on screen, cut to the picture's
 * rectangle, and the full-resolution export reduced to the same size agree: mean absolute difference under 12 of 255 per
 * channel, every dot's centroid within 1% of the width. Planted fault: the screen's paint call gets the angle set to 0.
 */
@RunWith(AndroidJUnit4::class)
class ScreenMatchesExportTest {
    @Test
    fun croppedStraightenedScreenAgreesWithFile() {
        EditorRig().use { rig ->
            val doc = rig.main { vm ->
                val d0 = vm.committed
                val src = d0.sourceSize
                val turned = GeometryOps.turn(d0.geometry, src, true)
                val tilted = GeometryOps.straighten(turned, src, 7.5, AspectPreset.FREE)
                val a = tilted.crop
                val hand = tilted.copy(crop = RectD(a.left + 80.0, a.top + 150.0, a.right - 40.0, a.bottom - 260.0), cropAuto = false)
                val d = d0.copy(geometry = GeometryOps.snap(hand, src), scaleX = 0.6, scaleY = 0.6)
                vm.host.commit(d)
                d
            }
            rig.settle(800)
            assertNull(rig.main { it.toolId })
            val pic = rig.main { vm -> ViewMatrices.pictureOnScreen(vm.committed, vm.frame, vm.host.frameToScreen) }
            val view = rig.viewportPixels()
            val l = pic.left.roundToInt() + 1
            val t = pic.top.roundToInt() + 1
            val w = pic.width.roundToInt() - 2
            val h = pic.height.roundToInt() - 2
            val screen = Bitmap.createBitmap(view, l, t, w, h)
            val file = rig.export(doc)
            try {
                TestReport.line("T05 screen vs file: picture on screen $pic, export ${file.width}x${file.height}")
                assertEquals(doc.outputPixelSize().width, file.width)
                // The file cut by the same 1 px inset, reduced to the screen's size.
                val k = file.width / pic.width
                val inner = Bitmap.createBitmap(file, (k).roundToInt(), (k).roundToInt(), file.width - (2 * k).roundToInt(), file.height - (2 * k).roundToInt())
                val reduced = PixelProbe.reduceTo(inner, w, h)
                val diff = PixelProbe.meanAbsDiff(screen, reduced)
                TestReport.line("T05 screen vs file: meanAbsDiff=$diff")
                assertTrue("the screen and the file differ by $diff of 255 on average", diff < 12.0)
                // Dots: source px -> reduced file px is doc.sourceToOutput() then the reduction.
                val toReduced = doc.sourceToOutput() then Affine.translate(-k, -k) then Affine.scale(w / (file.width - 2 * k), h / (file.height - 2 * k))
                EditorRig.dotsAgree(screen, doc.sourceSize.width, doc.sourceSize.height, toReduced, w * 0.01, "screen")
                EditorRig.dotsAgree(reduced, doc.sourceSize.width, doc.sourceSize.height, toReduced, w * 0.01, "file")
                if (inner !== file) inner.recycle()
                reduced.recycle()
            } finally {
                file.recycle(); screen.recycle(); view.recycle()
            }
        }
    }
}
