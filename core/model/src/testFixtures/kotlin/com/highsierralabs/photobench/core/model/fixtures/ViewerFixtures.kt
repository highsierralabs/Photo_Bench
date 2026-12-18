package com.highsierralabs.photobench.core.model.fixtures

import com.highsierralabs.photobench.core.model.BlockKind
import com.highsierralabs.photobench.core.model.MetaBlock
import com.highsierralabs.photobench.core.model.MetaField
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.MetaListing
import com.highsierralabs.photobench.core.model.MetadataLister
import com.highsierralabs.photobench.core.model.PictureFormat
import java.io.InputStream
import java.util.Collections
import kotlin.math.abs

/**
 * (v1.1, OUT-8) The values planted in the metadata viewer's fixtures ([ViewerFixtures]). Fabricated, recognisable, and
 * distinct from [Planted] (the OUT-4 markers). Every string starts with [PREFIX], so a check can search a log for
 * [STRINGS] and know any hit is a leak. Numbers are chosen to print exactly (no rounding in a correct formatter).
 */
object ViewerPlanted {
    const val PREFIX: String = "PB-VIEW-"

    // LOCATION: 12 deg 30 min N, 140 deg 15 min W (open Pacific), 1234.5 m above sea level.
    const val GPS_LATITUDE: Double = 12.5
    const val GPS_LONGITUDE: Double = -140.25
    const val GPS_ALTITUDE_M: Double = 1234.5

    // CAMERA
    const val MAKE: String = "PB-VIEW-MAKE TestCam"
    const val MODEL: String = "PB-VIEW-MODEL T-2"
    const val LENS_MODEL: String = "PB-VIEW-LENS Wide"

    // DATES (EXIF form; a viewer may show '-' for ':' in the date part)
    const val DATE_TIME: String = "2002:03:04 05:06:07"
    const val DATE_TIME_ORIGINAL: String = "2002:03:04 05:06:01"
    const val OFFSET_TIME: String = "+05:45"
    const val OFFSET_TIME_ORIGINAL: String = "-03:30"
    /** PNG tIME: 2002-03-04 05:06:08 UTC. */
    const val PNG_TIME: String = "2002:03:04 05:06:08"

    // CAPTURE: 1/250 s, f/2.8, ISO 640, 4.35 mm
    const val EXPOSURE_TIME_S: Double = 0.004
    const val F_NUMBER: Double = 2.8
    const val ISO: Int = 640
    const val FOCAL_LENGTH_MM: Double = 4.35

    // IDENTITY
    const val BODY_SERIAL: String = "PB-VIEW-SERIAL-0042"
    const val CAMERA_OWNER: String = "PB-VIEW-OWNER Test Owner"
    const val ARTIST: String = "PB-VIEW-ARTIST Test Artist"
    const val COPYRIGHT: String = "PB-VIEW-COPYRIGHT Test Holder"

    // SOFTWARE
    const val SOFTWARE: String = "PB-VIEW-SOFTWARE TestEdit 2.0"

    // EXIF_OTHER: ColorSpace 1 (sRGB) and a private tag no reader knows
    const val COLOR_SPACE: Int = 1
    const val UNKNOWN_TAG: Int = 0xBEEF
    const val UNKNOWN_TAG_KEY: String = "0xBEEF"
    const val UNKNOWN_TAG_VALUE: String = "PB-VIEW-UNKNOWN-TAG"

    // Blocks
    /** The maker note's bytes start with this text, then zeros to [MAKER_NOTE_BYTES]. */
    const val MAKER_NOTE_TEXT: String = "PB-VIEW-MAKERNOTE"
    const val MAKER_NOTE_BYTES: Int = 64
    /** In the C2PA (JUMBF) block's JSON box. */
    const val C2PA: String = "PB-VIEW-C2PA"
    /** In the COM segment of the structural thumbnail used when no thumbnail JPEG is given. */
    const val THUMBNAIL: String = "PB-VIEW-THUMB"

