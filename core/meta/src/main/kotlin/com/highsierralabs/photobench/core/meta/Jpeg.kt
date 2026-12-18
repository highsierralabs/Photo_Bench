package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.model.MetaKind

/**
 * Pass 1 for JPEG (T02 M1): walks the segments from SOI to the primary image's EOI, never decoding a pixel.
 *
 * Kept: SOI; the first APP0 JFIF (rewritten to 16 bytes without its thumbnail when it has one, D-23); every APP2
 * ICC_PROFILE in order; APP14 Adobe; DQT, SOF0/1/2/3/9/10/11, DHT, DAC, DRI, DNL; every SOS with its entropy-coded
 * data; EOI. Dropped: every other APPn, COM, and everything after the primary EOI. Refused: hierarchical and JPEG-LS
 * frames, any other marker, a second frame header.
 */
internal object Jpeg {
    const val XMP_ID = "http://ns.adobe.com/xap/1.0/"
    const val EXT_XMP_ID = "http://ns.adobe.com/xmp/extension/"
    const val ISO_21496_ID = "urn:iso:std:iso:ts:21496:-1"

    private fun hex(m: Int) = "FF%02X".format(m)

    /** The orientation APP1: FF E1 00 22 "Exif\0\0" and the 26-byte TIFF (36 bytes). */
    fun orientationSegment(n: Int): ByteArray =
        byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0x00, 0x22, 0x45, 0x78, 0x69, 0x66, 0x00, 0x00) + orientationTiff(n)

    /**
     * Walks r (positioned at offset 0) into found. With headersOnly the walk stops at the first SOS and returns null
     * (enough for the orientation). scratch holds one segment (at least 65,535 bytes).
     */
    fun walk(r: Reader, found: Found, scratch: ByteArray, headersOnly: Boolean): Walked? {
        val ops = OpList()
        if (r.u8() != 0xFF || r.u8() != 0xD8) fail(MetaFailure.MALFORMED, "no SOI at 0")
        ops.copy(0, 2)
        var insertAt = ops.mark()
        var jfifKept = false
        var sawSof = false
        var sawSos = false
        var mpf = false
        var pending = -1
        var pendingAt = -1L
        while (true) {
            val segAt: Long
            val m: Int
            if (pending >= 0) {
                m = pending; segAt = pendingAt; pending = -1
            } else {
                segAt = r.pos
                if (r.u8() != 0xFF) fail(MetaFailure.MALFORMED, "expected a marker at $segAt")
                var x = r.u8()
                while (x == 0xFF) x = r.u8()
                m = x
            }
            when {
                m == 0xD9 -> {
                    if (!sawSos) fail(MetaFailure.MALFORMED, "EOI before any scan at $segAt")
                    ops.copy(segAt, r.pos - segAt)
                    break
                }
                m == 0xD8 -> fail(MetaFailure.MALFORMED, "SOI inside the image at $segAt")
                m in 0xD0..0xD7 -> fail(MetaFailure.MALFORMED, "restart marker outside scan data at $segAt")
                m == 0x00 -> fail(MetaFailure.MALFORMED, "stuffed byte outside scan data at $segAt")
                m == 0x01 -> fail(MetaFailure.UNSUPPORTED_FEATURE, "TEM marker at $segAt")
                m in 0xC5..0xC7 || m in 0xCD..0xCF || m == 0xDE || m == 0xDF ->
                    fail(MetaFailure.UNSUPPORTED_FEATURE, "hierarchical JPEG marker ${hex(m)} at $segAt")
                m == 0xF7 || m == 0xF8 -> fail(MetaFailure.UNSUPPORTED_FEATURE, "JPEG-LS marker ${hex(m)} at $segAt")
                !(m in 0xE0..0xEF || m == 0xFE || m == 0xDB || m == 0xC4 || m == 0xCC || m == 0xDD || m == 0xDC || m == 0xDA ||
                    m in 0xC0..0xC3 || m in 0xC9..0xCB) -> fail(MetaFailure.UNSUPPORTED_FEATURE, "unknown marker ${hex(m)} at $segAt")
            }
            val len = r.be16()
            if (len < 2) fail(MetaFailure.MALFORMED, "segment length $len at $segAt")
            val n = len - 2
            when (m) {
                in 0xE0..0xEF -> {
                    r.read(scratch, 0, n)
                    val id = Hints.ident(scratch, 0, n)
                    found.sink?.jpegApp(m, id, scratch, n, r.pos - segAt)
                    val kinds = found.kinds
                    var keep = false
                    when (m) {
                        0xE0 -> when {
                            id == "JFIF" && !jfifKept && n >= 14 -> {
                                val thumb = scratch[12].toInt() != 0 || scratch[13].toInt() != 0
                                if (thumb) kinds += MetaKind.THUMBNAIL
                                if (thumb || n > 14) {
                                    val j = ByteArray(18)
                                    j[0] = 0xFF.toByte(); j[1] = 0xE0.toByte(); j[2] = 0; j[3] = 16
                                    System.arraycopy(scratch, 0, j, 4, 12) // JFIF\0, version, units, densities
                                    ops.insert(j)
                                    found.dropped += (r.pos - segAt) - j.size
                                } else {
                                    ops.copy(segAt, r.pos - segAt)
                                }
                                jfifKept = true
                                insertAt = ops.mark()
                                continue
                            }
                            id == "JFXX" -> kinds += MetaKind.THUMBNAIL
                            else -> kinds += MetaKind.OTHER
                        }
                        0xE1 -> when (id) {
                            "Exif" -> found.exif(if (n >= 6) Tiff.read(scratch, 6, n - 6) else null)
                            XMP_ID -> Hints.xmp(scratch, id.length + 1, n - id.length - 1, found)
                            EXT_XMP_ID -> Hints.xmp(scratch, id.length + 1, n - id.length - 1, found, extended = true)
                            else -> kinds += MetaKind.OTHER
                        }
                        0xE2 -> when (id) {
                            "ICC_PROFILE" -> { keep = true; found.colourProfile = true }
                            "MPF" -> mpf = true
                            ISO_21496_ID -> kinds += MetaKind.HDR_GAIN_MAP
                            else -> kinds += MetaKind.OTHER
                        }
                        0xEB -> kinds += if (Hints.startsWith(scratch, 0, n, "JP") && Hints.contains(scratch, 0, n, "c2pa")) MetaKind.CONTENT_CREDENTIALS else MetaKind.OTHER
                        0xED -> kinds += if (id == "Photoshop 3.0" && hasIptc(scratch, n)) MetaKind.IPTC else MetaKind.OTHER
                        0xEE -> if (id == "Adobe") keep = true else kinds += MetaKind.OTHER
                        else -> kinds += MetaKind.OTHER
                    }
                    if (keep) ops.copy(segAt, r.pos - segAt) else found.dropped += r.pos - segAt
                }
                0xFE -> {
                    val sink = found.sink
                    if (sink != null) {
                        r.read(scratch, 0, n)
                        sink.jpegComment(scratch, n)
                    } else {
                        r.skip(n.toLong())
                    }
                    found.kinds += MetaKind.COMMENTS
                    found.dropped += r.pos - segAt
                }
                0xDA -> {
                    if (!sawSof) fail(MetaFailure.MALFORMED, "no frame header before the scan at $segAt")
                    if (headersOnly) return null
                    sawSos = true
                    r.skip(n.toLong())
                    // Entropy-coded data runs to the first FF followed by neither 00, D0..D7 nor FF (FF runs are fill).
                    while (true) {
                        r.skipToFF()
                        val ffAt = r.pos
                        r.u8()
                        var d = r.u8()
                        while (d == 0xFF) d = r.u8()
                        if (d == 0x00 || d in 0xD0..0xD7) continue
                        pending = d
                        pendingAt = ffAt
                        break
                    }
                    ops.copy(segAt, pendingAt - segAt)
                }
                else -> {
                    if (m in 0xC0..0xC3 || m in 0xC9..0xCB) {
                        if (sawSof) fail(MetaFailure.UNSUPPORTED_FEATURE, "second frame header ${hex(m)} at $segAt")
                        sawSof = true
                    }
                    r.skip(n.toLong())
                    ops.copy(segAt, r.pos - segAt)
                }
            }
        }
        r.stopCrc()
        val walkEnd = r.pos
        val crc = r.crcValue()
        val trailing = r.countRest()
        if (trailing > 0) found.sink?.jpegTrailing(trailing)
        val hdr = MetaKind.HDR_GAIN_MAP in found.kinds
        if (mpf) found.kinds += if (hdr) MetaKind.HDR_GAIN_MAP else MetaKind.OTHER_EMBEDDED
        if (trailing > 0) {
            found.kinds += MetaKind.OTHER_EMBEDDED
            if (mpf || hdr) found.kinds += MetaKind.HDR_GAIN_MAP
            found.dropped += trailing
        }
        val at = insertAt
        return Walked(found, walkEnd + trailing, walkEnd, crc, true) { keep -> ops.with(at, keep?.let(::orientationSegment)) }
    }

    /** An APP13 "Photoshop 3.0" payload with an IPTC-NAA resource (8BIM 0x0404). */
    private fun hasIptc(p: ByteArray, n: Int): Boolean {
        fun u8(i: Int) = p[i].toInt() and 0xFF
        var i = 14
        while (i + 12 <= n) {
            if (!Hints.startsWith(p, i, n - i, "8BIM")) return false
            val id = (u8(i + 4) shl 8) or u8(i + 5)
            val nameLen = u8(i + 6)
            var j = i + 6 + 1 + nameLen
            if ((1 + nameLen) % 2 == 1) j++
            if (j + 4 > n) return false
            val size = (u8(j).toLong() shl 24) or (u8(j + 1).toLong() shl 16) or (u8(j + 2).toLong() shl 8) or u8(j + 3).toLong()
            if (id == 0x0404) return true
            val next = j + 4 + size + (size and 1)
            if (next > n) return false
            i = next.toInt()
        }
        return false
    }
}
