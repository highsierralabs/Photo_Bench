package com.highsierralabs.photobench.feature.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * v1.4 (the operator's request of 2026-12-19): the resize panel has a second row of presets, 125% to 200%, just below the
 * 25% to 100% row. Each fills the form and Apply enlarges the document by that much.
 */
@RunWith(AndroidJUnit4::class)
class ResizeEnlargePresetsTest {
    @Test
    fun theSecondRowEnlarges() {
        EditorRig("pb.tool" to "resize", "pb.size" to "1200x800").use { rig ->
            val first = listOf(25, 50, 75, 100).map { rig.find("pb.resize.percent.$it").visibleBounds }
            val second = listOf(125, 150, 175, 200).map { rig.find("pb.resize.percent.$it").visibleBounds }
            val firstBottom = first.maxOf { it.bottom }
            assertTrue("the 125-200% row is not below the 25-100% row: $first / $second", second.all { it.top >= firstBottom })
            assertTrue("the second row is not one row", second.map { it.top }.distinct().size == 1)
            assertTrue("the second row is not in order left to right", second.zipWithNext().all { (a, b) -> a.right <= b.left })
            TestReport.line("T05 v1.4 presets: first row bottom $firstBottom, second row tops ${second.map { it.top }}")

            for ((p, w, h) in listOf(Triple(150, 1800, 1200), Triple(200, 2400, 1600), Triple(125, 1500, 1000), Triple(175, 2100, 1400))) {
                rig.click("pb.resize.percent.$p")
                rig.settle(250)
                assertEquals("the % field after the $p% chip", p.toString(), rig.find("pb.resize.percent").text)
                rig.click("pb.resize.apply")
                rig.settle(250)
                val d = rig.committed()
                assertEquals("scale after $p%", p / 100.0, d.scaleX, 1e-9)
                val line = rig.find("pb.resize.result").text
                TestReport.line("T05 v1.4 $p%: '$line'")
                assertTrue("$p%: '$line' does not say ${w} x ${h}", line.replace(",", "").contains("$w x $h"))
                rig.click(EditorTags.RESET)
                rig.settle(250)
            }
        }
    }
}
