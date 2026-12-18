package com.highsierralabs.photobench.core.model.fixtures

/** An extended WebP container built round an image chunk, with fabricated metadata chunks. */
object WebpFixtures {
    internal fun chunk(fourcc: String, data: ByteArray): ByteArray {
        val o = Out().ascii(fourcc).le32(data.size.toLong()).bytes(data)
        if (data.size % 2 == 1) o.u8(0)
        return o.toByteArray()
    }

    /**
     * RIFF/WEBP with VP8X, ICCP (when icc is given), the image chunk(s) as given, then EXIF (TIFF bytes), "XMP " and a
     * "C2PA" chunk as meta asks. WebP has no carrier for IPTC or comments: those flags are ignored. Gain-map metadata
     * has no chunk of its own; when it is set, the XMP packet (if one is written) carries the `hdrgm:` namespace
     * (FabricatedMeta.expectedKindsFor(WEBP)). imageChunk is one or more complete chunks (ALPH, VP8 , VP8L).
     */
    fun container(imageChunk: ByteArray, width: Int, height: Int, meta: FabricatedMeta, icc: ByteArray? = null): ByteArray {
        val hasAlpha = containsChunk(imageChunk, "ALPH")
        var flags = 0
        if (icc != null) flags = flags or 0x20
        if (hasAlpha) flags = flags or 0x10
        if (meta.exif) flags = flags or 0x08
        if (meta.xmp || meta.extendedXmp) flags = flags or 0x04
        val body = Out().ascii("WEBP")
        body.bytes(chunk("VP8X", Out().u8(flags).u8(0).u8(0).u8(0).le24(width - 1).le24(height - 1).toByteArray()))
        if (icc != null) body.bytes(chunk("ICCP", icc))
        body.bytes(imageChunk)
        if (meta.exif) body.bytes(chunk("EXIF", Payloads.exifTiff(meta, null)))
        if (meta.xmp || meta.extendedXmp) body.bytes(chunk("XMP ", Payloads.xmpPacket(meta).toByteArray(Charsets.UTF_8)))
        if (meta.contentCredentials) body.bytes(chunk("C2PA", Payloads.jumbfC2pa()))
        val b = body.toByteArray()
        return Out().ascii("RIFF").le32(b.size.toLong()).bytes(b).toByteArray()
    }

    /** The ALPH, "VP8 " and VP8L chunks of webp, complete with their headers, in file order. */
    fun imageChunkOf(webp: ByteArray): ByteArray {
        require(webp.size >= 12 && String(webp, 0, 4, Charsets.ISO_8859_1) == "RIFF" && String(webp, 8, 4, Charsets.ISO_8859_1) == "WEBP") { "not a WebP" }
        val o = Out()
        var at = 12
        while (at + 8 <= webp.size) {
            val fourcc = String(webp, at, 4, Charsets.ISO_8859_1)
            val len = le32(webp, at + 4).toInt()
            val total = 8 + len + (len and 1)
            if (fourcc == "ALPH" || fourcc == "VP8 " || fourcc == "VP8L") o.bytes(webp, at, minOf(total, webp.size - at))
            at += total
        }
        return o.toByteArray()
    }

    internal fun containsChunk(chunks: ByteArray, fourcc: String): Boolean {
        var at = 0
        while (at + 8 <= chunks.size) {
            if (String(chunks, at, 4, Charsets.ISO_8859_1) == fourcc) return true
            val len = le32(chunks, at + 4).toInt()
            at += 8 + len + (len and 1)
        }
        return false
    }
}
