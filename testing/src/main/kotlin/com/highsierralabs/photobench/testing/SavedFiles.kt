package com.highsierralabs.photobench.testing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.fixtures.ContainerWalker
import java.io.File
import java.security.MessageDigest

/** Reading saved files. Files are read as streams; no whole file is held in a ByteArray. */
object SavedFiles {
    /** The content at uri copied (streamed) into the cache; the caller deletes it. */
    fun copyToCache(context: Context, uri: Uri): File {
        val f = File.createTempFile("pbtest_saved_", ".bin", context.cacheDir)
        context.contentResolver.openInputStream(uri)!!.use { input -> f.outputStream().use { input.copyTo(it, 1 shl 16) } }
        return f
    }

    /** ARGB_8888, orientation NOT applied, gain map removed (API 34+). maxLongSide: a power-of-two sampled decode at or above it. */
    fun decode(file: File, maxLongSide: Int? = null): Bitmap {
        val o = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        if (maxLongSide != null) {
            val s = sizeOf(file)
            var sample = 1
            while (maxOf(s.width, s.height) / (sample * 2) >= maxLongSide) sample *= 2
            o.inSampleSize = sample
        }
        val b = BitmapFactory.decodeFile(file.path, o) ?: throw AssertionError("${file.name} does not decode")
        if (Build.VERSION.SDK_INT >= 34 && b.hasGainmap()) b.gainmap = null
        return b
    }

    /** Stored pixel size (no orientation applied). */
    fun sizeOf(file: File): IntSize {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        return IntSize(maxOf(0, o.outWidth), maxOf(0, o.outHeight))
    }

    fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }
}

/**
 * OUT-4's clean-file check with two readers that share no code with core/meta: ContainerWalker (segments and chunks) and
 * AndroidX ExifInterface (every tag it knows). Findings name kinds and tags, never values; each starts "walker:" or "exif:".
 */
object CleanCheck {
    /**
     * Tags ExifInterface fills in by itself when a file has none (observed on API 36: a plain Bitmap.compress JPEG reads back
     * LightSource and Orientation as "0"; it also derives ImageWidth and ImageLength from the frame). Those count as present
     * only with another value; an EXIF block holding them is still the walker's finding.
     */
    private val DEFAULTED = setOf(ExifInterface.TAG_IMAGE_WIDTH, ExifInterface.TAG_IMAGE_LENGTH, ExifInterface.TAG_ORIENTATION, ExifInterface.TAG_LIGHT_SOURCE)
    private val DERIVED = setOf(ExifInterface.TAG_IMAGE_WIDTH, ExifInterface.TAG_IMAGE_LENGTH)

    internal val ALL_TAGS: List<String> by lazy {
        ExifInterface::class.java.fields
            .filter { it.name.startsWith("TAG_") && it.type == String::class.java && java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .map { it.get(null) as String }
            .distinct()
    }

    fun findings(file: File, allowOrientation: Boolean = false): List<String> {
        val out = ArrayList<String>()
        ContainerWalker.findings(file, allowOrientation).forEach { out += "walker: $it" }
        val exif = try {
            ExifInterface(file.path)
        } catch (e: Exception) {
            out += "exif: unreadable (${e.javaClass.simpleName})"
            null
        }
        if (exif != null) {
            for (tag in ALL_TAGS) {
                if (tag in DERIVED) continue
                if (allowOrientation && tag == ExifInterface.TAG_ORIENTATION) continue
                val v = exif.getAttribute(tag) ?: continue
                if (tag in DEFAULTED && v == "0") continue
                out += "exif: $tag present"
            }
            if (exif.hasThumbnail()) out += "exif: thumbnail present"
        }
        return out
    }

    /** AssertionError naming kinds, never values. expectIcc: true needs a colour profile, false forbids one, null ignores it. */
    fun assertClean(file: File, expectIcc: Boolean?, allowOrientation: Boolean = false) {
        val f = findings(file, allowOrientation).toMutableList()
        if (expectIcc != null) {
            val has = ContainerWalker.hasIcc(file)
            if (expectIcc && !has) f += "no colour profile, one was expected"
            if (!expectIcc && has) f += "a colour profile, none was expected"
        }
        if (f.isNotEmpty()) throw AssertionError("${file.name} is not clean:\n  " + f.joinToString("\n  "))
    }
}
