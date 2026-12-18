package com.highsierralabs.photobench

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File

/**
 * Debug builds only (this source set; the release has a no-op twin): the way in for checks that drive the installed app
 * from the shell (checks/restore.mjs, T10 §0). The shell cannot grant a URI inside EXTRA_STREAM or ClipData, so a check
 * copies pictures into files/intake/ with run-as and names them in the string-array extra pb.debug.intake; they arrive as
 * file:// URIs of the app's own files, routed exactly like a share's EXTRA_STREAM.
 */
object DebugIntake {
    const val EXTRA = "pb.debug.intake"

    fun uris(context: Context, intent: Intent): List<Uri> {
        val names = intent.getStringArrayExtra(EXTRA) ?: return emptyList()
        val dir = File(context.filesDir, "intake")
        return names.filter { it.isNotBlank() && !it.contains('/') }.map { Uri.fromFile(File(dir, it)) }
    }
}
