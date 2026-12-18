package com.highsierralabs.photobench.core.model

import com.highsierralabs.photobench.core.model.fixtures.ContainerWalker
import com.highsierralabs.photobench.core.model.fixtures.FabricatedMeta
import com.highsierralabs.photobench.core.model.fixtures.FixedMetadataLister
import com.highsierralabs.photobench.core.model.fixtures.PlantedField
import com.highsierralabs.photobench.core.model.fixtures.ViewerFile
import com.highsierralabs.photobench.core.model.fixtures.ViewerFixtures
import com.highsierralabs.photobench.core.model.fixtures.ViewerPlanted
import com.highsierralabs.photobench.core.model.fixtures.WebpFixtures
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Inflater
import javax.imageio.ImageIO

/**
 * The viewer fixtures (T00 M9) read back by readers written here, independently of the writers in testFixtures: every planted
 * value is where ViewerPlanted says, the base's image data is untouched, and the expectations a lister is checked against
 * accept a listing that shows the planted values and refuse one that misses any.
 */
class ViewerFixturesTest {
    private fun image(w: Int, h: Int): BufferedImage {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until h) for (x in 0 until w) img.setRGB(x, y, (x * 4 shl 16) or (y * 5 shl 8) or ((x + y) * 2))
        return img
    }

    private fun jpeg(w: Int = 64, h: Int = 48): ByteArray = ByteArrayOutputStream().also { ImageIO.write(image(w, h), "jpeg", it) }.toByteArray()
    private fun png(): ByteArray = ByteArrayOutputStream().also { ImageIO.write(image(64, 48), "png", it) }.toByteArray()
    private val vp8l = "VP8L".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(101, 0, 0, 0) + ByteArray(101) { (it * 7).toByte() } + byteArrayOf(0)

    // ------------------------------------------------------------------ independent readers

    private fun u16le(b: ByteArray, at: Int) = (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)
    private fun u32le(b: ByteArray, at: Int) = u16le(b, at).toLong() or (u16le(b, at + 2).toLong() shl 16)
    private fun u16be(b: ByteArray, at: Int) = ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)
    private fun u32be(b: ByteArray, at: Int) = (u16be(b, at).toLong() shl 16) or u16be(b, at + 2).toLong()
    private fun latin1(b: ByteArray) = String(b, Charsets.ISO_8859_1)

    /** A little-endian TIFF read entry by entry. */
    private class Tiff(val b: ByteArray, private val t: ViewerFixturesTest) {
        class E(val tag: Int, val type: Int, val count: Long, val at: Int)

        init {
            assertEquals("II", String(b, 0, 2, Charsets.ISO_8859_1))
            assertEquals(42, t.u16le(b, 2))
        }

        val ifd0: Int get() = t.u32le(b, 4).toInt()

        fun ifd(at: Int): Pair<Map<Int, E>, Int> {
            val n = t.u16le(b, at)
            val m = LinkedHashMap<Int, E>()
            var prev = -1
            for (i in 0 until n) {
                val e = at + 2 + 12 * i
                val tag = t.u16le(b, e)
                assertTrue("tags ascending at IFD $at", tag > prev)
                prev = tag
                m[tag] = E(tag, t.u16le(b, e + 2), t.u32le(b, e + 4), e + 8)
            }
            return m to t.u32le(b, at + 2 + 12 * n).toInt()
        }

        fun bytes(e: E): ByteArray {
            val size = when (e.type) { 1, 2, 7 -> 1; 3 -> 2; 4 -> 4; 5 -> 8; else -> error("type ${e.type}") } * e.count.toInt()
            val from = if (size <= 4) e.at else t.u32le(b, e.at).toInt()
            assertTrue("value of ${e.tag} inside the block", from + size <= b.size)
            return b.copyOfRange(from, from + size)
        }

        fun ascii(e: E): String { assertEquals(2, e.type); return String(bytes(e), Charsets.ISO_8859_1).trimEnd('\u0000') }
        fun short(e: E): Int { assertEquals(3, e.type); return t.u16le(bytes(e), 0) }
        fun long(e: E): Long { assertEquals(4, e.type); return t.u32le(bytes(e), 0) }
        fun rationals(e: E): List<Double> {
            assertEquals(5, e.type)
            val v = bytes(e)
            return List(e.count.toInt()) { t.u32le(v, 8 * it).toDouble() / t.u32le(v, 8 * it + 4).toDouble() }
        }
    }

    /** Every planted EXIF value read back from tiff; the thumbnail equals thumb. */
    private fun checkExif(tiffBytes: ByteArray, thumb: ByteArray) {
        val tf = Tiff(tiffBytes, this)
        val (ifd0, next) = tf.ifd(tf.ifd0)
        assertEquals(ViewerPlanted.MAKE, tf.ascii(ifd0.getValue(0x010F)))
        assertEquals(ViewerPlanted.MODEL, tf.ascii(ifd0.getValue(0x0110)))
        assertEquals(ViewerPlanted.SOFTWARE, tf.ascii(ifd0.getValue(0x0131)))
        assertEquals(ViewerPlanted.DATE_TIME, tf.ascii(ifd0.getValue(0x0132)))
        assertEquals(ViewerPlanted.ARTIST, tf.ascii(ifd0.getValue(0x013B)))
        assertEquals(ViewerPlanted.COPYRIGHT, tf.ascii(ifd0.getValue(0x8298)))

        val (exif, exifNext) = tf.ifd(tf.long(ifd0.getValue(0x8769)).toInt())
        assertEquals(0, exifNext)
        assertEquals(listOf(ViewerPlanted.EXPOSURE_TIME_S), tf.rationals(exif.getValue(0x829A)))
        assertEquals(ViewerPlanted.F_NUMBER, tf.rationals(exif.getValue(0x829D)).single(), 1e-12)
        assertEquals(ViewerPlanted.ISO, tf.short(exif.getValue(0x8827)))
        assertEquals("0232", latin1(tf.bytes(exif.getValue(0x9000))))
        assertEquals(ViewerPlanted.DATE_TIME_ORIGINAL, tf.ascii(exif.getValue(0x9003)))
        assertEquals(ViewerPlanted.OFFSET_TIME, tf.ascii(exif.getValue(0x9010)))
        assertEquals(ViewerPlanted.OFFSET_TIME_ORIGINAL, tf.ascii(exif.getValue(0x9011)))
        assertEquals(ViewerPlanted.FOCAL_LENGTH_MM, tf.rationals(exif.getValue(0x920A)).single(), 1e-12)
        val note = tf.bytes(exif.getValue(0x927C))
        assertEquals(7, exif.getValue(0x927C).type)
        assertEquals(ViewerPlanted.MAKER_NOTE_BYTES, note.size)
        assertTrue(latin1(note).startsWith(ViewerPlanted.MAKER_NOTE_TEXT))
        assertEquals(ViewerPlanted.COLOR_SPACE, tf.short(exif.getValue(0xA001)))
        assertEquals(ViewerPlanted.CAMERA_OWNER, tf.ascii(exif.getValue(0xA430)))
        assertEquals(ViewerPlanted.BODY_SERIAL, tf.ascii(exif.getValue(0xA431)))
        assertEquals(ViewerPlanted.LENS_MODEL, tf.ascii(exif.getValue(0xA434)))
        assertEquals(ViewerPlanted.UNKNOWN_TAG_VALUE, tf.ascii(exif.getValue(ViewerPlanted.UNKNOWN_TAG)))

        val (gps, gpsNext) = tf.ifd(tf.long(ifd0.getValue(0x8825)).toInt())
        assertEquals(0, gpsNext)
        fun dms(v: List<Double>) = v[0] + v[1] / 60 + v[2] / 3600
        val latSign = if (tf.ascii(gps.getValue(0x0001)) == "S") -1 else 1
        val lonSign = if (tf.ascii(gps.getValue(0x0003)) == "W") -1 else 1
        assertEquals(ViewerPlanted.GPS_LATITUDE, latSign * dms(tf.rationals(gps.getValue(0x0002))), 1e-12)
        assertEquals(ViewerPlanted.GPS_LONGITUDE, lonSign * dms(tf.rationals(gps.getValue(0x0004))), 1e-12)
        val altSign = if (tf.bytes(gps.getValue(0x0005))[0].toInt() == 1) -1 else 1
        assertEquals(ViewerPlanted.GPS_ALTITUDE_M, altSign * tf.rationals(gps.getValue(0x0006)).single(), 1e-12)

        assertTrue("IFD1 follows IFD0", next > 0)
        val (ifd1, last) = tf.ifd(next)
        assertEquals(0, last)
        assertEquals(6, tf.short(ifd1.getValue(0x0103)))
        val at = tf.long(ifd1.getValue(0x0201)).toInt()
        val len = tf.long(ifd1.getValue(0x0202)).toInt()
        assertArrayEquals("the thumbnail", thumb, tiffBytes.copyOfRange(at, at + len))
    }

    private fun assertXmp(text: String) {
        assertTrue(text.contains(ViewerPlanted.XMP_DESCRIPTION))
        assertTrue(text.contains(ViewerPlanted.XMP_CREATOR))
        assertTrue(text.startsWith("<?xpacket"))
    }

    // ------------------------------------------------------------------ the three formats

    @Test fun jpegCarriesEveryPlantedValue() {
        val base = jpeg()
        val thumb = jpeg(16, 12)
        val f = ViewerFixtures.jpeg(base, thumb)
        val b = f.bytes
        assertEquals(PictureFormat.JPEG, PictureFormat.sniff(b.copyOf(32)))
        // Walk the inserted segments; they end where base's own (after its SOI) begin.
        var at = 2
        val segs = ArrayList<Pair<Int, ByteArray>>()
        while (at < b.size - base.size + 2) {
            assertEquals(0xFF, b[at].toInt() and 0xFF)
            val marker = b[at + 1].toInt() and 0xFF
            val len = u16be(b, at + 2)
            segs += marker to b.copyOfRange(at + 4, at + 2 + len)
            at += 2 + len
        }
        assertEquals("base follows unchanged", base.size - 2, b.size - at)
        assertArrayEquals(base.copyOfRange(2, base.size), b.copyOfRange(at, b.size))
        assertEquals(listOf(0xE1, 0xE1, 0xEB, 0xED, 0xFE), segs.map { it.first })

        val exif = segs[0].second
        assertEquals("Exif\u0000\u0000", latin1(exif.copyOf(6)))
        checkExif(exif.copyOfRange(6, exif.size), thumb)

        val xmp = segs[1].second
        val id = ViewerFixtures.XMP_ID + "\u0000"
        assertEquals(id, latin1(xmp.copyOf(id.length)))
        assertXmp(String(xmp, id.length, xmp.size - id.length, Charsets.UTF_8))

        val app11 = segs[2].second
        assertEquals("JP", latin1(app11.copyOf(2)))
        assertTrue(latin1(app11).contains("c2pa") && latin1(app11).contains(ViewerPlanted.C2PA))
        assertTrue(PlantedBlockCheck.has(f, BlockKind.CONTENT_CREDENTIALS, app11.size + 4L))

        val ps = segs[3].second
        assertEquals("Photoshop 3.0\u00008BIM", latin1(ps.copyOf(18)))
        assertEquals(0x0404, u16be(ps, 18))
        val iimLen = u32be(ps, 22).toInt()
        val iim = ps.copyOfRange(26, 26 + iimLen)
        val records = ArrayList<Pair<String, String>>()
        var i = 0
        while (i < iim.size) {
            assertEquals(0x1C, iim[i].toInt() and 0xFF)
            val n = u16be(iim, i + 3)
            records += "${iim[i + 1]}:${iim[i + 2].toInt() and 0xFF}" to latin1(iim.copyOfRange(i + 5, i + 5 + n))
            i += 5 + n
        }
        assertEquals(
            listOf("2:120" to ViewerPlanted.IPTC_CAPTION, "2:25" to ViewerPlanted.IPTC_KEYWORDS[0], "2:25" to ViewerPlanted.IPTC_KEYWORDS[1],
                "2:80" to ViewerPlanted.IPTC_BYLINE),
            records,
        )
        assertEquals(ViewerPlanted.JPEG_COMMENT, latin1(segs[4].second))

        assertTrue(PlantedBlockCheck.has(f, BlockKind.MAKER_NOTES, ViewerPlanted.MAKER_NOTE_BYTES.toLong()))
        assertTrue(PlantedBlockCheck.has(f, BlockKind.THUMBNAIL, thumb.size.toLong()))
        assertEquals("the scan is untouched", ContainerWalker.imageDataHash(base), ContainerWalker.imageDataHash(b))
        assertNotNull("ImageIO still decodes it", ImageIO.read(ByteArrayInputStream(b)))
        for (k in listOf("EXIF at", "EXIF thumbnail", "XMP (APP1)", "APP11 (JUMBF/C2PA)", "APP13", "COM comment")) {
            assertTrue("walker: $k", ContainerWalker.findings(b).any { it.contains(k) })
        }
    }

    @Test fun pngCarriesEveryPlantedValue() {
        val base = png()
        val f = ViewerFixtures.png(base)
        val b = f.bytes
        var at = 8
        val chunks = ArrayList<Pair<String, ByteArray>>()
        while (at < b.size) {
            val len = u32be(b, at).toInt()
            val type = latin1(b.copyOfRange(at + 4, at + 8))
            val data = b.copyOfRange(at + 8, at + 8 + len)
            val crc = CRC32().apply { update(b, at + 4, 4 + len) }.value
            assertEquals("CRC of $type", crc, u32be(b, at + 8 + len))
            chunks += type to data
            at += 12 + len
        }
        val types = chunks.map { it.first }
        assertTrue(types.indexOf("eXIf") in 1 until types.indexOf("IDAT"))
        checkExif(chunks.single { it.first == "eXIf" }.second, ViewerFixtures.defaultThumbnail)
        val time = chunks.single { it.first == "tIME" }.second
        assertEquals(ViewerPlanted.PNG_TIME, "%04d:%02d:%02d %02d:%02d:%02d".format(u16be(time, 0), time[2], time[3], time[4], time[5], time[6]))

        fun keyword(d: ByteArray) = latin1(d.copyOf(d.indexOf(0)))
        val itxt = chunks.filter { it.first == "iTXt" }.associate { keyword(it.second) to it.second }
        fun itxtText(d: ByteArray): String {
            var p = d.indexOf(0) + 1
            assertEquals("uncompressed", 0, d[p].toInt())
            p += 2
            repeat(2) { while (d[p].toInt() != 0) p++; p++ } // language tag, translated keyword
            return String(d, p, d.size - p, Charsets.UTF_8)
        }
        assertXmp(itxtText(itxt.getValue("XML:com.adobe.xmp")))
        assertEquals(ViewerPlanted.PNG_ITXT_TITLE, itxtText(itxt.getValue("Title")))
        val text = chunks.single { it.first == "tEXt" }.second
        assertEquals("Comment", keyword(text))
        assertEquals(ViewerPlanted.PNG_TEXT_COMMENT, latin1(text.copyOfRange(text.indexOf(0) + 1, text.size)))
        val z = chunks.single { it.first == "zTXt" }.second
        assertEquals("Description", keyword(z))
        assertEquals(0, z[z.indexOf(0) + 1].toInt())
        val inf = Inflater().apply { setInput(z, z.indexOf(0) + 2, z.size - z.indexOf(0) - 2) }
        val out = ByteArray(256)
        val n = inf.inflate(out)
        inf.end()
        assertEquals(ViewerPlanted.PNG_ZTXT_DESCRIPTION, latin1(out.copyOf(n)))

        assertEquals(ContainerWalker.imageDataHash(base), ContainerWalker.imageDataHash(b))
        assertNotNull(ImageIO.read(ByteArrayInputStream(b)))
        for (k in listOf("PNG eXIf", "PNG tIME", "PNG iTXt", "PNG tEXt", "PNG zTXt")) assertTrue("walker: $k", ContainerWalker.findings(b).any { it.contains(k) })
    }

    @Test fun webpCarriesEveryPlantedValue() {
        val f = ViewerFixtures.webp(vp8l, 64, 48)
        val b = f.bytes
        assertEquals("RIFF", latin1(b.copyOf(4)))
        assertEquals(b.size - 8L, u32le(b, 4))
        assertEquals("WEBP", latin1(b.copyOfRange(8, 12)))
        var at = 12
        val chunks = ArrayList<Pair<String, ByteArray>>()
        while (at < b.size) {
            val len = u32le(b, at + 4).toInt()
            chunks += latin1(b.copyOfRange(at, at + 4)) to b.copyOfRange(at + 8, at + 8 + len)
            at += 8 + len + (len and 1)
        }
        assertEquals(b.size, at)
        assertEquals(listOf("VP8X", "VP8L", "EXIF", "XMP "), chunks.map { it.first })
        val flags = chunks[0].second[0].toInt()
        assertEquals(0x0C, flags and 0x0C)
        assertEquals(63, u16le(chunks[0].second, 4))
        checkExif(chunks[2].second, ViewerFixtures.defaultThumbnail)
        assertXmp(String(chunks[3].second, Charsets.UTF_8))
        assertEquals(ContainerWalker.imageDataHash(WebpFixtures.container(vp8l, 64, 48, FabricatedMeta.NONE)), ContainerWalker.imageDataHash(b))
        for (k in listOf("WebP EXIF", "WebP XMP")) assertTrue("walker: $k", ContainerWalker.findings(b).any { it.contains(k) })
    }

    // ------------------------------------------------------------------ the expectations

    private fun all(): List<ViewerFile> = listOf(ViewerFixtures.jpeg(jpeg()), ViewerFixtures.png(png()), ViewerFixtures.webp(vp8l, 64, 48))

    @Test fun theExpectationsCoverEveryGroupTheViewerShows() {
        val (j, p, w) = all()
        assertEquals(MetaGroup.entries.toSet(), j.fields.map { it.group }.toSet())
        assertEquals(MetaGroup.entries.toSet() - MetaGroup.IPTC, p.fields.map { it.group }.toSet())
        assertEquals(MetaGroup.entries.toSet() - setOf(MetaGroup.IPTC, MetaGroup.COMMENTS), w.fields.map { it.group }.toSet())
        assertEquals(setOf(BlockKind.CONTENT_CREDENTIALS, BlockKind.MAKER_NOTES, BlockKind.THUMBNAIL), j.blocks.map { it.kind }.toSet())
        assertEquals(setOf(BlockKind.MAKER_NOTES, BlockKind.THUMBNAIL), p.blocks.map { it.kind }.toSet())
        assertEquals(setOf(BlockKind.MAKER_NOTES, BlockKind.THUMBNAIL), w.blocks.map { it.kind }.toSet())
        assertTrue(ViewerPlanted.STRINGS.all { it.startsWith(ViewerPlanted.PREFIX) || it.startsWith("2002:") })
        assertEquals(ViewerPlanted.STRINGS.size, ViewerPlanted.STRINGS.toSet().size)
    }

    @Test fun aListingOfThePlantedValuesPassesAndEveryGapIsNamed() {
        for (f in all()) {
            val good = ViewerPlanted.listing(f)
            assertEquals("$f", emptyList<String>(), f.missingFrom(good))
            for ((i, field) in good.fields.withIndex()) {
                val without = good.copy(fields = good.fields.filterIndexed { j, _ -> j != i })
                val missing = f.missingFrom(without)
                // Two planted keywords share a key: dropping one still leaves the other's field, so only its own line shows.
                assertEquals("$f without ${field.key}", listOf("field ${field.group} ${field.key}"), missing)
                assertFalse("a gap line carries no value", ViewerPlanted.STRINGS.any { s -> missing.any { it.contains(s) } })
            }
            val regrouped = good.copy(fields = good.fields.map { if (it.key == "Make") it.copy(group = MetaGroup.IDENTITY) else it })
            assertEquals(listOf("field CAMERA Make"), f.missingFrom(regrouped))
            val wrongValue = good.copy(fields = good.fields.map { if (it.key == "GPSLongitude") it.copy(value = "140.25") else it })
            assertEquals(listOf("field LOCATION GPSLongitude"), f.missingFrom(wrongValue))
            val noBlocks = good.copy(blocks = emptyList())
            assertEquals(f.blocks.size, f.missingFrom(noBlocks).size)
            assertEquals(listOf("format OTHER, expected ${f.format}"), f.missingFrom(good.copy(format = PictureFormat.OTHER)))
        }
    }

    @Test fun valuesAreAcceptedInTheirUsualDisplayForms() {
        val f = ViewerFixtures.jpeg(jpeg())
        fun ok(key: String, value: String) = f.fields.filter { it.key == key }.any { it.accepts(value) }
        assertTrue(ok("ExposureTime", "1/250 s")); assertTrue(ok("ExposureTime", "0.004 s")); assertFalse(ok("ExposureTime", "1/25 s"))
        assertTrue(ok("FNumber", "f/2.8")); assertTrue(ok("FocalLength", "4.35 mm")); assertTrue(ok("PhotographicSensitivity", "ISO 640"))
        assertTrue(ok("GPSLatitude", "12.500000")); assertTrue(ok("GPSLongitude", "−140.25°")); assertFalse(ok("GPSLongitude", "140.25 W"))
        assertTrue(ok("GPSAltitude", "1234.5 m")); assertTrue(ok("ColorSpace", "sRGB")); assertTrue(ok("ColorSpace", "1"))
        assertTrue(ok("DateTime", "2002-03-04 05:06:07")); assertTrue(ok("DateTime", "2002:03:04 05:06:07"))
        assertTrue(ok("DateTimeOriginal", "2002-03-04T05:06:01")); assertFalse(ok("DateTimeOriginal", "2002-03-04 05:06:07"))
        assertEquals(listOf(0.004, 2.8), PlantedField.numbersIn("1/250 at f/2.8").map { Math.round(it * 1000) / 1000.0 })
    }

    @Test fun theFakeListerOpensOnceAndAnswers() {
        val f = ViewerFixtures.png(png())
        val lister = FixedMetadataLister(ViewerPlanted.listing(f))
        var opened = 0
        val got = lister.list({ opened++; ByteArrayInputStream(f.bytes) }, PictureFormat.PNG)
        assertEquals(1, opened)
        assertEquals(emptyList<String>(), f.missingFrom(got))
        assertEquals(listOf(PictureFormat.PNG), lister.calls)
        val byFormat = FixedMetadataLister { MetaListing.empty(it) }
        assertTrue(byFormat.list({ ByteArrayInputStream(ByteArray(1)) }, PictureFormat.HEIF).isEmpty)
    }

    private object PlantedBlockCheck {
        fun has(f: ViewerFile, kind: BlockKind, bytes: Long) = f.blocks.any { it.kind == kind && it.bytes == bytes }
    }

}
