package com.highsierralabs.photobench.feature.clean

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.meta.ByteSource
import com.highsierralabs.photobench.core.meta.Meta
import com.highsierralabs.photobench.core.meta.MetaLister
import com.highsierralabs.photobench.core.meta.MetaResult
import com.highsierralabs.photobench.core.model.MetaListing
import com.highsierralabs.photobench.core.model.MetadataLister
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.testing.PhonePhotos
import com.highsierralabs.photobench.testing.PhoneSuite
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * OUT-8 on the operator's photos (T09 M5), run only by `node scripts/device-suite.mjs --phone`, which passes photoDir: the
 * real lister over each photo, as the viewer would read it. Prints per file ONLY its name and pixel size
 * (PhonePhotos.describe), its format, the counts of fields and blocks and whether the read was complete: never a label or
 * a value. Fails only when the lister throws or a JPEG (a camera photo) comes back incomplete.
 *
 * The lister is core/meta's `MetaLister` (T02), the one the app binds. HEIC goes through the viewer's own ExifInterface path
 * (HeicListing).
 */
@PhoneSuite
@RunWith(AndroidJUnit4::class)
class RealPhotosMetadataTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun listsRealPhotos() {
        assumeTrue("photoDir not given: real-photo metadata listing skipped", PhonePhotos.available)
        val lister: MetadataLister = MetaLister
        val failures = ArrayList<String>()
        for (name in PhonePhotos.names()) {
            PhonePhotos.copy(context, name).use { photo ->
                val described = PhonePhotos.describe(name)
                val format = (Meta.sniff(ByteSource.of(photo.file)) as? MetaResult.Ok)?.value ?: PictureFormat.OTHER
                val listing: MetaListing = try {
                    if (format == PictureFormat.HEIF) HeicListing.read { photo.file.inputStream() } else lister.list({ photo.file.inputStream() }, format)
                } catch (e: Exception) {
                    // The exception's class only: its message could quote the file.
                    failures += "$name: the lister threw ${e.javaClass.simpleName}"
                    TestReport.line("$described $format: threw ${e.javaClass.simpleName} FAIL")
                    return@use
                }
                val ok = format != PictureFormat.JPEG || listing.complete
                if (!ok) failures += "$name: a JPEG listed incomplete"
                TestReport.line(
                    "$described $format: ${listing.fields.size} fields, ${listing.blocks.size} blocks, complete ${if (listing.complete) "yes" else "no"} " +
                        if (ok) "PASS" else "FAIL",
                )
            }
        }
        assertTrue("metadata listing failed:\n  " + failures.joinToString("\n  "), failures.isEmpty())
    }
}
