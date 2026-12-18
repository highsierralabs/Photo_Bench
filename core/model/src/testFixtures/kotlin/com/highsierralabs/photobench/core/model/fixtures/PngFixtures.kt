package com.highsierralabs.photobench.core.model.fixtures

import java.util.zip.CRC32
import java.util.zip.Deflater

/** Fabricated metadata chunks spliced into a PNG's bytes. IDAT is untouched. */
object PngFixtures {
    private val SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    /** length, type, data, CRC. */
    fun chunk(type: String, data: ByteArray): ByteArray {
        require(type.length == 4) { "a chunk type has four letters" }
        val t = ascii(type)
        val crc = CRC32().apply { update(t); update(data) }.value
        return Out().be32(data.size.toLong()).bytes(t).bytes(data).be32(crc).toByteArray()
    }

    /** eXIf, iTXt (XMP), tEXt (comment), zTXt (IPTC), tIME (dates), caBX (C2PA), gmAP and gdAT (gain map), before the first IDAT. */
    fun withMeta(png: ByteArray, meta: FabricatedMeta): ByteArray {
        require(png.size > 8 && SIGNATURE.indices.all { png[it] == SIGNATURE[it] }) { "not a PNG" }
        var at = 8
        var idat = -1
        while (at + 8 <= png.size) {
            val len = be32(png, at).toInt()
            val type = String(png, at + 4, 4, Charsets.ISO_8859_1)
            if (type == "IDAT") { idat = at; break }
            at += 12 + len
        }
        require(idat > 0) { "no IDAT" }
        val o = Out().bytes(png, 0, idat)
        if (meta.exif) o.bytes(chunk("eXIf", Payloads.exifTiff(meta, null)))
        if (meta.exif && meta.dates) o.bytes(chunk("tIME", Out().be16(2001).u8(2).u8(3).u8(4).u8(5).u8(6).toByteArray()))
        if (meta.xmp || meta.extendedXmp) {
            o.bytes(chunk("iTXt", Out().bytes(asciiZ("XML:com.adobe.xmp")).u8(0).u8(0).u8(0).u8(0).bytes(Payloads.xmpPacket(meta).toByteArray(Charsets.UTF_8)).toByteArray()))
        }
        if (meta.comment) o.bytes(chunk("tEXt", Out().bytes(asciiZ("Comment")).ascii(Planted.COMMENT).toByteArray()))
        if (meta.iptc) {
            val iim = Payloads.iptcIim()
            val hex = iim.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
            val text = ascii("\niptc\n${"%8d".format(iim.size)}\n$hex\n")
            o.bytes(chunk("zTXt", Out().bytes(asciiZ("Raw profile type iptc")).u8(0).bytes(deflate(text)).toByteArray()))
        }
        if (meta.contentCredentials) o.bytes(chunk("caBX", Payloads.jumbfC2pa()))
        if (meta.gainMapMetadata) {
            o.bytes(chunk("gmAP", Out().be32(0).toByteArray()))
            o.bytes(chunk("gdAT", Out().be32(0).toByteArray()))
        }
        o.bytes(png, idat, png.size - idat)
        return o.toByteArray()
    }

    internal fun deflate(data: ByteArray): ByteArray {
        val d = Deflater()
        d.setInput(data)
        d.finish()
        val buf = ByteArray(data.size + 64)
        val n = d.deflate(buf)
        d.end()
        return buf.copyOf(n)
    }
}
