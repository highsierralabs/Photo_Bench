package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.meta.testkit.Samples
import com.highsierralabs.photobench.core.model.BlockKind
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.MetaListing
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.fixtures.ViewerFile
import com.highsierralabs.photobench.core.model.fixtures.ViewerFixtures
import com.highsierralabs.photobench.core.model.fixtures.ViewerPlanted
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.Deflater
import kotlin.random.Random

/** v1.1 (M7): the lister over bytes. Never prints a value: failures name group, key, kind or offset only. */
internal object L {
    fun list(b: ByteArray, format: PictureFormat): MetaListing = MetaLister.list({ ByteArrayInputStream(b) }, format)

    fun value(l: MetaListing, key: String): String {
        val f = l.fields.firstOrNull { it.key == key } ?: throw AssertionError("no field $key")
        return f.value
    }

    /** Asserts the value of key equals expected, without printing either when they differ. */
    fun assertValue(l: MetaListing, key: String, expected: String) {
        assertTrue("value of $key is not formatted as expected", value(l, key) == expected)
    }

    fun assertNoValueIn(what: String, text: String) {
        assertTrue("$what holds a planted value", ViewerPlanted.STRINGS.none { text.contains(it) })
    }

    /** No planted value in the listing's or any field's toString. */
    fun assertQuiet(l: MetaListing) {
        assertNoValueIn("listing.toString", l.toString())
        for (f in l.fields) assertNoValueIn("field.toString", f.toString())
        for (b in l.blocks) assertNoValueIn("block name", b.name)
    }

    fun assertBounded(l: MetaListing) {
        assertTrue("fields capped", l.fields.size <= ListingSink.MAX_FIELDS)
        assertTrue("blocks capped", l.blocks.size <= ListingSink.MAX_BLOCKS)
        for (f in l.fields) {
            val max = if (f.group == MetaGroup.XMP) Text.XMP_CUT else Text.CUT
            assertTrue("value of ${f.key} is ${f.value.length} characters", f.value.length <= max + Text.MARK.length)
        }
    }

    val jpegBase: ByteArray by lazy { Samples.baseline }
    val pngBase: ByteArray by lazy { Samples.png(Samples.picture(32, 24, 3)) }
    val webpImage: ByteArray by lazy { Samples.webpChunk("VP8L", Samples.vp8l(40, 30, 7)) }

    fun viewerFiles(): List<Pair<String, ViewerFile>> = listOf(
        "jpeg" to ViewerFixtures.jpeg(jpegBase),
        "jpeg-real-thumbnail" to ViewerFixtures.jpeg(jpegBase, Samples.jpeg(Samples.picture(16, 12, 5))),
        "png" to ViewerFixtures.png(pngBase),
        "webp" to ViewerFixtures.webp(webpImage, 40, 30),
    )

    /** The group every planted EXIF key belongs to (MetaListing's KDoc). */
    val EXIF_GROUPS: Map<String, MetaGroup> = mapOf(
        "GPSVersionID" to MetaGroup.LOCATION, "GPSLatitude" to MetaGroup.LOCATION, "GPSLongitude" to MetaGroup.LOCATION,
        "GPSAltitude" to MetaGroup.LOCATION, "Make" to MetaGroup.CAMERA, "Model" to MetaGroup.CAMERA, "LensModel" to MetaGroup.CAMERA,
        "DateTime" to MetaGroup.DATES, "DateTimeOriginal" to MetaGroup.DATES, "OffsetTime" to MetaGroup.DATES,
        "OffsetTimeOriginal" to MetaGroup.DATES, "ExposureTime" to MetaGroup.CAPTURE, "FNumber" to MetaGroup.CAPTURE,
        "PhotographicSensitivity" to MetaGroup.CAPTURE, "FocalLength" to MetaGroup.CAPTURE, "BodySerialNumber" to MetaGroup.IDENTITY,
        "CameraOwnerName" to MetaGroup.IDENTITY, "Artist" to MetaGroup.IDENTITY, "Copyright" to MetaGroup.IDENTITY,
        "Software" to MetaGroup.SOFTWARE, "ExifVersion" to MetaGroup.EXIF_OTHER, "ColorSpace" to MetaGroup.EXIF_OTHER,
        "0xBEEF" to MetaGroup.EXIF_OTHER,
    )
}

