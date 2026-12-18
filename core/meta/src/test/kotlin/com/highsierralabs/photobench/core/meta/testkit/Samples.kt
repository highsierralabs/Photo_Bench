package com.highsierralabs.photobench.core.meta.testkit

import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.fixtures.FabricatedMeta
import com.highsierralabs.photobench.core.model.fixtures.JpegFixtures
import com.highsierralabs.photobench.core.model.fixtures.Planted
import com.highsierralabs.photobench.core.model.fixtures.PngFixtures
import com.highsierralabs.photobench.core.model.fixtures.WebpFixtures
import java.awt.color.ColorSpace
import java.awt.color.ICC_Profile
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.random.Random

/** A named test file with what a report of it must say. */
class Fixture(
    val name: String,
    val bytes: ByteArray,
    val kinds: Set<MetaKind>,
    val orientation: Int = 1,
    /** ImageIO can decode the original (JPEG, PNG). */
    val decodable: Boolean = false,
    val colourProfile: Boolean = false,
) {
    override fun toString() = name
}

/** Generated pictures, seeded: never the operator's photos. */
object Samples {
    init {
        System.setProperty("java.awt.headless", "true")
    }

    fun picture(w: Int, h: Int, seed: Int, type: Int = BufferedImage.TYPE_INT_RGB): BufferedImage {
        val rnd = Random(seed)
        val img = BufferedImage(w, h, type)
        for (y in 0 until h) for (x in 0 until w) {
            val r = (x * 255 / maxOf(1, w - 1) + rnd.nextInt(-30, 30)).coerceIn(0, 255)
            val g = (y * 255 / maxOf(1, h - 1) + rnd.nextInt(-30, 30)).coerceIn(0, 255)
            val b = rnd.nextInt(256)
            val a = if (type == BufferedImage.TYPE_INT_ARGB) (x * 4 + 3).coerceIn(0, 255) else 255
            img.setRGB(x, y, (a shl 24) or (r shl 16) or (g shl 8) or b)
        }
        return img
    }

    fun jpeg(img: BufferedImage, progressive: Boolean = false, quality: Float = 0.9f): ByteArray {
        val w = ImageIO.getImageWritersByFormatName("jpeg").next()
        val out = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(out).use { ios ->
            w.output = ios
            val p = w.defaultWriteParam
            p.compressionMode = ImageWriteParam.MODE_EXPLICIT
            p.compressionQuality = quality
            if (progressive) p.progressiveMode = ImageWriteParam.MODE_DEFAULT
            w.write(null, IIOImage(img, null, null), p)
        }
        w.dispose()
        return out.toByteArray()
    }

    fun png(img: BufferedImage): ByteArray = ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()

    val baseline: ByteArray by lazy { jpeg(picture(64, 48, 1)) }
    val progressive: ByteArray by lazy { jpeg(picture(64, 48, 2), progressive = true) }
    val icc: ByteArray by lazy { ICC_Profile.getInstance(ColorSpace.CS_sRGB).data }

    // ------------------------------------------------------------------ JPEG splicing

    fun seg(marker: Int, payload: ByteArray): ByteArray {
        require(payload.size <= 65533)
        return byteArrayOf(0xFF.toByte(), marker.toByte(), ((payload.size + 2) ushr 8).toByte(), (payload.size + 2).toByte()) + payload
    }

    fun a(s: String) = s.toByteArray(Charsets.ISO_8859_1)

    /** A JFIF APP0 with a 2x2 RGB thumbnail. */
    val jfifWithThumb: ByteArray = seg(0xE0, a("JFIF\u0000") + byteArrayOf(1, 2, 0, 0, 1, 0, 1, 2, 2) + ByteArray(12) { (it * 20).toByte() })

    /** A JFXX APP0 extension with a 2x2 RGB thumbnail (extension code 0x13). */
    val jfxx: ByteArray = seg(0xE0, a("JFXX\u0000") + byteArrayOf(0x13, 2, 2) + ByteArray(12) { (it * 7).toByte() })

    /** The JDK's sRGB profile split into two APP2 ICC_PROFILE chunks. */
    val iccSegments: List<ByteArray> by lazy {
        val half = icc.size / 2
        listOf(
            seg(0xE2, a("ICC_PROFILE\u0000") + byteArrayOf(1, 2) + icc.copyOfRange(0, half)),
            seg(0xE2, a("ICC_PROFILE\u0000") + byteArrayOf(2, 2) + icc.copyOfRange(half, icc.size)),
        )
    }

