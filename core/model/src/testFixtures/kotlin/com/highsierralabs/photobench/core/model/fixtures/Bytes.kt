package com.highsierralabs.photobench.core.model.fixtures

import java.io.ByteArrayOutputStream

/** Small byte helpers shared by the fixture writers. */
internal class Out {
    private val b = ByteArrayOutputStream()
    val size: Int get() = b.size()
    fun u8(v: Int) = apply { b.write(v and 0xFF) }
    fun be16(v: Int) = apply { u8(v ushr 8); u8(v) }
    fun be32(v: Long) = apply { be16((v ushr 16).toInt()); be16(v.toInt()) }
    fun le16(v: Int) = apply { u8(v); u8(v ushr 8) }
    fun le24(v: Int) = apply { u8(v); u8(v ushr 8); u8(v ushr 16) }
    fun le32(v: Long) = apply { le16(v.toInt()); le16((v ushr 16).toInt()) }
    fun bytes(a: ByteArray) = apply { b.write(a, 0, a.size) }
    fun bytes(a: ByteArray, off: Int, len: Int) = apply { b.write(a, off, len) }
    fun ascii(s: String) = apply { bytes(s.toByteArray(Charsets.ISO_8859_1)) }
    fun toByteArray(): ByteArray = b.toByteArray()
}

internal fun ascii(s: String): ByteArray = s.toByteArray(Charsets.ISO_8859_1)
internal fun asciiZ(s: String): ByteArray = ascii(s + "\u0000")
internal fun be32(a: ByteArray, at: Int): Long =
    ((a[at].toLong() and 0xFF) shl 24) or ((a[at + 1].toLong() and 0xFF) shl 16) or ((a[at + 2].toLong() and 0xFF) shl 8) or (a[at + 3].toLong() and 0xFF)
internal fun le32(a: ByteArray, at: Int): Long =
    (a[at].toLong() and 0xFF) or ((a[at + 1].toLong() and 0xFF) shl 8) or ((a[at + 2].toLong() and 0xFF) shl 16) or ((a[at + 3].toLong() and 0xFF) shl 24)

/** A fabricated EXIF block (TIFF, little-endian) and the other metadata payloads, shared by the three formats. */
internal object Payloads {
    // Internal (not private) since v1.1, so ViewerFixtures writes its EXIF with the same code; nothing here changed otherwise.
    internal const val BYTE = 1
    internal const val ASCII = 2
    internal const val SHORT = 3
    internal const val LONG = 4
    internal const val RATIONAL = 5
    internal const val UNDEFINED = 7

    internal class Entry(val tag: Int, val type: Int, val count: Int, var data: ByteArray)

    internal fun asciiEntry(tag: Int, s: String) = asciiZ(s).let { Entry(tag, ASCII, it.size, it) }
    internal fun shortEntry(tag: Int, v: Int) = Entry(tag, SHORT, 1, Out().le16(v).toByteArray())
    internal fun longEntry(tag: Int, v: Long) = Entry(tag, LONG, 1, Out().le32(v).toByteArray())
    internal fun rationals(tag: Int, vararg nd: Long): Entry {
        val o = Out()
        for (x in nd) o.le32(x)
        return Entry(tag, RATIONAL, nd.size / 2, o.toByteArray())
    }

    internal fun ifdSize(entries: List<Entry>): Int =
        2 + 12 * entries.size + 4 + entries.sumOf { if (it.data.size > 4) (it.data.size + 1) and 1.inv() else 0 }

    /** The default EXIF thumbnail: a structural JPEG (SOI, a COM with the planted marker, EOI); not decodable. */
    val defaultThumbnail: ByteArray = Out().be16(0xFFD8).be16(0xFFFE).be16(2 + Planted.THUMBNAIL.length).ascii(Planted.THUMBNAIL).be16(0xFFD9).toByteArray()

