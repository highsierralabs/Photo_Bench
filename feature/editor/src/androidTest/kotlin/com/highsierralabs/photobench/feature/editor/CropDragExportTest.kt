package com.highsierralabs.photobench.feature.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.geometry.AspectPreset
import com.highsierralabs.photobench.core.geometry.CropHandle
import com.highsierralabs.photobench.core.geometry.GeometryOps
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * ED-2 (1 of 3): on a 3000 x 2000 card in the geometry tool, preset 1:1, then a drag of the bottom-right handle inward by a
 * known screen delta: the committed geometry is GeometryOps.snap(dragCrop(...)) from the same start, handle and delta mapped
 * through the screen's matrix, and the export is that square. Then a box drag to the left past the picture's edge: the box
 * stops there, the red top-left corner is at the export's top left and the dot lattice sits where the crop puts it.
 * Planted fault: the preset is not passed to the solver (Free is used).
 */
@RunWith(AndroidJUnit4::class)
class CropDragExportTest {
    @Test
    fun handleAndBoxDragsExportAsTheMathsSays() {
        EditorRig("pb.tool" to "geometry").use { rig ->
            rig.click("pb.geometry.preset.1x1")
            val g0 = rig.committed().geometry
            val src = rig.committed().sourceSize
            assertEquals("1:1 did not give a square crop", g0.crop.width, g0.crop.height, 1.0)
            val h0 = rig.historySize()

            // The bottom-right handle, inward by a known screen delta.
            val from = rig.handle(CropHandle.BOTTOM_RIGHT)
            val delta = Vec2(-220.0, -140.0)
            val toFrame = rig.frameToScreen().inverse()!!
            rig.drag(from, from + delta, 600)
            val expected = GeometryOps.snap(GeometryOps.dragCrop(g0, src, CropHandle.BOTTOM_RIGHT, toFrame.mapVector(delta), AspectPreset.R1_1), src)
            val g1 = rig.committed().geometry
            TestReport.line("T05 crop drag: expected ${expected.crop} got ${g1.crop}")
            assertEquals("the handle drag did not add one entry", h0 + 1, rig.historySize())
            for ((e, a) in listOf(expected.crop.left to g1.crop.left, expected.crop.top to g1.crop.top, expected.crop.right to g1.crop.right, expected.crop.bottom to g1.crop.bottom)) {
                assertEquals("the committed crop differs from the maths", e, a, 1.0)
            }
            val e1 = rig.export(rig.committed())
            try {
                TestReport.line("T05 crop drag export: ${e1.width}x${e1.height}")
                assertTrue("the export is not square (${e1.width}x${e1.height})", abs(e1.width - e1.height) <= 1)
                assertEquals(expected.crop.width, e1.width.toDouble(), 1.0)
                // The dots inside the crop are where the crop puts them (1% of the width).
                EditorRig.dotsAgree(e1, src.width, src.height, Affine.translate(-g1.crop.left, -g1.crop.top), e1.width * 0.01, "after the handle drag")
            } finally {
                e1.recycle()
            }

            // A box drag far to the left: the box stops at the picture's left edge.
            val c = rig.boxOnScreen().let { Vec2(it.centerX, it.centerY) }
            rig.drag(listOf(c, c + Vec2(-500.0, 0.0), c + Vec2(-900.0, 0.0)), 700)
            val g2 = rig.committed().geometry
            TestReport.line("T05 box drag: ${g1.crop} -> ${g2.crop}")
            assertEquals(h0 + 2, rig.historySize())
            assertEquals("the box did not stop at the left edge", 0.0, g2.crop.left, 0.0)
            assertEquals(g1.crop.width, g2.crop.width, 1e-6)
            assertEquals(g1.crop.top, g2.crop.top, 1e-6)
            val e2 = rig.export(rig.committed())
            try {
                assertTrue("the top-left of the export is not the card's red corner", PixelProbe.matches(PixelProbe.colourAt(e2, 3, 3), TestPictures.RED, 10))
                EditorRig.dotsAgree(e2, src.width, src.height, Affine.translate(-g2.crop.left, -g2.crop.top), e2.width * 0.01, "after the box drag")
            } finally {
                e2.recycle()
            }
        }
    }
}
