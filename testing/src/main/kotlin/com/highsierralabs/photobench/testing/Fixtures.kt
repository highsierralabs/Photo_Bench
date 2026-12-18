package com.highsierralabs.photobench.testing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.fixtures.FabricatedMeta
import com.highsierralabs.photobench.core.model.fixtures.GifFixtures
import com.highsierralabs.photobench.core.model.fixtures.JpegFixtures
import com.highsierralabs.photobench.core.model.fixtures.PngFixtures
import com.highsierralabs.photobench.core.model.fixtures.ViewerFile
import com.highsierralabs.photobench.core.model.fixtures.ViewerFixtures
import com.highsierralabs.photobench.core.model.fixtures.WebpFixtures
import java.io.ByteArrayOutputStream
import java.io.File

enum class FixtureFormat { JPEG, PNG, WEBP }

/**
 * Test files (plans/T00-foundation.md §4.6.3). Everything here but the large* functions works without instrumentation
 * (a debug host started by `am start` uses it too). Small pictures only, except large*.
 */
object Fixtures {
    /** Bumped when a large fixture's recipe changes, so old shared copies are not reused. */
    const val LARGE_VERSION: Int = 1
    const val SHARED_DIR: String = "/data/local/tmp/photobench-fixtures-v1"

    /** True when the last large* call built the picture rather than reusing the shared copy. For the self-test. */
    @Volatile var lastLargeWasBuilt: Boolean = false
        private set