class ViewerListingTest {
    @Test
    fun everyPlantedValueIsFoundInItsGroup() {
        for ((name, file) in L.viewerFiles()) {
            val l = L.list(file.bytes, file.format)
            assertEquals("$name: missing", emptyList<String>(), file.missingFrom(l))
            assertTrue("$name: complete", l.complete)
            L.assertQuiet(l)
            L.assertBounded(l)
        }
    }

    @Test
    fun valuesAreFormattedForReading() {
        for ((name, file) in L.viewerFiles()) {
            val l = L.list(file.bytes, file.format)
            L.assertValue(l, "GPSLatitude", "12.5°")
            L.assertValue(l, "GPSLongitude", "-140.25°")
            L.assertValue(l, "GPSAltitude", "1234.5 m above sea level")
            L.assertValue(l, "GPSVersionID", "2.3.0.0")
            L.assertValue(l, "ExposureTime", "1/250 s")
            L.assertValue(l, "FNumber", "f/2.8")
            L.assertValue(l, "PhotographicSensitivity", "640")
            L.assertValue(l, "FocalLength", "4.35 mm")
            L.assertValue(l, "ColorSpace", "sRGB")
            L.assertValue(l, "ExifVersion", "2.32")
            L.assertValue(l, "DateTime", "2002-03-04 05:06:07 " + ViewerPlanted.OFFSET_TIME) // M8: shown for reading, with its offset
            L.assertValue(l, "Make", ViewerPlanted.MAKE)
            L.assertValue(l, "0xBEEF", ViewerPlanted.UNKNOWN_TAG_VALUE)
            for (ref in listOf("GPSLatitudeRef", "GPSLongitudeRef", "GPSAltitudeRef")) {
                assertTrue("$name: $ref is listed on its own", l.fields.none { it.key == ref })
            }
            for (f in l.fields) {
                val g = L.EXIF_GROUPS[f.key] ?: continue
                assertEquals("$name: group of ${f.key}", g, f.group)
            }
            assertEquals("$name: the maker note is a block, not a field", 0, l.fields.count { it.key == "MakerNote" })
            assertTrue("$name: one maker note block", l.blocks.count { it.kind == BlockKind.MAKER_NOTES } == 1)
        }
        val jpeg = L.list(L.viewerFiles()[0].second.bytes, PictureFormat.JPEG)
        val iptc = jpeg.fieldsIn(MetaGroup.IPTC)
        assertEquals("IPTC datasets in file order", listOf("IPTC:2:120", "IPTC:2:25", "IPTC:2:25", "IPTC:2:80"), iptc.map { it.key })
        assertEquals("IPTC names", listOf("Caption", "Keywords", "Keywords", "By-line"), iptc.map { it.label })
        assertEquals("one XMP field", listOf("XMP"), jpeg.fieldsIn(MetaGroup.XMP).map { it.key })
        assertFalse("the xpacket wrapper is removed", L.value(jpeg, "XMP").contains("<?xpacket"))
        assertEquals("the groups in display order", MetaGroup.entries.toList(), jpeg.groups)
        val png = L.list(L.viewerFiles()[2].second.bytes, PictureFormat.PNG)
        L.assertValue(png, "PNG:tIME", "2002-03-04 05:06:08 UTC")
        assertEquals("PNG comments", listOf("PNG:tEXt:Comment", "PNG:zTXt:Description", "PNG:iTXt:Title"), png.fieldsIn(MetaGroup.COMMENTS).map { it.key })
    }

