package com.highsierralabs.photobench.core.model

import com.highsierralabs.photobench.core.model.fixtures.ContainerWalker
import com.highsierralabs.photobench.core.model.fixtures.FabricatedMeta
import com.highsierralabs.photobench.core.model.fixtures.GifFixtures
import com.highsierralabs.photobench.core.model.fixtures.JpegFixtures
import com.highsierralabs.photobench.core.model.fixtures.PngFixtures
import com.highsierralabs.photobench.core.model.fixtures.WebpFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

class FixturesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun image(): BufferedImage {
        val img = BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until 48) for (x in 0 until 64) img.setRGB(x, y, (x * 4 shl 16) or (y * 5 shl 8) or ((x + y) * 2))
        return img
    }

    private fun jpeg(progressive: Boolean): ByteArray {
        val w = ImageIO.getImageWritersByFormatName("jpeg").next()
        val out = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(out).use { ios ->
            w.output = ios
            val p = w.defaultWriteParam
            if (progressive) p.progressiveMode = ImageWriteParam.MODE_DEFAULT
            w.write(null, IIOImage(image(), null, null), p)
        }
        w.dispose()
        return out.toByteArray()
    }

    private fun png(): ByteArray = ByteArrayOutputStream().also { ImageIO.write(image(), "png", it) }.toByteArray()

    private fun file(name: String, bytes: ByteArray) = tmp.newFile(name).also { it.writeBytes(bytes) }

    private fun assertHas(findings: List<String>, vararg what: String) {
        for (w in what) assertTrue("no finding with \"$w\" in $findings", findings.any { it.contains(w) })
    }

    @Test fun jpegsWithEverythingAreFlaggedForEveryKind() {
        for (progressive in listOf(false, true)) {
            val plain = jpeg(progressive)
            assertEquals("plain ImageIO JPEG (progressive=$progressive)", emptyList<String>(), ContainerWalker.findings(plain))
            val dirty = JpegFixtures.withMeta(plain, FabricatedMeta.FULL)
            assertHas(ContainerWalker.findings(dirty), "EXIF at", "EXIF thumbnail", "XMP (APP1)", "extended XMP", "APP11 (JUMBF/C2PA)",
                "MPF", "ISO 21496-1", "APP13", "COM comment")
            assertNotNull("ImageIO still decodes it", ImageIO.read(ByteArrayInputStream(dirty)))
            val a = file("plain-$progressive.jpg", plain)
            val b = file("dirty-$progressive.jpg", dirty)
            assertEquals("the scan is untouched", ContainerWalker.imageDataHash(a), ContainerWalker.imageDataHash(b))
            assertEquals(ContainerWalker.findings(dirty), ContainerWalker.findings(b))
            assertEquals(ContainerWalker.walk(dirty), ContainerWalker.walk(b))
        }
    }

    @Test fun signatureBytesInsideTheScanAreNotFindings() {
        // A JPEG built by hand whose entropy-coded data holds "MPF\0" and "Exif\0\0".
        val o = ByteArrayOutputStream()
        fun seg(m: Int, payload: ByteArray) { o.write(0xFF); o.write(m); o.write((payload.size + 2) shr 8); o.write((payload.size + 2) and 0xFF); o.write(payload) }
        o.write(0xFF); o.write(0xD8)
        seg(0xE0, byteArrayOf(0x4A, 0x46, 0x49, 0x46, 0, 1, 2, 0, 0, 1, 0, 1, 0, 0))
        seg(0xDB, ByteArray(65))
        seg(0xC0, byteArrayOf(8, 0, 8, 0, 8, 1, 1, 0x11, 0))
        seg(0xC4, ByteArray(29))
        seg(0xDA, byteArrayOf(1, 1, 0, 0, 63, 0))
        o.write("xxMPF\u0000yyExif\u0000\u0000zz".toByteArray(Charsets.ISO_8859_1))
        o.write(0xFF); o.write(0x00) // a stuffed byte
        o.write(0xFF); o.write(0xD9)
        assertEquals(emptyList<String>(), ContainerWalker.findings(o.toByteArray()))
    }

    @Test fun aTrailingImageIsReported() {
        val plain = jpeg(false)
        val f = ContainerWalker.findings(JpegFixtures.appendAfterEoi(plain, plain))
        assertHas(f, "bytes after the primary EOI")
        val w = ContainerWalker.walk(JpegFixtures.appendAfterEoi(plain, plain))
        assertEquals(plain.size.toLong(), w.trailingBytes)
        assertEquals(plain.size - 2L, w.primaryEoiOffset)
    }

    @Test fun truncatedIsAFinding() {
        assertHas(ContainerWalker.findings(JpegFixtures.truncated(jpeg(false), 300)), "malformed JPEG: truncated")
    }

    @Test fun allowOrientationAcceptsOrientationAloneOnly() {
        val plain = jpeg(false)
        val orientationOnly = FabricatedMeta.NONE.copy(exif = true, orientation = 6)
        val withDate = orientationOnly.copy(dates = true)
        val a = JpegFixtures.withMeta(plain, orientationOnly)
        assertEquals(emptyList<String>(), ContainerWalker.findings(a, allowOrientation = true))
        assertHas(ContainerWalker.findings(a), "EXIF at")
        assertHas(ContainerWalker.findings(JpegFixtures.withMeta(plain, withDate), allowOrientation = true), "EXIF with more than orientation")
        assertEquals(setOf(MetaKind.ORIENTATION), orientationOnly.expectedKinds)
    }

    @Test fun pngWithEverything() {
        val plain = png()
        assertEquals(emptyList<String>(), ContainerWalker.findings(plain))
        val dirty = PngFixtures.withMeta(plain, FabricatedMeta.FULL)
        assertHas(ContainerWalker.findings(dirty), "PNG eXIf", "PNG tIME", "PNG iTXt", "PNG tEXt", "PNG zTXt", "PNG caBX", "PNG gmAP", "PNG gdAT")
        assertNotNull(ImageIO.read(ByteArrayInputStream(dirty)))
        assertEquals(ContainerWalker.imageDataHash(file("a.png", plain)), ContainerWalker.imageDataHash(file("b.png", dirty)))
        assertEquals(ContainerWalker.findings(dirty), ContainerWalker.findings(file("c.png", dirty)))
    }

    @Test fun webpContainerRoundAnOpaquePayload() {
        val payload = ByteArray(101) { (it * 7).toByte() } // odd: the chunk gets a pad byte
        val vp8l = "VP8L".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(101, 0, 0, 0) + payload + byteArrayOf(0)
        val clean = WebpFixtures.container(vp8l, 64, 48, FabricatedMeta.NONE)
        val dirty = WebpFixtures.container(vp8l, 64, 48, FabricatedMeta.FULL, icc = ByteArray(12))
        assertEquals(emptyList<String>(), ContainerWalker.findings(clean))
        assertHas(ContainerWalker.findings(dirty), "WebP EXIF", "WebP XMP", "WebP unknown chunk C2PA")
        assertEquals(ContainerWalker.imageDataHash(file("a.webp", clean)), ContainerWalker.imageDataHash(file("b.webp", dirty)))
        assertTrue(ContainerWalker.hasIcc(file("c.webp", dirty)))
        assertEquals(vp8l.toList(), WebpFixtures.imageChunkOf(dirty).toList())
    }

    @Test fun otherFormatsCannotBeChecked() {
        assertHas(ContainerWalker.findings(GifFixtures.tiny()), "cannot be checked")
    }

    @Test fun presetsExpectedKinds() {
        assertEquals(
            setOf(MetaKind.LOCATION, MetaKind.CAMERA, MetaKind.DATES, MetaKind.SOFTWARE, MetaKind.AUTHOR, MetaKind.THUMBNAIL,
                MetaKind.XMP, MetaKind.IPTC, MetaKind.COMMENTS, MetaKind.CONTENT_CREDENTIALS, MetaKind.HDR_GAIN_MAP),
            FabricatedMeta.FULL.expectedKinds,
        )
        assertEquals(emptySet<MetaKind>(), FabricatedMeta.NONE.expectedKinds)
        assertTrue(MetaKind.HDR_GAIN_MAP in FabricatedMeta.ULTRA_HDR_LIKE.expectedKinds)
        assertTrue(MetaKind.AUTHOR !in FabricatedMeta.ULTRA_HDR_LIKE.expectedKinds)
        assertEquals(FabricatedMeta.FULL.expectedKinds - setOf(MetaKind.IPTC, MetaKind.COMMENTS),
            FabricatedMeta.FULL.expectedKindsFor(PictureFormat.WEBP))
    }

    /**
     * What WebpFixtures.container really writes, read back from its chunks, against expectedKindsFor(WEBP), so the two
     * cannot drift apart again (T02 found HDR_GAIN_MAP missing from the expectation while the XMP packet carried hdrgm:).
     * Covers the kinds a WebP carries outside EXIF; the EXIF-borne kinds are the same TIFF block as in JPEG and PNG.
     */
    @Test fun webpExpectationMatchesWhatTheContainerCarries() {
        val vp8l = "VP8L".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(4, 0, 0, 0) + ByteArray(4)
        val variants = listOf(
            FabricatedMeta.FULL, FabricatedMeta.ULTRA_HDR_LIKE, FabricatedMeta.NONE,
            FabricatedMeta.FULL.copy(xmp = false, extendedXmp = false),
            FabricatedMeta.NONE.copy(gainMapMetadata = true),
            FabricatedMeta.NONE.copy(xmp = true, gainMapMetadata = true),
            FabricatedMeta.NONE.copy(extendedXmp = true, gainMapMetadata = true),
            FabricatedMeta.NONE.copy(xmp = true),
            FabricatedMeta.NONE.copy(contentCredentials = true, iptc = true, comment = true),
        )
        val outsideExif = setOf(MetaKind.XMP, MetaKind.HDR_GAIN_MAP, MetaKind.CONTENT_CREDENTIALS, MetaKind.IPTC, MetaKind.COMMENTS)
        for (meta in variants) {
            val webp = WebpFixtures.container(vp8l, 2, 2, meta)
            val carried = mutableSetOf<MetaKind>()
            var at = 12
            while (at + 8 <= webp.size) {
                val fourcc = String(webp, at, 4, Charsets.ISO_8859_1)
                val len = (webp[at + 4].toInt() and 0xFF) or ((webp[at + 5].toInt() and 0xFF) shl 8) or
                    ((webp[at + 6].toInt() and 0xFF) shl 16) or ((webp[at + 7].toInt() and 0xFF) shl 24)
                val data = String(webp, at + 8, len, Charsets.ISO_8859_1)
                when (fourcc) {
                    "XMP " -> { carried += MetaKind.XMP; if ("hdrgm:" in data) carried += MetaKind.HDR_GAIN_MAP }
                    "C2PA" -> carried += MetaKind.CONTENT_CREDENTIALS
                }
                at += 8 + len + (len and 1)
            }
            assertEquals("WebP $meta", meta.expectedKindsFor(PictureFormat.WEBP) intersect outsideExif, carried)
        }
    }
}
