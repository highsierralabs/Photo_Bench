package com.highsierralabs.photobench.feature.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * v1.4 (the operator's request of 2026-12-19): the resize panel has a second row of presets, 125% to 200%, just below the
 * 25% to 100% row, snug under it and lined up with it, both rows beside the % field. Each fills the form and Apply
 * enlarges the document by that much.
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
            // The operator's note on the first try: the rows snug, both beside the % field, lined up in columns.
            val dp = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
            val gap = second.minOf { it.top } - firstBottom
            assertTrue("the rows are not snug: $gap px apart", gap <= (4 * dp).toInt())
            for (i in 0..3) assertTrue("column $i not lined up: ${first[i]} / ${second[i]}", kotlin.math.abs(first[i].left - second[i].left) <= 2 && kotlin.math.abs(first[i].right - second[i].right) <= 2)
            val field = rig.find("pb.resize.percent").visibleBounds
            assertTrue("the % field is not left of both rows: $field", field.right <= (first + second).minOf { it.left })
            assertTrue("the % field is not beside both rows: $field", field.centerY() in first.minOf { it.top }..second.maxOf { it.bottom })
            TestReport.line("T05 v1.4 layout: gap $gap px, field $field, first ${first.first()}, second ${second.first()}")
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

    /** Review round 1, number 6: after Apply of 150% on 1,001 x 2,000, Apply is off and the line says 1,502 x 3,000. */
    @Test
    fun anAppliedPresetOffersNoSecondApply() {
        EditorRig("pb.tool" to "resize", "pb.size" to "1001x2000").use { rig ->
            rig.click("pb.resize.percent.150")
            rig.settle(250)
            rig.click("pb.resize.apply")
            rig.settle(400)
            val d = rig.committed()
            assertEquals(1.5, d.scaleX, 1e-9)
            assertEquals("Resized to 1,502 x 3,000 px", rig.find("pb.resize.result").text)
            assertTrue("Apply is still offered after Apply", !rig.find("pb.resize.apply").isEnabled)
            TestReport.line("T05 v1.4 second Apply: off after 150% on 1,001 x 2,000 (${d.outputPixelSize()})")
        }
    }

    /** The stranger's pass on 1.4 (finding 3): a chosen preset not yet applied survives a rotation (PL-4). */
    @Test
    fun aChosenPresetSurvivesARotation() {
        val d = androidx.test.uiautomator.UiDevice.getInstance(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation())
        try {
            d.setOrientationNatural()
            EditorRig("pb.tool" to "resize", "pb.size" to "1200x800").use { rig ->
                rig.click("pb.resize.percent.50")
                rig.settle(300)
                assertEquals("Result: 600 x 400 px", rig.find("pb.resize.result").text)
                d.setOrientationLeft()
                rig.settle(1500)
                TestReport.line("T05 v1.4 after rotation: ${rig.find("pb.resize.result").text}, % ${rig.find("pb.resize.percent").text}")
                assertEquals("the chosen preset after a rotation", "Result: 600 x 400 px", rig.find("pb.resize.result").text)
                assertEquals("50", rig.find("pb.resize.percent").text)
                d.setOrientationNatural()
                rig.settle(1500)
                assertEquals("and back", "Result: 600 x 400 px", rig.find("pb.resize.result").text)
            }
        } finally {
            d.setOrientationNatural()
            d.unfreezeRotation()
        }
    }

    /** The stranger's pass on 1.4 (finding 2): the cap notice appearing does not move the presets, under or beside the picture. */
    @Test
    fun theCapNoticeDoesNotMoveThePresets() {
        val d = androidx.test.uiautomator.UiDevice.getInstance(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation())
        try {
            for (turned in listOf(false, true)) {
                EditorRig("pb.tool" to "resize", "pb.size" to "7000x7000", "pb.orientation" to if (turned) "landscape" else "portrait").use { rig ->
                    val w = rig.device.displayWidth; val h = rig.device.displayHeight
                    assertEquals("the host is not in the orientation asked", turned, w > h)
                    rig.settle(800)
                    val before = listOf(25, 100, 150, 200).map { rig.find("pb.resize.percent.$it").visibleBounds }
                    rig.click("pb.resize.percent.125")
                    rig.settle(500)
                    val after = listOf(25, 100, 150, 200).map { rig.find("pb.resize.percent.$it").visibleBounds }
                    // The notice is there (125% of 7,000 x 7,000 passes the 64 MP cap): beside the picture it is below the presets,
                    // a short scroll of the side panel away.
                    if (turned) { val p = after.last(); rig.device.swipe(p.centerX(), p.top, p.centerX(), p.top - 300, 20); rig.settle(500) }
                    rig.find("pb.resize.capNotice")
                    TestReport.line("T05 v1.4 cap notice ${if (turned) "beside" else "under"}: presets ${before.map { it.top }} -> ${after.map { it.top }}")
                    assertEquals("the presets moved when the notice came (${if (turned) "landscape" else "portrait"})", before, after)
                }
            }
        } finally {
            d.setOrientationNatural()
            d.unfreezeRotation()
        }
    }
}