    // IPTC (JPEG APP13)
    const val IPTC_CAPTION: String = "PB-VIEW-IPTC-CAPTION"
    val IPTC_KEYWORDS: List<String> = listOf("PB-VIEW-KEYWORD-ONE", "PB-VIEW-KEYWORD-TWO")
    const val IPTC_BYLINE: String = "PB-VIEW-IPTC-BYLINE"

    // COMMENTS
    const val JPEG_COMMENT: String = "PB-VIEW-COMMENT"
    const val PNG_TEXT_COMMENT: String = "PB-VIEW-PNG-TEXT"
    const val PNG_ZTXT_DESCRIPTION: String = "PB-VIEW-PNG-ZTXT"
    const val PNG_ITXT_TITLE: String = "PB-VIEW-PNG-ITXT"

    // XMP
    const val XMP_DESCRIPTION: String = "PB-VIEW-XMP-DESCRIPTION"
    const val XMP_CREATOR: String = "PB-VIEW-XMP-CREATOR"

    /** Every planted string (the dates included), for a check that no value reaches a log. */
    val STRINGS: List<String> = listOf(
        MAKE, MODEL, LENS_MODEL, DATE_TIME, DATE_TIME_ORIGINAL, PNG_TIME, BODY_SERIAL, CAMERA_OWNER, ARTIST, COPYRIGHT, SOFTWARE,
        UNKNOWN_TAG_VALUE, MAKER_NOTE_TEXT, C2PA, THUMBNAIL, IPTC_CAPTION, IPTC_BYLINE, JPEG_COMMENT, PNG_TEXT_COMMENT,
        PNG_ZTXT_DESCRIPTION, PNG_ITXT_TITLE, XMP_DESCRIPTION, XMP_CREATOR,
    ) + IPTC_KEYWORDS

    /** A listing that carries exactly [file]'s planted fields and blocks (each field's value its [PlantedField.sample]): what a fake lister returns. */
    fun listing(file: ViewerFile): MetaListing = MetaListing(
        file.format,
        file.fields.map { MetaField(it.group, it.key, it.key, it.sample) },
        file.blocks.map { MetaBlock(it.kind, it.kind.name.lowercase().replace('_', ' '), it.bytes) },
    )
}

/**
 * One planted value as a correct listing must show it: a field in [group] with [key] (MetaField's key rules) whose value
 * [accepts]. [sample] is one value that is accepted (what [ViewerPlanted.listing] shows). [toString] names group and key only.
 */
class PlantedField(val group: MetaGroup, val key: String, val sample: String, private val predicate: (String) -> Boolean) {
    fun accepts(value: String): Boolean = predicate(value)

    /** Whether [listing] has a field of this group and key with an accepted value. */
    fun foundIn(listing: MetaListing): Boolean = listing.fields.any { it.group == group && it.key == key && predicate(it.value) }

    override fun toString(): String = "PlantedField($group, $key)"

    companion object {
        private val NUMBER = Regex("""[-−]?\d+(?:\.\d+)?(?:/\d+(?:\.\d+)?)?""")

        /** The numbers in a display string; "a/b" counts as a divided by b, U+2212 as a minus. */
        fun numbersIn(s: String): List<Double> = NUMBER.findAll(s).mapNotNull { m ->
            val t = m.value.replace('−', '-')
            val parts = t.split('/')
            val a = parts[0].toDoubleOrNull() ?: return@mapNotNull null
            if (parts.size == 2) parts[1].toDoubleOrNull()?.takeIf { it != 0.0 }?.let { a / it } else a
        }.toList()

        /** The value contains [text]. */
        fun text(group: MetaGroup, key: String, text: String): PlantedField = PlantedField(group, key, text) { it.contains(text) }

        /** A number in the value equals [x] within 1e-6 (a fraction a/b is read as a number). */
        fun number(group: MetaGroup, key: String, x: Double): PlantedField =
            PlantedField(group, key, if (x == Math.rint(x)) x.toLong().toString() else x.toString()) { v -> numbersIn(v).any { abs(it - x) <= 1e-6 } }

        /** The value holds the EXIF date [date] ("yyyy:MM:dd HH:mm:ss"), with ':' or '-' in the date part and ' ' or 'T' between. */
        fun date(group: MetaGroup, key: String, date: String): PlantedField = PlantedField(group, key, date) { v ->
            v.replace('-', ':').replace('T', ' ').contains(date)
        }

        /** The value contains [name] (case ignored) or the number [code]: a known enum shown by name or by number. */
        fun named(group: MetaGroup, key: String, name: String, code: Int): PlantedField = PlantedField(group, key, name) { v ->
            v.contains(name, ignoreCase = true) || numbersIn(v).any { it == code.toDouble() }
        }
    }
}

