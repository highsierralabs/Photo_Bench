package com.highsierralabs.photobench.testing

import android.os.Bundle
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry

/** The `-e key value` arguments the scripts pass to `am instrument` (`--arg key=value`). */
object TestArgs {
    fun string(key: String): String? = InstrumentationRegistry.getArguments().getString(key)
}

/**
 * Lines the scripts print verbatim. Each is sent as an instrumentation status (`pb.report=<text>`, code 2), which
 * `scripts/lib/instrument.mjs` reads from the `am instrument -r` stream, and also written to logcat under PB_REPORT.
 */
object TestReport {
    const val KEY: String = "pb.report"
    const val STATUS_CODE: Int = 2

    /** A status line printed verbatim ("PF3 case=...", "PF1 ...", "OUT4 ..."). One line: newlines become spaces. */
    fun line(text: String) {
        val one = text.replace('\r', ' ').replace('\n', ' ')
        Log.i("PB_REPORT", one)
        val b = Bundle()
        b.putString(KEY, one)
        InstrumentationRegistry.getInstrumentation().sendStatus(STATUS_CODE, b)
    }

    /** Printed as "METRIC name=value unit". */
    fun metric(name: String, value: Double, unit: String) {
        line("METRIC $name=$value $unit")
    }
}
