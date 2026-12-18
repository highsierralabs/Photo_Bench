package com.highsierralabs.photobench.feature.clean

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.meta.ByteSource
import com.highsierralabs.photobench.core.meta.Meta
import com.highsierralabs.photobench.core.meta.MetaResult
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.fixtures.ContainerWalker
import com.highsierralabs.photobench.testing.CleanCheck
import com.highsierralabs.photobench.testing.FileMediaSaver
import com.highsierralabs.photobench.testing.PhonePhotos
import com.highsierralabs.photobench.testing.PhoneSuite
import com.highsierralabs.photobench.testing.TestReport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * OUT-5 on the operator's photos (T09 §6, the third case), run only by `node scripts/device-suite.mjs --phone`, which
 * passes photoDir. Each photo is copied into this package's cache through the shell user and cleaned by the flow's own
 * lossless path (LosslessClean, Meta.strip CLEAN) into a FileMediaSaver in the cache: nothing reaches Pictures/ or
 * MediaStore. Prints only file names, pixel sizes, byte counts and PASS or FAIL; a failure names a segment kind or a tag,
 * never a value.
 */
@PhoneSuite
@RunWith(AndroidJUnit4::class)
class RealPhotosCleanTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun cleansRealPhotos() {
        assumeTrue("photoDir not given: real-photo check skipped", PhonePhotos.available)
        val outDir = File(context.cacheDir, "pbtest-t09-clean").also { it.deleteRecursively(); it.mkdirs() }
        val saver = FileMediaSaver(outDir)
        val failures = ArrayList<String>()
        try {
            for (name in PhonePhotos.names()) {
                PhonePhotos.copy(context, name).use { photo ->
                    val described = PhonePhotos.describe(name)
                    val inBytes = photo.file.length()
                    val format = (Meta.sniff(ByteSource.of(photo.file)) as? MetaResult.Ok)?.value
                    if (format != PictureFormat.JPEG && format != PictureFormat.PNG && format != PictureFormat.WEBP) {
                        TestReport.line("QUALIFY $described: not JPEG, PNG or WebP ($format), not cleaned losslessly")
                        return@use
                    }
                    val orientation = (Meta.orientation(ByteSource.of(photo.file)) as? MetaResult.Ok)?.value ?: 1
                    val problems = ArrayList<String>()
                    var outFile: File? = null
                    try {
                        val record = runBlocking {
                            LosslessClean.run(
                                ByteSource.of(photo.file), inBytes, saver, CleanFileName.of(name, format, System.currentTimeMillis()),
                                format.mimeType, null,
                            ) {}
                        }
                        val out = File(outDir, record.name)
                        outFile = out
                        if (format == PictureFormat.JPEG) {
                            if (ContainerWalker.imageDataHash(photo.file) != ContainerWalker.imageDataHash(out)) problems += "scan data differs"
                            val trailing = ContainerWalker.walk(out).trailingBytes
                            if (trailing != 0L) problems += "$trailing bytes after the primary EOI"
                        }
                        problems += CleanCheck.findings(out, allowOrientation = orientation != 1)
                        if (ContainerWalker.hasIcc(photo.file) && !ContainerWalker.hasIcc(out)) problems += "colour profile lost"
                        TestReport.line("$described: $inBytes -> ${out.length()} bytes " + if (problems.isEmpty()) "PASS" else "FAIL")
                    } catch (e: CleanFailure) {
                        problems += "not cleaned: ${e.reason}"
                        TestReport.line("$described: $inBytes bytes FAIL")
                    } finally {
                        outFile?.delete()
                    }
                    if (problems.isNotEmpty()) failures += "$name: " + problems.joinToString("; ")
                }
            }
        } finally {
            outDir.deleteRecursively()
        }
        assertTrue("not clean:\n  " + failures.joinToString("\n  "), failures.isEmpty())
    }
}
