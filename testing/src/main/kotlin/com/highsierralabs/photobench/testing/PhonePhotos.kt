package com.highsierralabs.photobench.testing

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import com.highsierralabs.photobench.core.model.IntSize
import java.io.Closeable
import java.io.File

/**
 * The operator's photos, for @PhoneSuite classes only. `node scripts/device-suite.mjs --phone` pushes them to a device
 * folder under /data/local/tmp/ and passes it as the argument photoDir. Everything reads through here, and logs name a
 * photo by file name and pixel size only; no metadata value is ever read out.
 */
object PhonePhotos {
    private val EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "heic")

    val dir: String? get() = TestArgs.string("photoDir")
    val available: Boolean get() = dir != null && names().isNotEmpty()

    fun names(): List<String> {
        val d = dir ?: return emptyList()
        return DeviceShell.run("ls $d").lines().map { it.trim() }.filter { n -> n.isNotEmpty() && n.substringAfterLast('.', "").lowercase() in EXTENSIONS }.sorted()
    }

    /** Upright pixel size from the file's first 256 KB (the frame header and the orientation tag). */
    fun sizeOf(context: Context, name: String): IntSize {
        val d = dir ?: error("no photoDir")
        val head = File(context.cacheDir, "pbtest-photo-head")
        try {
            DeviceShell.copyHead("$d/$name", 262_144, head)
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(head.path, o)
            val turned = runCatching { ExifInterface(head.path).rotationDegrees % 180 != 0 }.getOrDefault(false)
            return if (turned) IntSize(o.outHeight, o.outWidth) else IntSize(maxOf(0, o.outWidth), maxOf(0, o.outHeight))
        } finally {
            head.delete()
        }
    }

    /** "name WxH". Needs instrumentation. */
    fun describe(name: String): String {
        val ctx = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val s = sizeOf(ctx, name)
        return "$name ${s.width}x${s.height}"
    }

    /** A copy in the test package's cache, also served as a content URI; close() deletes both. */
    fun copy(context: Context, name: String): PhonePhoto {
        val d = dir ?: error("no photoDir")
        val f = File(context.cacheDir, "pbtest-photo-$name")
        DeviceShell.copyFile("$d/$name", f)
        val mime = when (name.substringAfterLast('.').lowercase()) {
            "png" -> "image/png"; "webp" -> "image/webp"; "heic" -> "image/heic"; else -> "image/jpeg"
        }
        val served = FixtureUris.ofFile(context, "photo-$name", f, mime)
        val size = sizeOf(context, name)
        Log.i("PB_PHOTOS", "copied ${size.width}x${size.height} $name")
        return PhonePhoto(served.uri, f, name, size, File(FixtureUris.dir(context), served.displayName))
    }

    /** The one with the most pixels, for the PF-3 benches; null when there is none. */
    fun largest(context: Context): PhonePhoto? {
        val best = names().maxByOrNull { sizeOf(context, it).pixels } ?: return null
        return copy(context, best)
    }
}

class PhonePhoto(val uri: Uri, val file: File, val name: String, val size: IntSize, private val served: File? = null) : Closeable {
    override fun close() {
        file.delete()
        served?.delete()
        served?.let { File(it.path + ".mime").delete() }
    }
}
