package com.highsierralabs.photobench.testing

import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileOutputStream

/**
 * Shell commands as the shell user, through UiAutomation (instrumentation only). The command is split on whitespace and
 * run without a shell, so no quoting, pipes or redirections.
 */
object DeviceShell {
    private fun ui() = InstrumentationRegistry.getInstrumentation().uiAutomation

    /** stdout as text. */
    fun run(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(ui().executeShellCommand(command)).use { it.readBytes().toString(Charsets.UTF_8) }

    /** "cat <path>" streamed into to. */
    fun copyFile(path: String, to: File) {
        ParcelFileDescriptor.AutoCloseInputStream(ui().executeShellCommand("cat $path")).use { input ->
            FileOutputStream(to).use { input.copyTo(it, 1 shl 16) }
        }
    }

    /** The first bytes of path, streamed into to ("head -c"). */
    fun copyHead(path: String, bytes: Int, to: File) {
        ParcelFileDescriptor.AutoCloseInputStream(ui().executeShellCommand("head -c $bytes $path")).use { input ->
            FileOutputStream(to).use { input.copyTo(it, 1 shl 16) }
        }
    }

    /**
     * from's bytes written to path by the shell user. API 31+; else UnsupportedOperationException. The file goes through the
     * test package's external files folder, which the shell can read, and is copied from there with `cp`
     * (UiAutomation.executeShellRwCommand, which could feed stdin, is not in the public SDK).
     */
    fun writeFile(path: String, from: File) {
        if (Build.VERSION.SDK_INT < 31) throw UnsupportedOperationException("DeviceShell.writeFile needs API 31")
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val xfer = File(ctx.getExternalFilesDir(null) ?: error("no external files folder"), "pbtest-xfer-" + from.name)
        try {
            from.copyTo(xfer, overwrite = true)
            val err = run("cp ${xfer.absolutePath} $path")
            val written = run("stat -c %s $path").trim().toLongOrNull()
            check(written == from.length()) { "DeviceShell.writeFile: $written bytes at the target, expected ${from.length()} (${err.trim().take(160)})" }
        } finally {
            xfer.delete()
        }
    }
}