/** A block a correct listing shows as present: one of [kind] with exactly [bytes] (MetaBlock's rules). */
data class PlantedBlock(val kind: BlockKind, val bytes: Long)

/** A viewer fixture and what a correct listing of it shows. */
class ViewerFile(val format: PictureFormat, val bytes: ByteArray, val fields: List<PlantedField>, val blocks: List<PlantedBlock>) {
    /**
     * What [listing] lacks, one line each, naming group and key (or block kind and size), never a value: a planted field not
     * found in its group with an accepted value, a planted block not present at its size, or the wrong format. Empty when
     * the listing shows everything planted (it may show more).
     */
    fun missingFrom(listing: MetaListing): List<String> = buildList {
        if (listing.format != format) add("format ${listing.format}, expected $format")
        for (f in fields) if (!f.foundIn(listing)) add("field ${f.group} ${f.key}")
        for (b in blocks) if (listing.blocks.none { it.kind == b.kind && it.bytes == b.bytes }) add("block ${b.kind} of ${b.bytes} bytes")
    }

    override fun toString(): String = "ViewerFile($format, ${bytes.size} bytes, ${fields.size} fields, ${blocks.size} blocks)"
}

/** A fake lister: answers with [answer] for each call's format, after opening and closing the stream once. Records the formats. */
class FixedMetadataLister(private val answer: (PictureFormat) -> MetaListing) : MetadataLister {
    constructor(listing: MetaListing) : this({ listing })

    private val list = Collections.synchronizedList(ArrayList<PictureFormat>())
    val calls: List<PictureFormat> get() = synchronized(list) { list.toList() }

    override fun list(open: () -> InputStream, format: PictureFormat): MetaListing {
        list += format
        open().use { it.read() }
        return answer(format)
    }
}

/**
 * (v1.1, OUT-8) Pictures carrying a fabricated value in every group the metadata viewer shows ([ViewerPlanted]), each with
 * what a correct listing shows ([ViewerFile]). The image data of the base is untouched. Pure: JVM tests pass a base made
 * with ImageIO (or an opaque WebP image chunk); `testing`'s `Fixtures.viewer(format)` passes the card.
 *
 * The EXIF block (TIFF, little-endian, the writer of [Payloads]): IFD0 Make, Model, Software, DateTime, Artist, Copyright;
 * the Exif IFD ExposureTime 1/250, FNumber 28/10, PhotographicSensitivity 640, ExifVersion 0232, DateTimeOriginal,
 * OffsetTime, OffsetTimeOriginal, FocalLength 435/100, MakerNote (64 bytes), ColorSpace 1, CameraOwnerName, BodySerialNumber,
 * LensModel, the private tag 0xBEEF (ASCII); the GPS IFD GPSVersionID 2.3.0.0, N 12/1 30/1 0/1, W 140/1 15/1 0/1,
 * GPSAltitudeRef 0, GPSAltitude 12345/10; IFD1 a JPEG thumbnail.
 */
object ViewerFixtures {
    const val XMP_ID: String = JpegFixtures.XMP_ID

    /** The structural thumbnail (SOI, a COM with [ViewerPlanted.THUMBNAIL], EOI) used when none is given; not decodable. */
    val defaultThumbnail: ByteArray =
        Out().be16(0xFFD8).be16(0xFFFE).be16(2 + ViewerPlanted.THUMBNAIL.length).ascii(ViewerPlanted.THUMBNAIL).be16(0xFFD9).toByteArray()