    /** APP14 Adobe, transform 1 (YCbCr). */
    val adobe: ByteArray = seg(0xEE, a("Adobe") + byteArrayOf(0, 100, 0, 0, 0, 0, 1))

    /** The metadata segments JpegFixtures.withMeta would insert (between SOI and the original's first segment). */
    fun metaSegments(meta: FabricatedMeta): ByteArray {
        val base = baseline
        val with = JpegFixtures.withMeta(base, meta)
        return with.copyOfRange(2, with.size - (base.size - 2))
    }

    /** jpeg without its ImageIO JFIF APP0: the segments after it, from the first non-APP0 segment. */
    fun bodyAfterApp0(jpeg: ByteArray): ByteArray {
        val w = TestJpegWalker.walk(jpeg)
        val first = w.segments.first { it.marker != 0xD8 && it.marker != 0xE0 }
        return jpeg.copyOfRange(first.at, jpeg.size)
    }

    private val SOI = byteArrayOf(0xFF.toByte(), 0xD8.toByte())

    fun assemble(vararg parts: ByteArray): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(SOI)
        for (p in parts) o.write(p)
        return o.toByteArray()
    }

    /** A small second JPEG with its own EXIF and XMP, then 100 bytes of noise: what follows a Pixel photo's EOI. */
    val trailer: ByteArray by lazy {
        val gm = JpegFixtures.withMeta(jpeg(picture(16, 16, 9)), FabricatedMeta(gps = false, author = false, thumbnail = false, iptc = false, comment = false))
        gm + Random(5).nextBytes(100)
    }

    /** IFD0 kinds of [TestTiff.full]. */
    val FULL_TIFF_KINDS: Set<MetaKind> = setOf(MetaKind.CAMERA, MetaKind.SOFTWARE, MetaKind.DATES, MetaKind.AUTHOR, MetaKind.COMMENTS, MetaKind.LOCATION, MetaKind.THUMBNAIL)

    fun exifSegment(tiff: ByteArray): ByteArray = seg(0xE1, a("Exif\u0000\u0000") + tiff)

    fun jpegFixtures(): List<Fixture> {
        val full = FabricatedMeta.FULL
        val pixel = FabricatedMeta.ULTRA_HDR_LIKE
        val iccAll = iccSegments[0] + iccSegments[1]
        return listOf(
            Fixture("jpeg-baseline-bare", baseline, emptySet(), decodable = true),
            Fixture("jpeg-progressive-bare", progressive, emptySet(), decodable = true),
            Fixture(
                "jpeg-baseline-everything",
                assemble(jfifWithThumb, jfxx, metaSegments(full), iccAll, adobe, bodyAfterApp0(baseline)) + trailer,
                full.expectedKinds + MetaKind.THUMBNAIL + MetaKind.OTHER_EMBEDDED, decodable = true, colourProfile = true,
            ),
            Fixture(
                "jpeg-progressive-everything",
                assemble(jfifWithThumb, metaSegments(full), iccAll, bodyAfterApp0(progressive)) + trailer,
                full.expectedKinds + MetaKind.OTHER_EMBEDDED, decodable = true, colourProfile = true,
            ),
            Fixture(
                // Pixel order: the metadata APPn first, JFIF after them, then ICC.
                "jpeg-pixel-order",
                JpegFixtures.withMeta(assemble(iccAll, bodyAfterApp0(baseline)).let { assemble(seg(0xE0, jfifPayload(baseline)), it.copyOfRange(2, it.size)) }, pixel) + trailer,
                pixel.expectedKinds + MetaKind.OTHER_EMBEDDED, decodable = false, colourProfile = true,
            ),
            Fixture(
                "jpeg-bigendian-exif-o3",
                assemble(seg(0xE0, jfifPayload(baseline)), exifSegment(TestTiff.full(true, 3)), bodyAfterApp0(baseline)),
                FULL_TIFF_KINDS + MetaKind.ORIENTATION, orientation = 3, decodable = true,
            ),
            Fixture(
                "jpeg-littleendian-exif-o1",
                assemble(seg(0xE0, jfifPayload(baseline)), exifSegment(TestTiff.full(false, 1)), bodyAfterApp0(baseline)),
                FULL_TIFF_KINDS, orientation = 1, decodable = true,
            ),
            Fixture(
                "jpeg-no-jfif-o6",
                assemble(exifSegment(TestTiff.orientationOnly(false, 6)), bodyAfterApp0(baseline)),
                setOf(MetaKind.ORIENTATION), orientation = 6, decodable = true,
            ),
        )
    }

    fun jfifPayload(jpeg: ByteArray): ByteArray = TestJpegWalker.walk(jpeg).segments.first { it.marker == 0xE0 }.payload

    /** A JPEG of the given orientation in either byte order (EXIF with orientation only). */
    fun orientedJpeg(o: Int, bigEndian: Boolean): ByteArray =
        assemble(seg(0xE0, jfifPayload(baseline)), exifSegment(TestTiff.orientationOnly(bigEndian, o)), bodyAfterApp0(baseline))

    // ------------------------------------------------------------------ PNG

    fun chunk(type: String, data: ByteArray): ByteArray = PngFixtures.chunk(type, data)

    fun deflate(b: ByteArray): ByteArray {
        val d = Deflater(); d.setInput(b); d.finish()
        val out = ByteArray(b.size + 128); val n = d.deflate(out); d.end()
        return out.copyOf(n)
    }

    /** png with chunks inserted right after IHDR (before), and before IEND (after); then tail after IEND. */
    fun splicePng(png: ByteArray, before: List<ByteArray>, after: List<ByteArray> = emptyList(), tail: ByteArray = ByteArray(0)): ByteArray {
        val w = TestPngWalker.walk(png)
        val ihdrEnd = w.chunks[0].at + 12 + w.chunks[0].data.size
        val iend = w.chunks.last().at
        val o = ByteArrayOutputStream()
        o.write(png, 0, ihdrEnd)
        before.forEach { o.write(it) }
        o.write(png, ihdrEnd, iend - ihdrEnd)
        after.forEach { o.write(it) }
        o.write(png, iend, png.size - iend)
        o.write(tail)
        return o.toByteArray()
    }

    val pngRgb: ByteArray by lazy { png(picture(40, 30, 3)) }
    val pngRgba: ByteArray by lazy { png(picture(40, 30, 4, BufferedImage.TYPE_INT_ARGB)) }
    val pngPalette: ByteArray by lazy {
        val img = BufferedImage(32, 24, BufferedImage.TYPE_BYTE_INDEXED)
        val src = picture(32, 24, 5)
        for (y in 0 until 24) for (x in 0 until 32) img.setRGB(x, y, src.getRGB(x, y))
        // ImageIO writes PLTE; add a tRNS for the palette ourselves.
        splicePng(png(img).let { p -> p }, emptyList()).let { insertBeforeIdat(it, chunk("tRNS", ByteArray(4) { 0x80.toByte() })) }
    }
    val pngGrey16: ByteArray by lazy {
        val img = BufferedImage(24, 20, BufferedImage.TYPE_USHORT_GRAY)
        val r = img.raster
        val rnd = Random(6)
        for (y in 0 until 20) for (x in 0 until 24) r.setSample(x, y, 0, (x * 2000 + rnd.nextInt(1000)) and 0xFFFF)
        png(img)
    }

    fun insertBeforeIdat(png: ByteArray, c: ByteArray): ByteArray {
        val w = TestPngWalker.walk(png)
        val idat = w.chunks.first { it.type == "IDAT" }.at
        return png.copyOfRange(0, idat) + c + png.copyOfRange(idat, png.size)
    }

    fun text(keyword: String, value: String) = chunk("tEXt", a(keyword + "\u0000" + value))
    fun itxtXmp(compressed: Boolean): ByteArray {
        val packet = "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF><rdf:Description exif:GPSLatitude=\"${Planted.GPS}\" xmp:CreatorTool=\"${Planted.SOFTWARE}\"/></rdf:RDF></x:xmpmeta>".toByteArray(Charsets.UTF_8)
        val body = if (compressed) deflate(packet) else packet
        return chunk("iTXt", a("XML:com.adobe.xmp\u0000") + byteArrayOf(if (compressed) 1 else 0, 0, 0, 0) + body)
    }

    fun exifChunk(tiff: ByteArray) = chunk("eXIf", tiff)

    fun pngFixtures(): List<Fixture> {
        val allText = listOf(
            text("Author", Planted.AUTHOR), text("Copyright", Planted.AUTHOR), text("Creation Time", Planted.DATE), text("Software", Planted.SOFTWARE),
            text("Comment", Planted.COMMENT), text("Description", Planted.COMMENT), text("Title", Planted.COMMENT),
        )
        val iccp = chunk("iCCP", a("sRGB IEC61966-2.1\u0000") + byteArrayOf(0) + deflate(icc))
        val tIme = chunk("tIME", byteArrayOf(0x07, 0xD1.toByte(), 2, 3, 4, 5, 6))
        val bkgd = chunk("bKGD", byteArrayOf(0, 1, 0, 2, 0, 3))
        val priv = chunk("prVt", a(Planted.COMMENT))
        val cabx = chunk("caBX", a("jumb c2pa " + Planted.C2PA))
        val gm = listOf(chunk("gmAP", ByteArray(4)), chunk("gdAT", ByteArray(4)))
        return listOf(
            Fixture("png-rgb-bare", pngRgb, emptySet(), decodable = true),
            Fixture("png-rgba-bare", pngRgba, emptySet(), decodable = true),
            Fixture("png-palette-trns", pngPalette, emptySet(), decodable = true),
            Fixture("png-grey16", pngGrey16, emptySet(), decodable = true),
            Fixture(
                "png-rgb-everything",
                splicePng(pngRgb, listOf(iccp, exifChunk(TestTiff.full(false, 1)), tIme, bkgd) + allText + listOf(itxtXmp(false), itxtXmp(true), cabx) + gm, listOf(priv), tail = a("TRAILING " + Planted.COMMENT)),
                FULL_TIFF_KINDS + setOf(MetaKind.XMP, MetaKind.CONTENT_CREDENTIALS, MetaKind.HDR_GAIN_MAP, MetaKind.OTHER, MetaKind.OTHER_EMBEDDED),
                decodable = true, colourProfile = true,
            ),
            Fixture(
                "png-fabricated-full",
                PngFixtures.withMeta(pngRgba, FabricatedMeta.FULL),
                FabricatedMeta.FULL.expectedKindsFor(com.highsierralabs.photobench.core.model.PictureFormat.PNG), decodable = true,
            ),
            Fixture("png-exif-o6", splicePng(pngRgb, listOf(exifChunk(TestTiff.orientationOnly(true, 6)))), setOf(MetaKind.ORIENTATION), orientation = 6, decodable = true),
            Fixture("png-exif-o1", splicePng(pngRgb, listOf(exifChunk(TestTiff.orientationOnly(true, 1)))), setOf(MetaKind.OTHER), orientation = 1, decodable = true),
            Fixture("png-apng", apng(), setOf(MetaKind.COMMENTS)),
        )
    }

    /** A hand-built APNG: acTL, the default image as fcTL+IDAT, a second frame as fcTL+fdAT built from the IDAT data. */
    fun apng(): ByteArray {
        val w = TestPngWalker.walk(pngRgb)
        val ihdr = w.chunks[0]
        val idat = w.chunks.filter { it.type == "IDAT" }.fold(ByteArray(0)) { acc, c -> acc + c.data }
        fun be32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
        fun fctl(seq: Int) = chunk("fcTL", be32(seq) + be32(40) + be32(30) + be32(0) + be32(0) + byteArrayOf(0, 1, 0, 10, 0, 0))
        val o = ByteArrayOutputStream()
        o.write(pngRgb, 0, 8)
        o.write(chunk("IHDR", ihdr.data))
        o.write(chunk("acTL", be32(2) + be32(0)))
        o.write(text("Comment", Planted.COMMENT))
        o.write(fctl(0))
        o.write(chunk("IDAT", idat))
        o.write(fctl(1))
        o.write(chunk("fdAT", be32(2) + idat))
        o.write(chunk("IEND", ByteArray(0)))
        return o.toByteArray()
    }

    // ------------------------------------------------------------------ WebP

    fun webpChunk(fourcc: String, data: ByteArray): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(a(fourcc)); o.write(le32(data.size)); o.write(data)
        if (data.size % 2 == 1) o.write(0)
        return o.toByteArray()
    }

    fun le32(v: Int) = byteArrayOf(v.toByte(), (v ushr 8).toByte(), (v ushr 16).toByte(), (v ushr 24).toByte())

    fun riff(vararg chunks: ByteArray, tail: ByteArray = ByteArray(0)): ByteArray {
        val body = chunks.fold(a("WEBP")) { acc, c -> acc + c }
        return a("RIFF") + le32(body.size) + body + tail
    }

    /** A synthetic VP8L payload: signature 0x2F, 14-bit width-1 and height-1, then seeded bytes (odd length on purpose). */
    fun vp8l(w: Int, h: Int, seed: Int, n: Int = 301): ByteArray {
        val bits = (w - 1) or ((h - 1) shl 14)
        return byteArrayOf(0x2F, bits.toByte(), (bits ushr 8).toByte(), (bits ushr 16).toByte(), (bits ushr 24).toByte()) + Random(seed).nextBytes(n)
    }

    /** A synthetic VP8 key frame: frame tag, start code 9D 01 2A, 14-bit sizes, then seeded bytes. */
    fun vp8(w: Int, h: Int, seed: Int, n: Int = 400): ByteArray =
        byteArrayOf(0x50, 0x0B, 0x00, 0x9D.toByte(), 0x01, 0x2A, w.toByte(), (w ushr 8).toByte(), h.toByte(), (h ushr 8).toByte()) + Random(seed).nextBytes(n)

    fun vp8x(flags: Int, w: Int, h: Int): ByteArray =
        webpChunk("VP8X", byteArrayOf(flags.toByte(), 0, 0, 0, (w - 1).toByte(), ((w - 1) ushr 8).toByte(), 0, (h - 1).toByte(), ((h - 1) ushr 8).toByte(), 0))

    fun webpExif(tiff: ByteArray, prefix: Boolean) = webpChunk("EXIF", if (prefix) a("Exif\u0000\u0000") + tiff else tiff)
    fun webpXmp() = webpChunk("XMP ", a("<x:xmpmeta><rdf:Description exif:GPSLongitude=\"${Planted.GPS}\" xmp:CreateDate=\"${Planted.DATE}\"/></x:xmpmeta>"))

    fun webpFixtures(): List<Fixture> {
        val img = webpChunk("VP8L", vp8l(40, 30, 7))
        val lossy = webpChunk("VP8 ", vp8(40, 30, 8))
        val alph = webpChunk("ALPH", Random(11).nextBytes(77))
        fun anmf(seed: Int) = webpChunk("ANMF", ByteArray(16) { 0 } + webpChunk("VP8L", vp8l(20, 20, seed, 120)))
        return listOf(
            Fixture("webp-simple-lossless", riff(img), emptySet()),
            Fixture("webp-simple-lossy", riff(lossy), emptySet()),
            Fixture(
                "webp-extended-everything",
                riff(vp8x(0x20 or 0x10 or 0x08 or 0x04, 40, 30), webpChunk("ICCP", icc), alph, lossy, webpExif(TestTiff.full(false, 1), true), webpXmp(),
                    webpChunk("C2PA", a("jumb c2pa " + Planted.C2PA)), webpChunk("zzzz", a(Planted.COMMENT + "x")), tail = a("TAIL " + Planted.COMMENT)),
                FULL_TIFF_KINDS + setOf(MetaKind.XMP, MetaKind.CONTENT_CREDENTIALS, MetaKind.OTHER, MetaKind.OTHER_EMBEDDED), colourProfile = true,
            ),
            Fixture(
                "webp-fabricated-full",
                WebpFixtures.container(img, 40, 30, FabricatedMeta.FULL, icc),
                // expectedKindsFor(WEBP) leaves HDR_GAIN_MAP out, but the XMP packet WebpFixtures writes for FULL carries the
                // hdrgm: namespace, which the plan's XMP hints report as HDR_GAIN_MAP (reported to T00, see the plan's section 9).
                FabricatedMeta.FULL.expectedKindsFor(com.highsierralabs.photobench.core.model.PictureFormat.WEBP) + MetaKind.HDR_GAIN_MAP, colourProfile = true,
            ),
            Fixture(
                "webp-animated",
                riff(vp8x(0x02 or 0x08, 40, 30), webpChunk("ANIM", ByteArray(6)), anmf(21), anmf(22), webpExif(TestTiff.orientationOnly(true, 1), false)),
                setOf(MetaKind.OTHER),
            ),
            Fixture("webp-exif-o6", riff(vp8x(0x08, 40, 30), img, webpExif(TestTiff.orientationOnly(false, 6), false)), setOf(MetaKind.ORIENTATION), orientation = 6),
            Fixture("webp-exif-o8-prefixed", riff(vp8x(0x08, 40, 30), img, webpExif(TestTiff.orientationOnly(true, 8), true)), setOf(MetaKind.ORIENTATION), orientation = 8),
        )
    }

    fun all(): List<Fixture> = jpegFixtures() + pngFixtures() + webpFixtures()

    fun fixtureNamed(n: String): ByteArray = all().first { it.name == n }.bytes

    fun crc(b: ByteArray): Long = CRC32().apply { update(b) }.value
}
