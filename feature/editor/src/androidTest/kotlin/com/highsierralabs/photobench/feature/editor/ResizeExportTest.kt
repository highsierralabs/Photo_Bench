package com.highsierralabs.photobench.feature.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.geometry.Resize
import com.highsierralabs.photobench.core.geometry.ResizeRequest
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.CapSubject
import com.highsierralabs.photobench.ui.common.Formats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * ED-1 (1 of 3, with T04's ExportSharpnessTest): on a 3000 x 2000 card in the resize tool, width 1000 with the lock shows
 * height 667 and "Result: 1,000 x 667 px" before Apply, and the export is 1000 x 667; 50% exports 1500 x 1000; unlocked
 * 800 x 800 exports 800 x 800; a percentage at least 1.5 times over the pixel cap shows the shared cap notice with the capped
 * size, and Apply commits exactly that size. Planted fault: the lock is ignored (typing the width leaves the height alone).
 */
@RunWith(AndroidJUnit4::class)
class ResizeExportTest {
    @Test
    fun typedSizesExportExactly() {
        EditorRig("pb.tool" to "resize").use { rig ->
            fun type(tag: String, text: String) {
                rig.find(tag).text = text
                rig.settle(250)
            }
            fun field(tag: String): String = rig.find(tag).text
            fun exported(): IntSize {
                val e = rig.export(rig.committed())
                try { return IntSize(e.width, e.height) } finally { e.recycle() }
            }

            assertEquals("From 3,000 x 2,000", rig.device.findObject(androidx.test.uiautomator.By.textStartsWith("From "))?.text)
            type("pb.resize.width", "1000")
            TestReport.line("T05 resize width 1000: height field '${field("pb.resize.height")}', result '${field("pb.resize.result")}'")
            assertEquals("667", field("pb.resize.height"))
            assertEquals("Result: 1,000 x 667 px", field("pb.resize.result"))
            assertEquals("the picture was resized before Apply", 1, rig.historySize())
            rig.click("pb.resize.apply")
            assertEquals(2, rig.historySize())
            assertEquals(IntSize(1000, 667), exported())

            type("pb.resize.percent", "50")
            assertEquals("Result: 1,500 x 1,000 px", field("pb.resize.result"))
            rig.click("pb.resize.apply")
            assertEquals(IntSize(1500, 1000), exported())

            rig.click("pb.resize.lock")
            type("pb.resize.width", "800")
            type("pb.resize.height", "800")
            assertEquals("Result: 800 x 800 px", field("pb.resize.result"))
            rig.click("pb.resize.apply")
            assertEquals(IntSize(800, 800), exported())

            // At least 1.5 times over the cap, from the cap itself.
            val pct = ceil(100.0 * sqrt(1.5 * Limits.PIXEL_CAP / (3000.0 * 2000.0))).toInt()
            type("pb.resize.percent", pct.toString())
            val r = Resize.compute(IntSize(3000, 2000), ResizeRequest.ByPercent(pct.toDouble()))
            assertTrue(r.capped)
            val notice = field("pb.resize.capNotice")
            TestReport.line("T05 resize $pct%: notice '$notice'")
            assertEquals(Formats.capNotice(IntSize(r.requestedWidth, r.requestedHeight), IntSize(r.width, r.height), CapSubject.PICTURE), notice)
            assertEquals("Result: ${Formats.dimensions(r.width, r.height)} px", field("pb.resize.result"))
            rig.click("pb.resize.apply")
            assertEquals(IntSize(r.width, r.height), rig.committed().outputPixelSize())
            // Pre-review fix E-4: the lock was turned off above; a percentage and its Apply leave it off.
            assertTrue("a percentage turned the aspect lock back on", !rig.find("pb.resize.lock").isChecked)
        }
    }
}