    /** The maker note's bytes: [ViewerPlanted.MAKER_NOTE_TEXT] then zeros to [ViewerPlanted.MAKER_NOTE_BYTES]. */
    val makerNote: ByteArray = ascii(ViewerPlanted.MAKER_NOTE_TEXT).copyOf(ViewerPlanted.MAKER_NOTE_BYTES)

    /** The EXIF fields every format carries, in display-group order. */
    private fun exifFields(): List<PlantedField> = with(PlantedField) {
        listOf(
            number(MetaGroup.LOCATION, "GPSLatitude", ViewerPlanted.GPS_LATITUDE),
            number(MetaGroup.LOCATION, "GPSLongitude", ViewerPlanted.GPS_LONGITUDE),
            number(MetaGroup.LOCATION, "GPSAltitude", ViewerPlanted.GPS_ALTITUDE_M),
            text(MetaGroup.CAMERA, "Make", ViewerPlanted.MAKE),
            text(MetaGroup.CAMERA, "Model", ViewerPlanted.MODEL),
            text(MetaGroup.CAMERA, "LensModel", ViewerPlanted.LENS_MODEL),
            date(MetaGroup.DATES, "DateTime", ViewerPlanted.DATE_TIME),
            date(MetaGroup.DATES, "DateTimeOriginal", ViewerPlanted.DATE_TIME_ORIGINAL),
            text(MetaGroup.DATES, "OffsetTime", ViewerPlanted.OFFSET_TIME),
            text(MetaGroup.DATES, "OffsetTimeOriginal", ViewerPlanted.OFFSET_TIME_ORIGINAL),
            number(MetaGroup.CAPTURE, "ExposureTime", ViewerPlanted.EXPOSURE_TIME_S),
            number(MetaGroup.CAPTURE, "FNumber", ViewerPlanted.F_NUMBER),
            number(MetaGroup.CAPTURE, "PhotographicSensitivity", ViewerPlanted.ISO.toDouble()),
            number(MetaGroup.CAPTURE, "FocalLength", ViewerPlanted.FOCAL_LENGTH_MM),
            text(MetaGroup.IDENTITY, "BodySerialNumber", ViewerPlanted.BODY_SERIAL),
            text(MetaGroup.IDENTITY, "CameraOwnerName", ViewerPlanted.CAMERA_OWNER),
            text(MetaGroup.IDENTITY, "Artist", ViewerPlanted.ARTIST),
            text(MetaGroup.IDENTITY, "Copyright", ViewerPlanted.COPYRIGHT),
            text(MetaGroup.SOFTWARE, "Software", ViewerPlanted.SOFTWARE),
            named(MetaGroup.EXIF_OTHER, "ColorSpace", "sRGB", ViewerPlanted.COLOR_SPACE),
            text(MetaGroup.EXIF_OTHER, ViewerPlanted.UNKNOWN_TAG_KEY, ViewerPlanted.UNKNOWN_TAG_VALUE),
        )
    }

    private fun xmpFields(): List<PlantedField> = listOf(
        PlantedField.text(MetaGroup.XMP, "XMP", ViewerPlanted.XMP_DESCRIPTION),
        PlantedField.text(MetaGroup.XMP, "XMP", ViewerPlanted.XMP_CREATOR),
    )

    private fun exifBlocks(thumb: ByteArray): List<PlantedBlock> = listOf(
        PlantedBlock(BlockKind.MAKER_NOTES, ViewerPlanted.MAKER_NOTE_BYTES.toLong()),
        PlantedBlock(BlockKind.THUMBNAIL, thumb.size.toLong()),
    )