    @Test
    fun jpegBlocks() {
        val mpf = Samples.seg(0xE2, Samples.a("MPF\u0000") + ByteArray(40))
        val iso = Samples.seg(0xE2, Samples.a(Jpeg.ISO_21496_ID + "\u0000") + ByteArray(20))
        val app3 = Samples.seg(0xE3, Samples.a("Private\u0000") + ByteArray(30))
        val app11 = Samples.seg(0xEB, Samples.a("JP") + byteArrayOf(0, 1, 0, 0, 0, 1) + Samples.a("jumb c2pa xyz"))
        val app11b = Samples.seg(0xEB, Samples.a("JP") + byteArrayOf(0, 1, 0, 0, 0, 2) + Samples.a("more"))
        val body = Samples.bodyAfterApp0(Samples.baseline)
        val b = Samples.assemble(Samples.jfifWithThumb, mpf, iso, app3, app11, app11b, Samples.iccSegments[0], Samples.adobe, body) + Samples.trailer
        val l = L.list(b, PictureFormat.JPEG)
        assertTrue("complete", l.complete)
        fun has(kind: BlockKind, bytes: Long) = assertTrue("block $kind of $bytes", l.blocks.any { it.kind == kind && it.bytes == bytes })
        has(BlockKind.GAIN_MAP, mpf.size.toLong())
        has(BlockKind.GAIN_MAP, iso.size.toLong())
        has(BlockKind.GAIN_MAP, Samples.trailer.size.toLong())
        has(BlockKind.UNKNOWN, app3.size.toLong())
        has(BlockKind.CONTENT_CREDENTIALS, (app11.size + app11b.size).toLong())
        has(BlockKind.THUMBNAIL, Samples.jfifWithThumb.size.toLong())
        assertEquals("ICC and Adobe are not listed", 6, l.blocks.size)
        assertTrue("no fields", l.fields.isEmpty())
        // Without a gain-map signal, MPF and the trailing data are unknown blocks.
        val plain = L.list(Samples.assemble(mpf, body) + Samples.a("TRAILING"), PictureFormat.JPEG)
        assertTrue("mpf alone with trailing data is a gain map", plain.blocks.any { it.kind == BlockKind.GAIN_MAP && it.bytes == mpf.size.toLong() })
        val lone = L.list(Samples.assemble(app3, body) + Samples.a("TRAILING"), PictureFormat.JPEG)
        assertTrue("trailing data without a signal is unknown", lone.blocks.any { it.kind == BlockKind.UNKNOWN && it.bytes == 8L && it.name == "Data after the image" })
    }

    @Test
    fun pngAndWebpBlocksAndProfiles() {
        val tiff = ViewerFixtures.exifTiff()
        val hex = tiff.let { t -> (Samples.a("Exif\u0000\u0000") + t).joinToString("") { "%02x".format(it) } }
        val raw = Samples.chunk("zTXt", Samples.a("Raw profile type exif\u0000") + byteArrayOf(0) + Samples.deflate(Samples.a("\nexif\n    ${tiff.size + 6}\n" + hex.chunked(72).joinToString("\n") + "\n")))
        val png = Samples.splicePng(Samples.pngRgb, listOf(Samples.chunk("caBX", ByteArray(50)), Samples.chunk("gmAP", ByteArray(9)), Samples.chunk("prVt", ByteArray(3)), raw))
        val lp = L.list(png, PictureFormat.PNG)
        assertTrue("png complete", lp.complete)
        L.assertValue(lp, "Make", ViewerPlanted.MAKE)
        L.assertValue(lp, "GPSLongitude", "-140.25°")
        assertTrue("caBX", lp.blocks.any { it.kind == BlockKind.CONTENT_CREDENTIALS && it.bytes == 62L })
        assertTrue("gmAP", lp.blocks.any { it.kind == BlockKind.GAIN_MAP && it.bytes == 21L })
        assertTrue("private chunk", lp.blocks.any { it.kind == BlockKind.UNKNOWN && it.bytes == 15L })

        val frameExif = Samples.webpChunk("EXIF", tiff)
        val anmf = Samples.webpChunk("ANMF", ByteArray(16) + Samples.webpChunk("VP8L", Samples.vp8l(20, 20, 3, 120)) + frameExif)
        val webp = Samples.riff(Samples.vp8x(0x02 or 0x08, 40, 30), Samples.webpChunk("ANIM", ByteArray(6)), anmf,
            Samples.webpChunk("C2PA", ByteArray(11)), Samples.webpChunk("zzzz", ByteArray(4)))
        val lw = L.list(webp, PictureFormat.WEBP)
        assertTrue("webp complete", lw.complete)
        L.assertValue(lw, "Model", ViewerPlanted.MODEL)
        assertTrue("C2PA", lw.blocks.any { it.kind == BlockKind.CONTENT_CREDENTIALS && it.bytes == 20L })
        assertTrue("unknown chunk", lw.blocks.any { it.kind == BlockKind.UNKNOWN && it.bytes == 12L })
        // A simple WebP's stray EXIF chunk is still shown (the report ignores it; the viewer shows what is there).
        val simple = Samples.riff(L.webpImage, Samples.webpChunk("EXIF", tiff))
        L.assertValue(L.list(simple, PictureFormat.WEBP), "Software", ViewerPlanted.SOFTWARE)
    }

