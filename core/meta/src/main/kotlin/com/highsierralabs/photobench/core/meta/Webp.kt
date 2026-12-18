package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.model.BlockKind
import com.highsierralabs.photobench.core.model.MetaKind

/**
 * Pass 1 for WebP (T02 M5): RIFF, a little-endian size, WEBP, then chunks (FourCC, little-endian size, payload, one pad
 * byte when the size is odd). A simple file keeps its one image chunk; an extended file keeps VP8X (EXIF and XMP flags
 * cleared), ICCP, ANIM, ANMF, ALPH, VP8 and VP8L, and drops EXIF, XMP and every unknown chunk. Inside an ANMF only the
 * frame header and its ALPH, VP8 and VP8L sub-chunks are kept (R1). The RIFF size and each ANMF size are recomputed;
 * bytes past the declared size are dropped.
 */
internal object Webp {
    private val KEEP_EXTENDED: Set<String> = setOf("ICCP", "ANIM", "ANMF", "ALPH", "VP8 ", "VP8L")

    /** What an ANMF keeps after its frame header (R1). */
    private val KEEP_FRAME: Set<String> = setOf("ALPH", "VP8 ", "VP8L")

    private const val FLAG_EXIF = 0x08
    private const val FLAG_XMP = 0x04

    /** The orientation EXIF chunk: "EXIF", size 26, the bare TIFF (34 bytes). */
    fun orientationChunk(n: Int): ByteArray = byteArrayOf(0x45, 0x58, 0x49, 0x46, 0x1A, 0, 0, 0) + orientationTiff(n)

    fun walk(r: Reader, found: Found, scratch: ByteArray): Walked {
        r.skip(4) // RIFF, checked by the sniff
        val riff = r.le32()
        r.skip(4) // WEBP
        if (riff < 4) fail(MetaFailure.MALFORMED, "RIFF size at 4")
        val end = 8 + riff
        val ops = OpList()
        val headerAt = ops.mark()
        var vp8x: ByteArray? = null
        var vp8xAt = -1
        var extended = false
        var first = true
        var sawImage = false
        val fourcc = ByteArray(4)
        while (r.pos < end) {
            val at = r.pos
            if (end - at < 8) fail(MetaFailure.MALFORMED, "chunk header past the RIFF size at $at")
            r.read(fourcc, 0, 4)
            val size = r.le32()
            val name = String(fourcc, Charsets.ISO_8859_1)
            val printable = name.all { it in ' '..'~' }
            if (at + 8 + size > end) fail(MetaFailure.MALFORMED, "chunk ${if (printable) name.trimEnd() else "(unnamed)"} runs past the RIFF size at $at")
            val pad = if (size % 2 == 1L && at + 8 + size < end) 1 else 0
            val total = 8 + size + pad
            if (first) {
                when (name) {
                    "VP8X" -> {
                        if (size != 10L) fail(MetaFailure.MALFORMED, "VP8X size at $at")
                        val p = ByteArray(10)
                        r.read(p, 0, 10)
                        vp8x = p
                        vp8xAt = ops.mark()
                        extended = true
                        first = false
                        continue
                    }
                    "VP8 ", "VP8L" -> Unit
                    else -> fail(MetaFailure.MALFORMED, "first chunk is not VP8X, VP8 or VP8L at $at")
                }
            }
            val keep = if (extended) name in KEEP_EXTENDED else first
            first = false
            if (keep && name == "ANMF") {
                frame(r, at, size, pad, ops, found, scratch)
                sawImage = true
            } else if (keep) {
                r.skip(size + pad)
                ops.copy(at, total)
                when (name) {
                    "ICCP" -> found.colourProfile = true
                    "VP8 ", "VP8L", "ANMF" -> sawImage = true
                }
            } else {
                classify(r, name, size, total, extended, found, scratch)
                r.skip(pad.toLong())
                found.dropped += total
            }
        }
        if (!sawImage) fail(MetaFailure.MALFORMED, "no image chunk")
        r.stopCrc()
        val walkEnd = r.pos
        val crc = r.crcValue()
        val trailing = r.countRest()
        if (trailing > 0) {
            found.kinds += MetaKind.OTHER_EMBEDDED
            found.dropped += trailing
        }
        val vx = vp8x
        val vxAt = vp8xAt
        return Walked(found, walkEnd + trailing, walkEnd, crc, extended) { keep ->
            val k = if (extended) keep else null
            val list = ArrayList<Op>(ops.size + 3)
            list.addAll(ops.ops)
            if (vx != null) {
                val p = vx.copyOf()
                var flags = (p[0].toInt() and 0xFF) and (FLAG_EXIF or FLAG_XMP).inv()
                if (k != null) flags = flags or FLAG_EXIF
                p[0] = flags.toByte()
                list.add(vxAt, Op.Insert(byteArrayOf(0x56, 0x50, 0x38, 0x58, 10, 0, 0, 0) + p))
            }
            if (k != null) list.add(Op.Insert(orientationChunk(k)))
            val body = 4 + list.sumOf { it.length }
            list.add(headerAt, Op.Insert(byteArrayOf(0x52, 0x49, 0x46, 0x46, body.toByte(), (body ushr 8).toByte(), (body ushr 16).toByte(), (body ushr 24).toByte(), 0x57, 0x45, 0x42, 0x50)))
            list
        }
    }