    /** Gain map dropped; WEBP is lossless (API 30+; quality 100 below). */
    fun encode(bitmap: Bitmap, format: FixtureFormat, quality: Int = 90): ByteArray {
        var b = bitmap
        if (Build.VERSION.SDK_INT >= 34 && bitmap.hasGainmap()) {
            b = bitmap.copy(Bitmap.Config.ARGB_8888, true)
            b.gainmap = null
        }
        val out = ByteArrayOutputStream()
        val ok = when (format) {
            FixtureFormat.JPEG -> b.compress(Bitmap.CompressFormat.JPEG, quality, out)
            FixtureFormat.PNG -> b.compress(Bitmap.CompressFormat.PNG, 100, out)
            FixtureFormat.WEBP -> if (Build.VERSION.SDK_INT >= 30) b.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, out)
                else @Suppress("DEPRECATION") b.compress(Bitmap.CompressFormat.WEBP, 100, out)
        }
        if (b !== bitmap) b.recycle()
        check(ok) { "Bitmap.compress($format) failed" }
        return out.toByteArray()
    }

    private fun bounds(bytes: ByteArray): IntSize {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        return IntSize(maxOf(0, o.outWidth), maxOf(0, o.outHeight))
    }

    /** Fabricated metadata spliced into an encoded file (the image data untouched). */
    fun withMeta(bytes: ByteArray, format: FixtureFormat, meta: FabricatedMeta = FabricatedMeta.FULL): ByteArray = when (format) {
        FixtureFormat.JPEG -> JpegFixtures.withMeta(bytes, meta, thumbnailJpeg())
        FixtureFormat.PNG -> PngFixtures.withMeta(bytes, meta)
        FixtureFormat.WEBP -> bounds(bytes).let { WebpFixtures.container(WebpFixtures.imageChunkOf(bytes), it.width, it.height, meta) }
    }

    private fun thumbnailJpeg(): ByteArray {
        val t = TestPictures.card(160, 120)
        return encode(t, FixtureFormat.JPEG, 80).also { t.recycle() }
    }

    private fun orientationOnly(n: Int) = FabricatedMeta.NONE.copy(exif = true, orientation = n)

    private fun oriented(orientation: Int, width: Int, height: Int, format: FixtureFormat): ByteArray {
        val card = TestPictures.orientedCard(width, height, orientation)
        val bytes = encode(card, format, 95)
        card.recycle()
        return withMeta(bytes, format, orientationOnly(orientation))
    }

    /** The card stored pre-turned with EXIF orientation n (and nothing else): shown upright when n is applied. */
    fun orientedJpeg(orientation: Int, width: Int = 600, height: Int = 400): ByteArray = oriented(orientation, width, height, FixtureFormat.JPEG)

    /** The same, as PNG with an eXIf chunk. */
    fun orientedPng(orientation: Int, width: Int = 600, height: Int = 400): ByteArray = oriented(orientation, width, height, FixtureFormat.PNG)

    /** The same, as WebP with an EXIF chunk. */
    fun orientedWebp(orientation: Int, width: Int = 600, height: Int = 400): ByteArray = oriented(orientation, width, height, FixtureFormat.WEBP)

    /** ULTRA_HDR_LIKE meta, an EXIF thumbnail, and a trailing gain-map-like JPEG with its own XMP and EXIF. */
    fun ultraHdrLikeJpeg(orientation: Int = 1): ByteArray {
        val card = TestPictures.orientedCard(600, 400, orientation)
        val primary = withMeta(encode(card, FixtureFormat.JPEG, 90), FixtureFormat.JPEG, FabricatedMeta.ULTRA_HDR_LIKE.copy(orientation = orientation))
        card.recycle()
        val gm = TestPictures.neutral(150, 100)
        val gainMap = JpegFixtures.withMeta(encode(gm, FixtureFormat.JPEG, 80), FabricatedMeta.NONE.copy(exif = true, camera = true, xmp = true))
        gm.recycle()
        return JpegFixtures.appendAfterEoi(primary, gainMap)
    }

    fun pngWithEverything(): ByteArray {
        val c = TestPictures.card(600, 400)
        return withMeta(encode(c, FixtureFormat.PNG), FixtureFormat.PNG, FabricatedMeta.FULL).also { c.recycle() }
    }

    /** IPTC, comments and gain-map data have no WebP carrier (FabricatedMeta.expectedKindsFor). */
    fun webpWithEverything(): ByteArray {
        val c = TestPictures.card(600, 400)
        return withMeta(encode(c, FixtureFormat.WEBP), FixtureFormat.WEBP, FabricatedMeta.FULL).also { c.recycle() }
    }

    /**
     * (v1.1, OUT-8) The 600x400 card carrying a fabricated value in every group the metadata viewer shows (ViewerFixtures,
     * values in ViewerPlanted), with what a correct listing of it shows. The JPEG's IFD1 thumbnail is a real 160x120 JPEG;
     * PNG and WebP carry the structural one. Decodable by BitmapFactory (WebP lossless: API 30+).
     */
    fun viewer(format: FixtureFormat): ViewerFile {
        val c = TestPictures.card(600, 400)
        val base = encode(c, format)
        c.recycle()
        return when (format) {
            FixtureFormat.JPEG -> ViewerFixtures.jpeg(base, thumbnailJpeg())
            FixtureFormat.PNG -> ViewerFixtures.png(base)
            FixtureFormat.WEBP -> bounds(base).let { ViewerFixtures.webp(WebpFixtures.imageChunkOf(base), it.width, it.height) }
        }
    }

    /** The card as Bitmap.compress writes it: JFIF and an ICC profile, nothing else. */
    fun plainJpeg(): ByteArray {
        val c = TestPictures.card(600, 400)
        return encode(c, FixtureFormat.JPEG).also { c.recycle() }
    }

    /** A FULL-meta JPEG cut in the middle of its scan. */
    fun truncatedJpeg(): ByteArray {
        val plain = plainJpeg()
        val full = withMeta(plain, FixtureFormat.JPEG, FabricatedMeta.FULL)
        return JpegFixtures.truncated(full, full.size - plain.size / 2)
    }

    fun gif(): ByteArray = GifFixtures.tiny()

    /** An ISOBMFF header with major brand avif (not a decodable picture): what the sniffer must call OTHER. */
    fun avifHeaderFile(): ByteArray {
        val ftyp = byteArrayOf(0, 0, 0, 0x1C) + "ftypavif".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0, 0, 0, 0) +
            "avifmif1miaf".toByteArray(Charsets.ISO_8859_1)
        val meta = byteArrayOf(0, 0, 0, 0x10) + "meta".toByteArray(Charsets.ISO_8859_1) + ByteArray(8)
        return ftyp + meta
    }

    /**
     * The card (640x480) as a HEIC made on this device with the platform's own HEVC encoder and MediaMuxer's HEIF
     * output; null where the device cannot make one, with [heicUnavailableReason] saying why. The file carries no
     * metadata (MediaMuxer writes no EXIF or XMP) and no rotation. Made on each call: a worker thread, not main.
     */
    fun heic(): ByteArray? = heic(640, 480)

    /**
     * The same at width x height; odd sides are rounded down to even ones (4:2:0). 640x480 is the size checked on the
     * phone emulator (FixturesDeviceTest); other sizes rest on the encoder's own limits.
     */
    fun heic(width: Int, height: Int): ByteArray? {
        val card = TestPictures.card(width, height)
        val out = File.createTempFile("pbtest_heic", ".heic")
        return try {
            HeicFixture.make(card, out)?.readBytes()
        } finally {
            card.recycle()
            out.delete()
        }
    }

    /**
     * Why the last heic() call returned null (no HEVC encoder, or the encode failed), or how it made its file when it did
     * not; before the first call, says so. Before the T00 follow-up this was a constant: no HEIC could be made (D-T00-17).
     */
    val heicUnavailableReason: String get() = HeicFixture.lastReason

    /**
     * A JPEG of the card at size (quality 92), built once per device and fixture version under SHARED_DIR (API 31+, shared
     * by every test package, through the shell user); below API 31 in the test package's cache. Returns a copy in the
     * caller's cache, which the caller may delete. Needs instrumentation.
     */
    fun largeJpeg(size: IntSize): File {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "large-v$LARGE_VERSION-${size.width}x${size.height}.jpg"
        val copy = File(ctx.cacheDir, "pbtest_$name")
        if (Build.VERSION.SDK_INT < 31) {
            val local = File(ctx.cacheDir, "pbtest-shared-$name")
            lastLargeWasBuilt = !local.exists()
            if (lastLargeWasBuilt) buildLarge(size, local)
            local.copyTo(copy, overwrite = true)
            return copy
        }
        val shared = "$SHARED_DIR/$name"
        val exists = DeviceShell.run("ls $shared").trim() == shared
        lastLargeWasBuilt = !exists
        if (!exists) {
            val tmp = File(ctx.cacheDir, "pbtest-build-$name")
            buildLarge(size, tmp)
            DeviceShell.run("mkdir -p $SHARED_DIR")
            val part = "$shared.part${android.os.Process.myPid()}"
            DeviceShell.writeFile(part, tmp)
            DeviceShell.run("mv $part $shared")
            tmp.delete()
            Log.i("PB_FIXTURES", "built $name")
        }
        DeviceShell.copyFile(shared, copy)
        return copy
    }

    private fun buildLarge(size: IntSize, to: File) {
        val b = TestPictures.card(size.width, size.height)
        try {
            to.outputStream().use { check(b.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
        } finally {
            b.recycle()
        }
    }

    fun large8160x6120Jpeg(): File = largeJpeg(IntSize(8160, 6120))

    /** 4000 x 3000. */
    fun large12MpJpeg(): File = largeJpeg(IntSize(4000, 3000))
}
