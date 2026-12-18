package com.highsierralabs.photobench.testing

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Self-test of the host path: the debug host shows the card, read from the screen as presented. */
@RunWith(AndroidJUnit4::class)
class HostSmokeTest {
    @Test
    fun hostShowsTheCard() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), DebugHostActivity::class.java)
            .putExtra("pb.scene", "card")
        ActivityScenario.launch<DebugHostActivity>(intent).use {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            Thread.sleep(500)
            val shot = Screen.capture()
            try {
                val c = TestPictures.CARD_CORNERS.mapValues { (_, colour) -> PixelProbe.centroidOf(shot, colour, 8) }
                for ((corner, at) in c) assertNotNull("the $corner corner colour is not on the screen", at)
                for ((corner, colour) in TestPictures.CARD_CORNERS) {
                    assertTrue("too few $corner pixels", PixelProbe.countOf(shot, colour, 8) > 100)
                }
                val tl = c["tl"]!!; val tr = c["tr"]!!; val br = c["br"]!!; val bl = c["bl"]!!
                assertTrue("red is not left of green", tl.x < tr.x)
                assertTrue("red is not above yellow", tl.y < bl.y)
                assertTrue("blue is not right of yellow", br.x > bl.x)
                assertTrue("blue is not below green", br.y > tr.y)
                TestReport.line("HOST card corners tl=${tl.x.toInt()},${tl.y.toInt()} br=${br.x.toInt()},${br.y.toInt()} screen=${shot.width}x${shot.height}")
            } finally {
                shot.recycle()
            }
        }
    }
}