    /**
     * An ANMF (R1): its 16-byte frame header, then sub-chunks filling the frame (the last one's pad byte may be absent).
     * The header and the ALPH, VP8 and VP8L sub-chunks are copied byte for byte; every other sub-chunk is dropped,
     * counted and reported as an unknown chunk is. The frame's size is written anew, with a pad byte when it is odd.
     * The reader is left after the frame and its own pad.
     */
    private fun frame(r: Reader, at: Long, size: Long, pad: Int, ops: OpList, found: Found, scratch: ByteArray) {
        if (size < 16) fail(MetaFailure.MALFORMED, "ANMF shorter than its frame header at $at")
        val end = at + 8 + size
        val sizeAt = ops.ops.size
        ops.insert(ByteArray(0)) // placeholder for the ANMF header, replaced below
        r.skip(16)
        ops.copy(at + 8, 16)
        var kept = 16L
        val fourcc = ByteArray(4)
        while (r.pos < end) {
            val sub = r.pos
            if (end - sub < 8) fail(MetaFailure.MALFORMED, "frame sub-chunk header past the ANMF size at $sub")
            r.read(fourcc, 0, 4)
            val n = r.le32()
            val name = String(fourcc, Charsets.ISO_8859_1)
            val printable = name.all { it in ' '..'~' }
            if (sub + 8 + n > end) fail(MetaFailure.MALFORMED, "frame sub-chunk ${if (printable) name.trimEnd() else "(unnamed)"} runs past the ANMF size at $sub")
            val subPad = if (n % 2 == 1L && sub + 8 + n < end) 1 else 0
            val total = 8 + n + subPad
            if (name in KEEP_FRAME) {
                r.skip(n + subPad)
                ops.copy(sub, total)
                kept += total
            } else {
                classify(r, name, n, total, false, found, scratch)
                r.skip(subPad.toLong())
                found.dropped += total
            }
        }
        r.skip(pad.toLong())
        val s = kept
        ops.ops[sizeAt] = Op.Insert(byteArrayOf(0x41, 0x4E, 0x4D, 0x46, s.toByte(), (s ushr 8).toByte(), (s ushr 16).toByte(), (s ushr 24).toByte()))
        // An odd frame gets its pad byte; an unchanged frame that had none (the RIFF's last chunk) stays as it was.
        if (s % 2 == 1L && (pad == 1 || s < size)) ops.insert(byteArrayOf(0))
    }

    private fun classify(r: Reader, name: String, size: Long, total: Long, extended: Boolean, found: Found, scratch: ByteArray) {
        val kinds = found.kinds
        val sink = found.sink
        val meta = name == "EXIF" || name == "XMP "
        if (!extended || !meta) {
            // A simple file has no place for EXIF or XMP: a stray chunk there is not read for the report (and its orientation
            // not used); the listing (v1.1) still shows its values.
            kinds += when {
                name == "C2PA" -> MetaKind.CONTENT_CREDENTIALS
                name == "EXIF" || name == "XMP " -> MetaKind.OTHER
                else -> MetaKind.OTHER
            }
            if (sink != null && meta && size <= Png.READ_CAP) {
                val n = size.toInt()
                val d = if (n <= scratch.size) scratch else ByteArray(n)
                r.read(d, 0, n)
                sink.webpMeta(name, d, n)
            } else {
                if (sink != null) {
                    if (meta) sink.block(BlockKind.UNKNOWN, "${name.trimEnd()} chunk too large to read", total) else sink.webpChunk(name, total)
                }
                r.skip(size)
            }
            return
        }
        if (size > Png.READ_CAP) {
            if (name == "EXIF") found.exif(null) else kinds += MetaKind.XMP
            sink?.block(BlockKind.UNKNOWN, "${name.trimEnd()} chunk too large to read", total)
            r.skip(size)
            return
        }
        val n = size.toInt()
        val d = if (n <= scratch.size) scratch else ByteArray(n)
        r.read(d, 0, n)
        sink?.webpMeta(name, d, n)
        if (name == "EXIF") {
            val off = if (Hints.startsWith(d, 0, n, "Exif\u0000\u0000")) 6 else 0
            found.exif(Tiff.read(d, off, n - off))
        } else {
            Hints.xmp(d, 0, n, kinds)
        }
    }
}
