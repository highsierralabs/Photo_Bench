package com.highsierralabs.photobench.testing

import android.graphics.BitmapFactory
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.fixtures.FabricatedMeta
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Self-tests of the clean-file checker and the orientation fixtures (plans/T00-foundation.md §6). */
@RunWith(AndroidJUnit4::class)
class FixturesDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val made = ArrayList<File>()

    private fun file(name: String, bytes: ByteArray) = File(ctx.cacheDir, "pbtest_$name").also { it.writeBytes(bytes); made += it }

    @After fun clean() {
        made.forEach { it.delete() }
    }

    private fun assertHas(findings: List<String>, file: String, vararg what: String) {
        for (w in what) assertTrue("$file: no finding with \"$w\" in $findings", findings.any { it.contains(w) })
    }

    @Test
    fun dirtyFilesAreFlaggedByBothReaders() {
        val uhdr = CleanCheck.findings(file("uhdr.jpg", Fixtures.ultraHdrLikeJpeg()))
        assertHas(uhdr, "uhdr.jpg", "walker: EXIF at", "walker: EXIF thumbnail", "walker: XMP (APP1)", "walker: extended XMP",
            "walker: APP11", "walker: MPF", "walker: ISO 21496-1", "bytes after the primary EOI",
            "exif: GPSLatitude present", "exif: Make present", "exif: DateTime present", "exif: thumbnail present")

        val full = CleanCheck.findings(file("full.jpg", Fixtures.withMeta(Fixtures.plainJpeg(), FixtureFormat.JPEG, FabricatedMeta.FULL)))
        assertHas(full, "full.jpg", "walker: APP13", "walker: COM comment", "exif: GPSLatitude present", "exif: Artist present", "exif: Software present")

        val png = CleanCheck.findings(file("full.png", Fixtures.pngWithEverything()))
        assertHas(png, "full.png", "walker: PNG eXIf", "walker: PNG iTXt", "walker: PNG tEXt", "walker: PNG zTXt", "walker: PNG tIME",
            "walker: PNG caBX", "walker: PNG gmAP", "walker: PNG gdAT", "exif: GPSLatitude present")

        val webp = CleanCheck.findings(file("full.webp", Fixtures.webpWithEverything()))
        assertHas(webp, "full.webp", "walker: WebP EXIF", "walker: WebP XMP", "walker: WebP unknown chunk C2PA", "exif: GPSLatitude present")

        // The plain files, before injection, are clean; Bitmap.compress writes an ICC profile into the JPEG.
        val plain = file("plain.jpg", Fixtures.plainJpeg())
        assertEquals(emptyList<String>(), CleanCheck.findings(plain))
        CleanCheck.assertClean(plain, expectIcc = true)
        val c = TestPictures.card(300, 200)
        assertEquals(emptyList<String>(), CleanCheck.findings(file("plain.png", Fixtures.encode(c, FixtureFormat.PNG))))
        assertEquals(emptyList<String>(), CleanCheck.findings(file("plain.webp", Fixtures.encode(c, FixtureFormat.WEBP))))
        c.recycle()
        // Orientation alone passes only when allowed.
        val o6 = file("o6.jpg", Fixtures.orientedJpeg(6))
        assertEquals(emptyList<String>(), CleanCheck.findings(o6, allowOrientation = true))
        assertFalse(CleanCheck.findings(o6).isEmpty())
        TestReport.line("FIXTURES uhdr=${uhdr.size} full=${full.size} png=${png.size} webp=${webp.size} findings")
    }

    /** On the phone emulator Fixtures.heic() makes a real HEIC: sniffed as HEIF, decoded by BitmapFactory at the asked size. */
    @Test
    fun heicFixtureIsARealHeic() {
        val bytes = Fixtures.heic()
        TestReport.line("HEIC fixture: ${Fixtures.heicUnavailableReason}")
        assertNotNull("no HEIC: ${Fixtures.heicUnavailableReason}", bytes)
        assertEquals(PictureFormat.HEIF, PictureFormat.sniff(bytes!!.copyOf(minOf(32, bytes.size))))
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertNotNull("BitmapFactory could not decode the HEIC", b)
        assertEquals(IntSize(640, 480), IntSize(b.width, b.height))
        assertTrue("the red corner is not at the top left", PixelProbe.countOf(b, TestPictures.RED, 60, IntRect(0, 0, 40, 40)) > 400)
        b.recycle()
    }

    /** A pending row (a save that failed before publishing) is seen by rowsWithPrefix and removed by deleteWithPrefix. */
    @Test
    fun pendingRowsAreSeenAndDeleted() {
        val path = "Pictures/PhotoBenchTest/"
        MediaStoreFixtures.deleteWithPrefix(ctx)
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "pbtest_pending_row.jpg")
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, path)
            put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = ctx.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        assertNotNull("MediaStore refused the pending row", uri)
        try {
            ctx.contentResolver.openOutputStream(uri!!)!!.use { it.write(Fixtures.plainJpeg()) }
            val seen = MediaStoreFixtures.rowsWithPrefix(ctx, path)
            assertTrue("rowsWithPrefix does not see the pending row $uri (saw $seen)", seen.any { it.lastPathSegment == uri.lastPathSegment })
            MediaStoreFixtures.deleteWithPrefix(ctx)
            assertEquals("a row is left after deleteWithPrefix", emptyList<android.net.Uri>(), MediaStoreFixtures.rowsWithPrefix(ctx, path))
        } finally {
            uri?.let { u ->
                runCatching {
                    if (android.os.Build.VERSION.SDK_INT >= 30) {
                        ctx.contentResolver.delete(u, android.os.Bundle().apply {
                            putInt(android.provider.MediaStore.QUERY_ARG_MATCH_PENDING, android.provider.MediaStore.MATCH_INCLUDE)
                        })
                    } else ctx.contentResolver.delete(u, null, null)
                }
            }
        }
    }

    /** Where the upright card's red (top left) and green (top right) corners are stored, by orientation. Hand-written. */
    private val stored = mapOf(
        1 to ("tl" to "tr"), 2 to ("tr" to "tl"), 3 to ("br" to "bl"), 4 to ("bl" to "br"),
        5 to ("tl" to "bl"), 6 to ("bl" to "tl"), 7 to ("br" to "tr"), 8 to ("tr" to "br"),
    )

    private fun quadrant(w: Int, h: Int, q: String): IntRect = when (q) {
        "tl" -> IntRect(0, 0, w / 4, h / 4)
        "tr" -> IntRect(w - w / 4, 0, w, h / 4)
        "br" -> IntRect(w - w / 4, h - h / 4, w, h)
        else -> IntRect(0, h - h / 4, w / 4, h)
    }

    @Test
    fun orientedFixturesStoreTheCardTurned() {
        for (n in 1..8) {
            val bytes = Fixtures.orientedJpeg(n, 600, 400)
            val f = file("o$n.jpg", bytes)
            assertEquals("orientation tag of $n", n, ExifInterface(f.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
            val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            assertEquals("stored size of $n", if (n >= 5) IntSize(400, 600) else IntSize(600, 400), IntSize(b.width, b.height))
            val (red, green) = stored.getValue(n)
            assertTrue("orientation $n: red not in $red", PixelProbe.countOf(b, TestPictures.RED, 40, quadrant(b.width, b.height, red)) > 50)
            assertTrue("orientation $n: green not in $green", PixelProbe.countOf(b, TestPictures.GREEN, 40, quadrant(b.width, b.height, green)) > 50)
            b.recycle()
        }
    }
}

@RunWith(AndroidJUnit4::class)
class LargeFixtureTest {
    @Test
    fun fiftyMegapixelFixtureIsMadeOnceAndShared() {
        assumeTrue("the shared fixture folder needs API 31 (DeviceShell.writeFile)", android.os.Build.VERSION.SDK_INT >= 31)
        val first = Fixtures.large8160x6120Jpeg()
        val firstBuilt = Fixtures.lastLargeWasBuilt
        val t0 = System.nanoTime()
        val second = Fixtures.large8160x6120Jpeg()
        val ms = (System.nanoTime() - t0) / 1_000_000
        try {
            assertFalse("the second call rebuilt the picture", Fixtures.lastLargeWasBuilt)
            assertEquals(IntSize(8160, 6120), SavedFiles.sizeOf(second))
            assertEquals(SavedFiles.sha256(first), SavedFiles.sha256(second))
            assertNotNull(DeviceShell.run("ls ${Fixtures.SHARED_DIR}").lines().firstOrNull { it.startsWith("large-v${Fixtures.LARGE_VERSION}-8160x6120") })
            TestReport.line("LARGE 8160x6120 bytes=${second.length()} firstBuilt=$firstBuilt secondMs=$ms")
        } finally {
            first.delete()
            second.delete()
        }
    }
}
