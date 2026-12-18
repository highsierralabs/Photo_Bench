package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.PictureFormat
import java.io.OutputStream

/** One step of a strip plan: copy a range of the input, or insert a small block. */
internal sealed interface Op {
    val length: Long

    data class Copy(val from: Long, override val length: Long) : Op

    class Insert(val bytes: ByteArray) : Op {
        override val length: Long get() = bytes.size.toLong()
    }
}

/** Builds a list of ops, merging adjacent copies. */
internal class OpList {
    val ops = ArrayList<Op>()
    private var barrier = false

    fun copy(from: Long, length: Long) {
        if (length <= 0) return
        val last = ops.lastOrNull()
        if (!barrier && last is Op.Copy && last.from + last.length == from) ops[ops.size - 1] = Op.Copy(last.from, last.length + length)
        else ops += Op.Copy(from, length)
        barrier = false
    }

    fun insert(bytes: ByteArray) {
        ops += Op.Insert(bytes)
        barrier = false
    }

    /** The index after the last op; the next copy will not merge into it, so a block can be inserted there later. */
    fun mark(): Int {
        barrier = true
        return ops.size
    }

    /** The ops with extra inserted at index at (when given). */
    fun with(at: Int, extra: ByteArray?): List<Op> =
        if (extra == null) ops.toList() else ArrayList<Op>(ops.size + 1).apply { addAll(ops.subList(0, at)); add(Op.Insert(extra)); addAll(ops.subList(at, ops.size)) }

    val size: Int get() = ops.size
}

/** EXIF state of a walk: none, read (orientation known), or present but unreadable. */
internal enum class ExifState { NONE, READ, UNREADABLE }

/**
 * What a walk found so far; kept even when the walk fails, so a report can say what it saw before the fault. [sink] is set
 * only by [MetaLister] (v1.1, M7): the walkers hand it the segments and chunks they hold; with no sink they behave as before.
 */
internal class Found(val format: PictureFormat, val sink: ListingSink? = null) {
    val kinds = HashSet<MetaKind>()
    var orientation = 1
    var exif = ExifState.NONE
    var colourProfile = false
    var dropped = 0L

    /** (M8) The finer facts behind CAMERA and XMP; see [detailSet]. */
    val details = HashSet<KindDetail>()

    /** (M9) The report's inflate work across the file (PNG compressed XMP). */
    val inflateBudget = Png.InflateBudget()

    /** An XMP packet that was not read or scanned: XMP, and counted as content (it cannot be told empty). */
    fun xmpUnread() {
        kinds += MetaKind.XMP
        details += KindDetail.XMP_CONTENT
    }

    /** A kind from a PNG text keyword, with its detail (PNG "Source" names the device; an XMP or raw profile not scanned). */
    fun textKind(kind: MetaKind) {
        when (kind) {
            MetaKind.XMP -> xmpUnread()
            MetaKind.CAMERA -> { kinds += kind; details += KindDetail.CAMERA_MODEL }
            else -> kinds += kind
        }
    }

    /** The details whose kind the report carries. */
    fun detailSet(): Set<KindDetail> = details.filterTo(HashSet()) { d ->
        if (d == KindDetail.XMP_CONTENT) MetaKind.XMP in kinds else MetaKind.CAMERA in kinds
    }

    /** Records the first EXIF block's TIFF info (later blocks add kinds only). */
    fun exif(info: TiffInfo?) {
        if (info == null) {
            kinds += MetaKind.OTHER
            if (exif == ExifState.NONE) exif = ExifState.UNREADABLE
            return
        }
        kinds += info.kinds
        details += info.details
        if (exif == ExifState.NONE) {
            exif = ExifState.READ
            orientation = info.orientation
        }
    }
}

/**
 * The result of a complete pass 1: the facts, and a function from "orientation to keep" (null: none) to the ops of pass 2.
 * [walkEnd] and [crc] describe the region of the input the plan depends on; pass 2 reads it again and must agree.
 */
internal class Walked(
    val found: Found,
    val bytesIn: Long,
    val walkEnd: Long,
    val crc: Long,
    /** False for a container that has no place for EXIF (a simple WebP). */
    val canKeepOrientation: Boolean,
    val plan: (keepOrientation: Int?) -> List<Op>,
)

/** The 26-byte big-endian TIFF holding only IFD0 with one Orientation entry (T02 M3). */
internal fun orientationTiff(n: Int): ByteArray {
    require(n in 2..8)
    return byteArrayOf(
        0x4D, 0x4D, 0x00, 0x2A, 0x00, 0x00, 0x00, 0x08,
        0x00, 0x01,
        0x01, 0x12, 0x00, 0x03, 0x00, 0x00, 0x00, 0x01, 0x00, n.toByte(), 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00,
    )
}

/** Pass 2: runs the ops over a fresh stream, then reads on to walkEnd and checks the CRC and the length. */
internal fun execute(r: Reader, out: OutputStream, ops: List<Op>, walkEnd: Long, crc: Long) {
    try {
        for (op in ops) when (op) {
            is Op.Copy -> {
                if (op.from < r.pos) fail(MetaFailure.MALFORMED, "internal: plan out of order at ${op.from}")
                r.skip(op.from - r.pos)
                r.copyTo(out, op.length)
            }
            is Op.Insert -> out.write(op.bytes)
        }
        if (walkEnd > r.pos) r.skip(walkEnd - r.pos)
    } catch (e: MetaException) {
        if (e.failure == MetaFailure.TRUNCATED) fail(MetaFailure.SOURCE_CHANGED, "source changed: shorter at ${r.pos}")
        throw e
    }
    if (r.crcValue() != crc) fail(MetaFailure.SOURCE_CHANGED, "source changed: different bytes before $walkEnd")
}
