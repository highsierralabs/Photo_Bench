package com.highsierralabs.photobench.core.model

enum class PictureFormat(val mimeType: String) {
    JPEG("image/jpeg"), PNG("image/png"), WEBP("image/webp"), HEIF("image/heif"), OTHER("application/octet-stream");

    companion object {
        private val HEVC_BRANDS = setOf("heic", "heix", "hevc", "hevx", "heim", "heis")
        private val HEIF_BRANDS = HEVC_BRANDS + setOf("mif1", "msf1")
        private val AVIF_BRANDS = setOf("avif", "avis")

        /**
         * The one sniff rule (T02 M5 and T04 M2 call it). From the first 32 bytes (fewer is fine): JPEG FF D8 FF; the PNG
         * signature; RIFF....WEBP; an ftyp box at bytes 4..7: AVIF first (major brand avif or avis, or any compatible brand
         * avif/avis with no HEVC brand heic, heix, hevc, hevx, heim or heis) is OTHER, else HEIF when the major or any
         * compatible brand is heic, heix, hevc, hevx, heim, heis, mif1 or msf1; anything else OTHER.
         * (The generic mif1/msf1 brands do not count against AVIF: an AVIF file usually lists mif1 too.)
         */
        fun sniff(header: ByteArray): PictureFormat {
            fun u(i: Int) = header[i].toInt() and 0xFF
            fun ascii(at: Int) = String(CharArray(4) { (header[at + it].toInt() and 0xFF).toChar() })
            val n = header.size
            if (n >= 3 && u(0) == 0xFF && u(1) == 0xD8 && u(2) == 0xFF) return JPEG
            val png = intArrayOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
            if (n >= 8 && png.indices.all { u(it) == png[it] }) return PNG
            if (n >= 12 && ascii(0) == "RIFF" && ascii(8) == "WEBP") return WEBP
            if (n >= 12 && ascii(4) == "ftyp") {
                val boxSize = (u(0) shl 24) or (u(1) shl 16) or (u(2) shl 8) or u(3)
                val end = if (boxSize in 16..n) boxSize else n
                val major = ascii(8)
                val compatible = buildList { var i = 16; while (i + 4 <= end) { add(ascii(i)); i += 4 } }
                val all = compatible + major
                if (major in AVIF_BRANDS) return OTHER
                if (compatible.any { it in AVIF_BRANDS } && all.none { it in HEVC_BRANDS }) return OTHER
                if (all.any { it in HEIF_BRANDS }) return HEIF
                return OTHER
            }
            return OTHER
        }
    }
}

/** What a file carries, by kind. Never a value. */
enum class MetaKind {
    LOCATION, CAMERA, DATES, THUMBNAIL, SOFTWARE, AUTHOR, COMMENTS, XMP, IPTC,
    CONTENT_CREDENTIALS, HDR_GAIN_MAP, OTHER_EMBEDDED, ORIENTATION, OTHER,
}

enum class CleanBlocker { NOT_LOSSLESS, TRUNCATED, MALFORMED, UNSUPPORTED_FEATURE }

/** Kinds only, never a metadata value. Public constructor (T09 builds the HEIC one from ExifInterface). */
data class MetaReport(
    val format: PictureFormat,
    /** What the file carries (ORIENTATION when it is not 1). */
    val kinds: Set<MetaKind>,
    /** 1..8, 1 when absent. */
    val orientation: Int,
    /** ICC (or PNG iCCP/sRGB, WebP ICCP): kept, not metadata. */
    val colourProfile: Boolean,
    /** What a strip would remove. */
    val metadataBytes: Long,
    /** A lossless clean is possible. */
    val cleanable: Boolean,
    /** Why not, when !cleanable. */
    val blocker: CleanBlocker?,
) {
    /** What a lossless clean keeps: ORIENTATION when cleanable and orientation is 2..8 (D-19), else empty. */
    val kept: Set<MetaKind> get() = if (cleanable && orientation in 2..8) setOf(MetaKind.ORIENTATION) else emptySet()
}

/** EXPORT: the app's own encodes, nothing added; CLEAN_COPY: OUT-5, orientation 2..8 kept alone. */
enum class StripPolicy { EXPORT, CLEAN_COPY }

sealed interface StripResult {
    data class Stripped(val format: PictureFormat, val removed: Set<MetaKind>, val keptOrientation: Int?, val bytesOut: Long) : StripResult

    /** detail names an offset or a segment, never a value. */
    data class Refused(val blocker: CleanBlocker, val detail: String) : StripResult
}

/**
 * Streams input to output (T02 §2.2: two passes, nothing written before the input is known good). Worker thread; never
 * writes more bytes than it reads under EXPORT. The last step of every export (D-05). T02's core/meta implements it (or
 * T10 adapts Meta.strip); imaging receives it from T04's factory. On Refused the output file is deleted by the stripper.
 */
fun interface MetadataStripper {
    fun strip(input: java.io.File, output: java.io.File, policy: StripPolicy): StripResult
}
