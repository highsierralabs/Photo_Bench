package com.highsierralabs.photobench.testing

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Self-test of the two-phase runner (`node scripts/device.mjs two-phase`): phase1 writes a marker with its process id;
 * phase2, run after Home and `am kill`, finds the marker and a different process id.
 */
@TwoPhase
@RunWith(AndroidJUnit4::class)
class TwoPhaseSmokeTest {
    private val marker: File
        get() = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "pb-two-phase-marker")

    @Test
    fun phase1() {
        marker.writeText(android.os.Process.myPid().toString())
        TestReport.line("TWO_PHASE phase1 pid=${android.os.Process.myPid()}")
    }

    @Test
    fun phase2() {
        assertTrue("phase1's marker is missing", marker.exists())
        val before = marker.readText().trim().toInt()
        val now = android.os.Process.myPid()
        marker.delete()
        TestReport.line("TWO_PHASE phase2 pid=$now phase1pid=$before")
        assertNotEquals("phase2 ran in phase1's process", before, now)
    }
}
