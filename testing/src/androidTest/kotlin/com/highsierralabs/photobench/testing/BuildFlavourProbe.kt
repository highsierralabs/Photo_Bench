package com.highsierralabs.photobench.testing

import android.content.pm.ApplicationInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Which kind of code the phone-suite benches run in (plans/T00-foundation.md Follow-up 2). A library's test APK holds the
 * library under test and runs it in its own process, so FLAG_DEBUGGABLE of that package says whether the benches measured
 * debuggable code (a normal run) or non-debuggable code (the scripts' --release-like). Prints one line, asserts nothing.
 */
@PhoneSuite
@RunWith(AndroidJUnit4::class)
class BuildFlavourProbe {
    @Test
    fun debuggableFlag() {
        val instr = InstrumentationRegistry.getInstrumentation()
        val info = instr.targetContext.applicationInfo
        val debuggable = (info.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        TestReport.line("PROBE debuggable=$debuggable")
    }
}