    /** The EXIF block's TIFF bytes (no "Exif\0\0" header), with [thumb] as the IFD1 thumbnail. */
    fun exifTiff(thumb: ByteArray = defaultThumbnail): ByteArray = with(Payloads) {
        val ifd0 = mutableListOf(
            asciiEntry(0x010F, ViewerPlanted.MAKE),
            asciiEntry(0x0110, ViewerPlanted.MODEL),
            asciiEntry(0x0131, ViewerPlanted.SOFTWARE),
            asciiEntry(0x0132, ViewerPlanted.DATE_TIME),
            asciiEntry(0x013B, ViewerPlanted.ARTIST),
            asciiEntry(0x8298, ViewerPlanted.COPYRIGHT),
        )
        val exifPtr = longEntry(0x8769, 0).also { ifd0 += it }
        val gpsPtr = longEntry(0x8825, 0).also { ifd0 += it }
        val exif = mutableListOf(
            rationals(0x829A, 1, 250),
            rationals(0x829D, 28, 10),
            shortEntry(0x8827, ViewerPlanted.ISO),
            Payloads.Entry(0x9000, UNDEFINED, 4, ascii("0232")),
            asciiEntry(0x9003, ViewerPlanted.DATE_TIME_ORIGINAL),
            asciiEntry(0x9010, ViewerPlanted.OFFSET_TIME),
            asciiEntry(0x9011, ViewerPlanted.OFFSET_TIME_ORIGINAL),
            rationals(0x920A, 435, 100),
            Payloads.Entry(0x927C, UNDEFINED, makerNote.size, makerNote),
            shortEntry(0xA001, ViewerPlanted.COLOR_SPACE),
            asciiEntry(0xA430, ViewerPlanted.CAMERA_OWNER),
            asciiEntry(0xA431, ViewerPlanted.BODY_SERIAL),
            asciiEntry(0xA434, ViewerPlanted.LENS_MODEL),
            asciiEntry(ViewerPlanted.UNKNOWN_TAG, ViewerPlanted.UNKNOWN_TAG_VALUE),
        )
        val gps = mutableListOf(
            Payloads.Entry(0x0000, BYTE, 4, byteArrayOf(2, 3, 0, 0)),
            asciiEntry(0x0001, "N"),
            rationals(0x0002, 12, 1, 30, 1, 0, 1),
            asciiEntry(0x0003, "W"),
            rationals(0x0004, 140, 1, 15, 1, 0, 1),
            Payloads.Entry(0x0005, BYTE, 1, byteArrayOf(0)),
            rationals(0x0006, 12345, 10),
        )
        val thumbPtr = longEntry(0x0201, 0)
        val ifd1 = mutableListOf(shortEntry(0x0103, 6), thumbPtr, longEntry(0x0202, thumb.size.toLong()))
        ifd0.sortBy { it.tag }; exif.sortBy { it.tag }; gps.sortBy { it.tag }; ifd1.sortBy { it.tag }
        val off0 = 8
        val offExif = off0 + ifdSize(ifd0)
        val offGps = offExif + ifdSize(exif)
        val offIfd1 = offGps + ifdSize(gps)
        val offThumb = offIfd1 + ifdSize(ifd1)
        exifPtr.data = Out().le32(offExif.toLong()).toByteArray()
        gpsPtr.data = Out().le32(offGps.toLong()).toByteArray()
        thumbPtr.data = Out().le32(offThumb.toLong()).toByteArray()
        val o = Out().ascii("II").le16(42).le32(off0.toLong())
        writeIfd(o, ifd0, off0, offIfd1)
        writeIfd(o, exif, offExif, 0)
        writeIfd(o, gps, offGps, 0)
        writeIfd(o, ifd1, offIfd1, 0)
        o.bytes(thumb)
        o.toByteArray()
    }

    /** The XMP packet: dc:description and dc:creator. */
    fun xmpPacket(): String =
        "<?xpacket begin=\"﻿\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>" +
            "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">" +
            "<rdf:Description rdf:about=\"\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\">" +
            "<dc:description><rdf:Alt><rdf:li xml:lang=\"x-default\">${ViewerPlanted.XMP_DESCRIPTION}</rdf:li></rdf:Alt></dc:description>" +
            "<dc:creator><rdf:Seq><rdf:li>${ViewerPlanted.XMP_CREATOR}</rdf:li></rdf:Seq></dc:creator>" +
            "</rdf:Description></rdf:RDF></x:xmpmeta><?xpacket end=\"w\"?>"

