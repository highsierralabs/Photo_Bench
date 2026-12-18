package com.highsierralabs.photobench.core.model.fixtures

/** Fabricated metadata spliced into a JPEG's bytes. The scan and tables are untouched. */
object JpegFixtures {
    const val XMP_ID: String = "http://ns.adobe.com/xap/1.0/"
    const val EXT_XMP_ID: String = "http://ns.adobe.com/xmp/extension/"
    const val ISO_21496_ID: String = "urn:iso:std:iso:ts:21496:-1"

    internal fun segment(marker: Int, payload: ByteArray): ByteArray {
        require(payload.size <= 65533) { "a JPEG segment holds at most 65533 bytes" }
        return Out().u8(0xFF).u8(marker).be16(payload.size + 2).bytes(payload).toByteArray()
    }

    /**
     * jpeg with meta's segments inserted right after SOI, in a Pixel camera's order: APP1 Exif, APP1 XMP, APP1 extended
     * XMP, APP11 "JP" (C2PA), APP2 MPF, APP2 ISO 21496-1, then APP13 Photoshop/IPTC and COM. thumbnailJpeg is the EXIF
     * thumbnail (a structural stand-in when null).
     */
    fun withMeta(jpeg: ByteArray, meta: FabricatedMeta, thumbnailJpeg: ByteArray? = null): ByteArray {
        require(jpeg.size >= 4 && (jpeg[0].toInt() and 0xFF) == 0xFF && (jpeg[1].toInt() and 0xFF) == 0xD8) { "not a JPEG" }
        val o = Out().u8(0xFF).u8(0xD8)
        if (meta.exif) o.bytes(segment(0xE1, Out().ascii("Exif").u8(0).u8(0).bytes(Payloads.exifTiff(meta, thumbnailJpeg)).toByteArray()))
        if (meta.xmp || meta.extendedXmp) o.bytes(segment(0xE1, Out().bytes(asciiZ(XMP_ID)).bytes(Payloads.xmpPacket(meta).toByteArray(Charsets.UTF_8)).toByteArray()))
        if (meta.extendedXmp) {
            val body = Payloads.extendedXmpBody()
            o.bytes(segment(0xE1, Out().bytes(asciiZ(EXT_XMP_ID)).ascii(Payloads.EXT_GUID).be32(body.size.toLong()).be32(0).bytes(body).toByteArray()))
        }
        if (meta.contentCredentials) {
            o.bytes(segment(0xEB, Out().ascii("JP").be16(1).be32(1).bytes(Payloads.jumbfC2pa()).toByteArray()))
        }
        if (meta.gainMapMetadata) {
            // MPF: a big-endian TIFF-like header with one entry, MPFVersion "0100".
            val mpf = Out().ascii("MPF").u8(0).ascii("MM").be16(42).be32(8).be16(1).be16(0xB000).be16(7).be32(4).ascii("0100").be32(0).toByteArray()
            o.bytes(segment(0xE2, mpf))
            o.bytes(segment(0xE2, Out().bytes(asciiZ(ISO_21496_ID)).be16(0).be16(0).toByteArray()))
        }
        if (meta.iptc) {
            val iim = Payloads.iptcIim()
            val ps = Out().bytes(asciiZ("Photoshop 3.0")).ascii("8BIM").be16(0x0404).be16(0).be32(iim.size.toLong()).bytes(iim)
            if (iim.size % 2 == 1) ps.u8(0)
            o.bytes(segment(0xED, ps.toByteArray()))
        }
        if (meta.comment) o.bytes(segment(0xFE, ascii(Planted.COMMENT)))
        o.bytes(jpeg, 2, jpeg.size - 2)
        return o.toByteArray()
    }

    /** jpeg followed by trailing (as a gain map follows a Pixel photo's primary image). */
    fun appendAfterEoi(jpeg: ByteArray, trailing: ByteArray): ByteArray = jpeg + trailing

    /** The first keep bytes. */
    fun truncated(jpeg: ByteArray, keep: Int): ByteArray = jpeg.copyOf(keep.coerceIn(0, jpeg.size))
}