    /** TIFF bytes (no "Exif\0\0" header). */
    fun exifTiff(meta: FabricatedMeta, thumbnailJpeg: ByteArray?): ByteArray {
        val ifd0 = mutableListOf<Entry>()
        if (meta.camera) {
            ifd0 += asciiEntry(0x010F, "TestCam")
            ifd0 += asciiEntry(0x0110, "T-1")
        }
        meta.orientation?.let { ifd0 += shortEntry(0x0112, it) }
        if (meta.software) ifd0 += asciiEntry(0x0131, Planted.SOFTWARE + " TestEdit 1.0")
        if (meta.dates) ifd0 += asciiEntry(0x0132, Planted.DATE)
        if (meta.author) ifd0 += asciiEntry(0x013B, Planted.AUTHOR + " A. Tester")
        // The Exif sub-IFD holds the dates and the camera serial; with neither, it is written only when IFD0 would
        // otherwise be empty (an EXIF block with nothing but its version: kind OTHER). Orientation alone stays alone.
        val wantsExifIfd = meta.dates || meta.camera || ifd0.isEmpty() && !meta.gps && !meta.thumbnail
        val exifPtr = longEntry(0x8769, 0)
        if (wantsExifIfd) ifd0 += exifPtr
        val gpsPtr = if (meta.gps) longEntry(0x8825, 0).also { ifd0 += it } else null

        val exif = mutableListOf<Entry>()
        exif += Entry(0x9000, UNDEFINED, 4, ascii("0232"))
        if (meta.dates) {
            exif += asciiEntry(0x9003, Planted.DATE)
            exif += asciiEntry(0x9004, Planted.DATE)
        }
        if (meta.camera) {
            exif += rationals(0x920A, 435, 100)
            exif += asciiEntry(0xA431, Planted.CAMERA)
        }

        val gps = mutableListOf<Entry>()
        if (meta.gps) {
            gps += Entry(0x0000, BYTE, 4, byteArrayOf(2, 3, 0, 0))
            gps += asciiEntry(0x0001, "N")
            gps += rationals(0x0002, 12, 1, 34, 1, 5678, 100)
            gps += asciiEntry(0x0003, "W")
            gps += rationals(0x0004, 123, 1, 45, 1, 1234, 100)
            val method = ascii("ASCII\u0000\u0000\u0000" + Planted.GPS)
            gps += Entry(0x001B, UNDEFINED, method.size, method)
        }

        val thumb = if (meta.thumbnail) (thumbnailJpeg ?: defaultThumbnail) else null
        val ifd1 = mutableListOf<Entry>()
        val thumbPtr = longEntry(0x0201, 0)
        if (thumb != null) {
            ifd1 += shortEntry(0x0103, 6)
            ifd1 += thumbPtr
            ifd1 += longEntry(0x0202, thumb.size.toLong())
        }

        ifd0.sortBy { it.tag }; exif.sortBy { it.tag }; gps.sortBy { it.tag }; ifd1.sortBy { it.tag }
        val off0 = 8
        val offExif = off0 + ifdSize(ifd0)
        val offGps = offExif + (if (wantsExifIfd) ifdSize(exif) else 0)
        val offIfd1 = offGps + (if (gps.isEmpty()) 0 else ifdSize(gps))
        val offThumb = offIfd1 + (if (ifd1.isEmpty()) 0 else ifdSize(ifd1))
        exifPtr.data = Out().le32(offExif.toLong()).toByteArray()
        gpsPtr?.data = Out().le32(offGps.toLong()).toByteArray()
        thumbPtr.data = Out().le32(offThumb.toLong()).toByteArray()

        val o = Out().ascii("II").le16(42).le32(off0.toLong())
        writeIfd(o, ifd0, off0, if (ifd1.isEmpty()) 0 else offIfd1)
        if (wantsExifIfd) writeIfd(o, exif, offExif, 0)
        if (gps.isNotEmpty()) writeIfd(o, gps, offGps, 0)
        if (ifd1.isNotEmpty()) writeIfd(o, ifd1, offIfd1, 0)
        if (thumb != null) o.bytes(thumb)
        return o.toByteArray()
    }

    internal fun writeIfd(o: Out, entries: List<Entry>, at: Int, next: Int) {
        check(o.size == at) { "TIFF layout: IFD at ${o.size}, expected $at" }
        var data = at + 2 + 12 * entries.size + 4
        o.le16(entries.size)
        for (e in entries) {
            o.le16(e.tag).le16(e.type).le32(e.count.toLong())
            if (e.data.size <= 4) {
                o.bytes(e.data)
                repeat(4 - e.data.size) { o.u8(0) }
            } else {
                o.le32(data.toLong())
                data += (e.data.size + 1) and 1.inv()
            }
        }
        o.le32(next.toLong())
        for (e in entries) if (e.data.size > 4) {
            o.bytes(e.data)
            if (e.data.size % 2 == 1) o.u8(0)
        }
    }

    fun xmpPacket(meta: FabricatedMeta): String {
        val hdr = if (meta.gainMapMetadata) " xmlns:hdrgm=\"http://ns.adobe.com/hdr-gain-map/1.0/\" hdrgm:Version=\"1.0\"" else ""
        val ext = if (meta.extendedXmp) " xmlns:xmpNote=\"http://ns.adobe.com/xmp/note/\" xmpNote:HasExtendedXMP=\"$EXT_GUID\"" else ""
        return "<?xpacket begin=\"﻿\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>" +
            "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">" +
            "<rdf:Description rdf:about=\"\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\"$hdr$ext>" +
            "<dc:description><rdf:Alt><rdf:li xml:lang=\"x-default\">${Planted.XMP}</rdf:li></rdf:Alt></dc:description>" +
            "</rdf:Description></rdf:RDF></x:xmpmeta><?xpacket end=\"w\"?>"
    }

    const val EXT_GUID: String = "0123456789ABCDEF0123456789ABCDEF"

    fun extendedXmpBody(): ByteArray = ascii(
        "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">" +
            "<rdf:Description rdf:about=\"\" xmlns:GCamera=\"http://ns.google.com/photos/1.0/camera/\" GCamera:Note=\"${Planted.XMP}-EXT\"/>" +
            "</rdf:RDF></x:xmpmeta>",
    )

    /** A JUMBF superbox labelled "c2pa", as Pixel cameras embed (structure only). */
    fun jumbfC2pa(marker: String = Planted.C2PA): ByteArray {
        val label = asciiZ("c2pa")
        val uuid = byteArrayOf(0x63, 0x32, 0x70, 0x61, 0x00, 0x11, 0x00, 0x10, 0x80.toByte(), 0x00, 0x00, 0xAA.toByte(), 0x00, 0x38, 0x9B.toByte(), 0x71)
        val jumdBody = Out().bytes(uuid).u8(0x03).bytes(label).toByteArray()
        val jumd = Out().be32((8 + jumdBody.size).toLong()).ascii("jumd").bytes(jumdBody).toByteArray()
        val jsonBody = ascii("{\"pb\":\"$marker\"}")
        val json = Out().be32((8 + jsonBody.size).toLong()).ascii("json").bytes(jsonBody).toByteArray()
        return Out().be32((8 + jumd.size + json.size).toLong()).ascii("jumb").bytes(jumd).bytes(json).toByteArray()
    }

    /** IPTC-IIM records: 2:120 caption with the planted marker. */
    fun iptcIim(): ByteArray {
        val caption = ascii(Planted.IPTC)
        return Out().u8(0x1C).u8(0x02).u8(0x78).be16(caption.size).bytes(caption).toByteArray()
    }
}