    /** IPTC-IIM: 2:120 caption, 2:25 keywords (two datasets), 2:80 by-line. */
    fun iptcIim(): ByteArray {
        val o = Out()
        fun ds(n: Int, s: String) { val b = ascii(s); o.u8(0x1C).u8(0x02).u8(n).be16(b.size).bytes(b) }
        ds(120, ViewerPlanted.IPTC_CAPTION)
        for (k in ViewerPlanted.IPTC_KEYWORDS) ds(25, k)
        ds(80, ViewerPlanted.IPTC_BYLINE)
        return o.toByteArray()
    }

    /**
     * [base] (a JPEG) with, right after SOI: APP1 Exif, APP1 XMP, APP11 "JP" (C2PA JUMBF), APP13 Photoshop/IPTC, COM; then
     * the rest of base unchanged. [thumbnailJpeg] is the IFD1 thumbnail ([defaultThumbnail] when null).
     * Planted: every EXIF field, XMP, IPTC (IPTC:2:120, IPTC:2:25 twice, IPTC:2:80), COM; blocks content credentials (the APP11
     * segment, marker to end), maker notes, thumbnail.
     */
    fun jpeg(base: ByteArray, thumbnailJpeg: ByteArray? = null): ViewerFile {
        require(base.size >= 4 && (base[0].toInt() and 0xFF) == 0xFF && (base[1].toInt() and 0xFF) == 0xD8) { "not a JPEG" }
        val thumb = thumbnailJpeg ?: defaultThumbnail
        val app11 = JpegFixtures.segment(0xEB, Out().ascii("JP").be16(1).be32(1).bytes(Payloads.jumbfC2pa(ViewerPlanted.C2PA)).toByteArray())
        val iim = iptcIim()
        val ps = Out().bytes(asciiZ("Photoshop 3.0")).ascii("8BIM").be16(0x0404).be16(0).be32(iim.size.toLong()).bytes(iim)
        if (iim.size % 2 == 1) ps.u8(0)
        val bytes = Out().u8(0xFF).u8(0xD8)
            .bytes(JpegFixtures.segment(0xE1, Out().ascii("Exif").u8(0).u8(0).bytes(exifTiff(thumb)).toByteArray()))
            .bytes(JpegFixtures.segment(0xE1, Out().bytes(asciiZ(XMP_ID)).bytes(xmpPacket().toByteArray(Charsets.UTF_8)).toByteArray()))
            .bytes(app11)
            .bytes(JpegFixtures.segment(0xED, ps.toByteArray()))
            .bytes(JpegFixtures.segment(0xFE, ascii(ViewerPlanted.JPEG_COMMENT)))
            .bytes(base, 2, base.size - 2)
            .toByteArray()
        val fields = exifFields() + xmpFields() + listOf(
            PlantedField.text(MetaGroup.IPTC, "IPTC:2:120", ViewerPlanted.IPTC_CAPTION),
            PlantedField.text(MetaGroup.IPTC, "IPTC:2:25", ViewerPlanted.IPTC_KEYWORDS[0]),
            PlantedField.text(MetaGroup.IPTC, "IPTC:2:25", ViewerPlanted.IPTC_KEYWORDS[1]),
            PlantedField.text(MetaGroup.IPTC, "IPTC:2:80", ViewerPlanted.IPTC_BYLINE),
            PlantedField.text(MetaGroup.COMMENTS, "COM", ViewerPlanted.JPEG_COMMENT),
        )
        val blocks = listOf(PlantedBlock(BlockKind.CONTENT_CREDENTIALS, app11.size.toLong())) + exifBlocks(thumb)
        return ViewerFile(PictureFormat.JPEG, bytes, fields, blocks)
    }