    @Test
    fun theEarlierFixturesListWithoutFault() {
        for (f in Samples.all()) {
            val format = PictureFormat.sniff(f.bytes.copyOf(minOf(32, f.bytes.size)))
            val l = L.list(f.bytes, format)
            assertTrue("$f: complete", l.complete)
            if (f.kinds.isNotEmpty()) assertFalse("$f: carries metadata, listing empty", l.isEmpty)
            L.assertBounded(l)
            assertTrue("$f: the report is unchanged by the lister", Meta.report(ByteSource.of(f.bytes)) is MetaResult.Ok)
        }
    }
}

class ListerEmptyTest {
    @Test
    fun noMetadataGivesAnEmptyCompleteListing() {
        for ((name, b, format) in listOf(
            Triple("jpeg", L.jpegBase, PictureFormat.JPEG),
            Triple("png", L.pngBase, PictureFormat.PNG),
            Triple("webp", Samples.riff(L.webpImage), PictureFormat.WEBP),
        )) {
            val l = L.list(b, format)
            assertTrue("$name: empty", l.isEmpty)
            assertTrue("$name: complete", l.complete)
            assertEquals(format, l.format)
        }
    }

    @Test
    fun heifAndOtherAreNotOpened() {
        for (format in listOf(PictureFormat.HEIF, PictureFormat.OTHER)) {
            assertEquals(MetaListing.empty(format), MetaLister.list({ throw AssertionError("opened") }, format))
        }
    }

    @Test
    fun aFormatThatDisagreesWithTheBytesIsIncomplete() {
        val l = L.list(L.pngBase, PictureFormat.JPEG)
        assertTrue(l.isEmpty)
        assertFalse(l.complete)
    }

    @Test
    fun anIoExceptionPassesOutAndTheStreamIsClosed() {
        val b = ViewerFixtures.jpeg(L.jpegBase).bytes
        var closed = 0
        val failing = {
            object : InputStream() {
                var n = 0
                override fun read(): Int = if (n++ < 300) b[n - 1].toInt() and 0xFF else throw IOException("gone")
                override fun close() { closed++ }
            }
        }
        try {
            MetaLister.list(failing, PictureFormat.JPEG)
            fail("expected an IOException")
        } catch (e: IOException) {
            assertEquals("closed once", 1, closed)
        }
        var opened = 0
        var closedOk = 0
        MetaLister.list({ opened++; object : ByteArrayInputStream(b) { override fun close() { closedOk++ } } }, PictureFormat.JPEG)
        assertEquals("opened once", 1, opened)
        assertEquals("closed once", 1, closedOk)
    }
}

