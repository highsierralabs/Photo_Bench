package com.highsierralabs.photobench

import android.content.Context
import android.content.Intent
import android.net.Uri

/** The release has no debug way in: shares only (see the debug source set's DebugIntake). */
object DebugIntake {
    @Suppress("UNUSED_PARAMETER")
    fun uris(context: Context, intent: Intent): List<Uri> = emptyList()
}