    /**
     * [base] (a PNG) with, before the first IDAT: eXIf (the EXIF block, structural thumbnail), tIME (2002-03-04 05:06:08),
     * iTXt XMP, tEXt "Comment", zTXt "Description", iTXt "Title" (uncompressed); the rest unchanged.
     */
    fun png(base: ByteArray): ViewerFile {
        val sig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        require(base.size > 8 && sig.indices.all { base[it] == sig[it] }) { "not a PNG" }
        var at = 8
        var idat = -1
        while (at + 8 <= base.size) {
            val len = be32(base, at).toInt()
            if (String(base, at + 4, 4, Charsets.ISO_8859_1) == "IDAT") { idat = at; break }
            at += 12 + len
        }
        require(idat > 0) { "no IDAT" }
        val thumb = defaultThumbnail
        fun itxt(keyword: String, text: ByteArray) = Out().bytes(asciiZ(keyword)).u8(0).u8(0).u8(0).u8(0).bytes(text).toByteArray()
        val bytes = Out().bytes(base, 0, idat)
            .bytes(PngFixtures.chunk("eXIf", exifTiff(thumb)))
            .bytes(PngFixtures.chunk("tIME", Out().be16(2002).u8(3).u8(4).u8(5).u8(6).u8(8).toByteArray()))
            .bytes(PngFixtures.chunk("iTXt", itxt("XML:com.adobe.xmp", xmpPacket().toByteArray(Charsets.UTF_8))))
            .bytes(PngFixtures.chunk("tEXt", Out().bytes(asciiZ("Comment")).ascii(ViewerPlanted.PNG_TEXT_COMMENT).toByteArray()))
            .bytes(PngFixtures.chunk("zTXt", Out().bytes(asciiZ("Description")).u8(0).bytes(PngFixtures.deflate(ascii(ViewerPlanted.PNG_ZTXT_DESCRIPTION))).toByteArray()))
            .bytes(PngFixtures.chunk("iTXt", itxt("Title", ViewerPlanted.PNG_ITXT_TITLE.toByteArray(Charsets.UTF_8))))
            .bytes(base, idat, base.size - idat)
            .toByteArray()
        val fields = exifFields() + xmpFields() + listOf(
            PlantedField.date(MetaGroup.DATES, "PNG:tIME", ViewerPlanted.PNG_TIME),
            PlantedField.text(MetaGroup.COMMENTS, "PNG:tEXt:Comment", ViewerPlanted.PNG_TEXT_COMMENT),
            PlantedField.text(MetaGroup.COMMENTS, "PNG:zTXt:Description", ViewerPlanted.PNG_ZTXT_DESCRIPTION),
            PlantedField.text(MetaGroup.COMMENTS, "PNG:iTXt:Title", ViewerPlanted.PNG_ITXT_TITLE),
        )
        return ViewerFile(PictureFormat.PNG, bytes, fields, exifBlocks(thumb))
    }

    /**
     * An extended WebP: VP8X (EXIF and XMP flags, alpha when an ALPH chunk is given), [imageChunk] (one or more complete
     * ALPH / "VP8 " / VP8L chunks) as given, then EXIF (the EXIF block, structural thumbnail) and "XMP ".
     */
    fun webp(imageChunk: ByteArray, width: Int, height: Int): ViewerFile {
        val thumb = defaultThumbnail
        var flags = 0x08 or 0x04
        if (WebpFixtures.containsChunk(imageChunk, "ALPH")) flags = flags or 0x10
        val body = Out().ascii("WEBP")
            .bytes(WebpFixtures.chunk("VP8X", Out().u8(flags).u8(0).u8(0).u8(0).le24(width - 1).le24(height - 1).toByteArray()))
            .bytes(imageChunk)
            .bytes(WebpFixtures.chunk("EXIF", exifTiff(thumb)))
            .bytes(WebpFixtures.chunk("XMP ", xmpPacket().toByteArray(Charsets.UTF_8)))
            .toByteArray()
        val bytes = Out().ascii("RIFF").le32(body.size.toLong()).bytes(body).toByteArray()
        return ViewerFile(PictureFormat.WEBP, bytes, exifFields() + xmpFields(), exifBlocks(thumb))
    }
}