class ListerRobustnessTest {
    @Test
    fun everyPrefixListsWithoutThrowingAndSaysIncomplete() {
        for ((name, file) in L.viewerFiles()) {
            val b = file.bytes
            val step = maxOf(1, b.size / 1500)
            var n = 0
            while (n < b.size) {
                val l = L.list(b.copyOf(n), file.format)
                if (l.complete) fail("$name: prefix of $n bytes says complete")
                L.assertBounded(l)
                n += step
            }
        }
    }

    @Test
    fun mutationsNeverThrow() {
        for ((name, file) in L.viewerFiles()) {
            val rnd = Random(4242 + name.length)
            repeat(2000) { i ->
                val b = file.bytes.copyOf()
                when (rnd.nextInt(4)) {
                    0 -> repeat(1 + rnd.nextInt(8)) { b[rnd.nextInt(b.size)] = rnd.nextInt(256).toByte() }
                    1 -> { val at = rnd.nextInt(b.size - 4); b[at] = 0xFF.toByte(); b[at + 1] = 0xFF.toByte(); b[at + 2] = 0xFF.toByte(); b[at + 3] = 0x7F }
                    2 -> { val at = rnd.nextInt(b.size - 2); b[at] = 0; b[at + 1] = 0 }
                    else -> { val at = rnd.nextInt(b.size); b[at] = (b[at] + 1).toByte() }
                }
                val l = try {
                    L.list(b, file.format)
                } catch (e: Throwable) {
                    throw AssertionError("$name mutation $i threw ${e.javaClass.simpleName}")
                }
                L.assertBounded(l)
            }
        }
    }

    /** IFD entries of a little-endian TIFF: the offset of the entry with tag in the IFD at ifd. */
    private fun entryAt(t: ByteArray, ifd: Int, tag: Int): Int {
        fun u16(i: Int) = (t[i].toInt() and 0xFF) or ((t[i + 1].toInt() and 0xFF) shl 8)
        val n = u16(ifd)
        for (k in 0 until n) if (u16(ifd + 2 + 12 * k) == tag) return ifd + 2 + 12 * k
        throw AssertionError("no tag $tag")
    }

    private fun le32(t: ByteArray, at: Int, v: Long) { for (k in 0..3) t[at + k] = (v ushr (8 * k)).toByte() }
    private fun le32(t: ByteArray, at: Int): Long = (0..3).fold(0L) { acc, k -> acc or ((t[at + k].toLong() and 0xFF) shl (8 * k)) }

    private fun jpegWith(tiff: ByteArray): ByteArray = Samples.assemble(Samples.exifSegment(tiff), Samples.bodyAfterApp0(Samples.baseline))

    @Test
    fun hostileExifIsBoundedAndIncomplete() {
        val good = ViewerFixtures.exifTiff()
        val ifd0 = 8
        val exifPtr = entryAt(good, ifd0, 0x8769) + 8
        val exifIfd = le32(good, exifPtr).toInt()
        val nextOfIfd0 = ifd0 + 2 + 12 * ((good[ifd0].toInt() and 0xFF) or ((good[ifd0 + 1].toInt() and 0xFF) shl 8))

        val cyclic = good.copyOf().also { le32(it, nextOfIfd0, 8) ; le32(it, exifPtr, 8) }
        val hugeCount = good.copyOf().also { le32(it, entryAt(it, ifd0, 0x010F) + 4, 0x7FFFFFFFL) }
        val pastEnd = good.copyOf().also { le32(it, exifPtr, 0xFFFFFF00L) }
        val ifdPastEnd = good.copyOf().also { le32(it, 4, good.size.toLong() + 100) }
        val manyEntries = good.copyOf().also { it[exifIfd] = 0xFF.toByte(); it[exifIfd + 1] = 0xFF.toByte() }
        for ((name, t) in listOf("cyclic" to cyclic, "huge count" to hugeCount, "past end" to pastEnd, "IFD0 past end" to ifdPastEnd, "65535 entries" to manyEntries)) {
            val started = System.nanoTime()
            val l = L.list(jpegWith(t), PictureFormat.JPEG)
            assertTrue("$name: fast", System.nanoTime() - started < 2_000_000_000L)
            assertFalse("$name: incomplete", l.complete)
            L.assertBounded(l)
        }
        // What could be read is still listed.
        assertNotNull(L.list(jpegWith(hugeCount), PictureFormat.JPEG).fields.firstOrNull { it.key == "Model" })
        assertNotNull(L.list(jpegWith(pastEnd), PictureFormat.JPEG).fields.firstOrNull { it.key == "Make" })
        assertTrue("the cycle lists IFD0 once", L.list(jpegWith(cyclic), PictureFormat.JPEG).fields.count { it.key == "Make" } == 1)
    }

