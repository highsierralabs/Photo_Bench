package com.highsierralabs.photobench.testing

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.MessageDigest

/**
 * A share target merged into each test APK (testing's manifest): ACTION_SEND and ACTION_SEND_MULTIPLE for image/\*. Started,
 * it reads every URI it was given, publishes [Received] and finishes. It shares the test package's user id, so it does not
 * prove a grant across apps.
 */
class ShareReceiverActivity : Activity() {
    data class Received(val uris: List<Uri>, val sha256s: List<String>, val mimeType: String?)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intent = intent
        val uris = urisOf(intent)
        Thread {
            val hashes = uris.map { u -> runCatching { sha256(u) }.getOrElse { "unreadable: ${it.javaClass.simpleName}" } }
            state.value = Received(uris, hashes, intent.type)
            runOnUiThread { finish() }
        }.start()
    }

    private fun sha256(u: Uri): String {
        val md = MessageDigest.getInstance("SHA-256")
        contentResolver.openInputStream(u)!!.use { s ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    companion object {
        private val state = MutableStateFlow<Received?>(null)
        val received: StateFlow<Received?> get() = state

        fun reset() {
            state.value = null
        }

        @Suppress("DEPRECATION")
        internal fun urisOf(intent: Intent): List<Uri> {
            val out = LinkedHashSet<Uri>()
            when (intent.action) {
                Intent.ACTION_SEND -> (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    else intent.getParcelableExtra(Intent.EXTRA_STREAM))?.let { out += it }
                Intent.ACTION_SEND_MULTIPLE -> (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    else intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM))?.let { out += it }
            }
            intent.clipData?.let { c -> for (i in 0 until c.itemCount) c.getItemAt(i).uri?.let { out += it } }
            return out.toList()
        }
    }
}