    @Test
    fun aDeflateBombIsCut() {
        val d = Deflater()
        val out = ByteArrayOutputStream()
        val zeros = ByteArray(1 shl 20)
        val buf = ByteArray(1 shl 16)
        repeat(64) {
            d.setInput(zeros)
            while (!d.needsInput()) { val k = d.deflate(buf); out.write(buf, 0, k) }
        }
        d.finish()
        while (!d.finished()) { val k = d.deflate(buf); out.write(buf, 0, k) }
        d.end()
        val body = Samples.a("Comment\u0000") + byteArrayOf(0) + out.toByteArray()
        val png = Samples.insertBeforeIdat(Samples.pngRgb, Samples.chunk("zTXt", body))
        val started = System.nanoTime()
        val l = L.list(png, PictureFormat.PNG)
        assertTrue("fast", System.nanoTime() - started < 2_000_000_000L)
        L.assertBounded(l)
        assertFalse("cut at the cap: incomplete (M9, review item 7)", l.complete)
        assertTrue("the zeros are no text (an empty value)", L.value(l, "PNG:zTXt:Comment").length <= Text.CUT + Text.MARK.length)
    }

    @Test
    fun brokenIptcAndTooManyFields() {
        val iim = byteArrayOf(0x1C, 2, 120, 0x03, 0xE8.toByte()) + Samples.a("short")
        val ps = Samples.a("Photoshop 3.0\u0000") + Samples.a("8BIM") + byteArrayOf(0x04, 0x04, 0, 0) +
            byteArrayOf(0, 0, 0, iim.size.toByte()) + iim + (if (iim.size % 2 == 1) byteArrayOf(0) else ByteArray(0))
        val body = Samples.bodyAfterApp0(Samples.baseline)
        val l = L.list(Samples.assemble(Samples.seg(0xED, ps), body), PictureFormat.JPEG)
        assertFalse("a dataset longer than its resource: incomplete", l.complete)

        val coms = (0 until 3000).map { Samples.seg(0xFE, Samples.a("c$it")) }.toTypedArray()
        val many = L.list(Samples.assemble(*coms, body), PictureFormat.JPEG)
        assertEquals("capped", ListingSink.MAX_FIELDS, many.fields.size)
        assertFalse("a cap reached: incomplete", many.complete)
    }

    @Test
    fun longValuesAreCutWithAMark() {
        val long = "x".repeat(5000)
        val body = Samples.bodyAfterApp0(Samples.baseline)
        val l = L.list(Samples.assemble(Samples.seg(0xFE, Samples.a(long + "\u0000\u0000")), body), PictureFormat.JPEG)
        val v = L.value(l, "COM")
        assertTrue("cut at 500 with a mark", v.length == Text.CUT + Text.MARK.length && v.endsWith(Text.MARK))
        val nul = L.list(Samples.assemble(Samples.seg(0xFE, Samples.a("ab\u0000\u0000\u0000")), body), PictureFormat.JPEG)
        L.assertValue(nul, "COM", "ab")
    }
}
