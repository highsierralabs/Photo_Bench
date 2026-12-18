package com.highsierralabs.photobench.feature.clean

import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.MetaReport

/**
 * Every sentence the flow shows about what a picture carries and what a copy lost (T09 §5 M2). Pure, so the wording is
 * unit-tested. The words must be true of the file: "kept" only for what the stripper keeps (MetaReport.kept before a
 * clean, StripSummary afterwards), never "removed" for something it keeps.
 */
internal object MetaWording {

    /** The fixed order of the report line. */
    val ORDER: List<MetaKind> = listOf(
        MetaKind.LOCATION, MetaKind.CAMERA, MetaKind.DATES, MetaKind.THUMBNAIL, MetaKind.SOFTWARE, MetaKind.AUTHOR,
        MetaKind.COMMENTS, MetaKind.XMP, MetaKind.IPTC, MetaKind.CONTENT_CREDENTIALS, MetaKind.HDR_GAIN_MAP,
        MetaKind.OTHER_EMBEDDED, MetaKind.ORIENTATION, MetaKind.OTHER,
    )

    /** No else branch: a kind added to core/model fails the compile here. */
    fun words(kind: MetaKind, kept: Boolean = false): String = when (kind) {
        MetaKind.LOCATION -> "location"
        MetaKind.CAMERA -> "camera model and settings"
        MetaKind.DATES -> "dates and times"
        MetaKind.THUMBNAIL -> "thumbnail"
        MetaKind.SOFTWARE -> "software used"
        MetaKind.AUTHOR -> "author or copyright"
        MetaKind.COMMENTS -> "comments or description"
        MetaKind.XMP -> "extra description data (XMP)"
        MetaKind.IPTC -> "press and caption data (IPTC)"
        MetaKind.CONTENT_CREDENTIALS -> "content credentials (a record of how it was made and edited)"
        MetaKind.HDR_GAIN_MAP -> "Ultra HDR gain map"
        MetaKind.OTHER_EMBEDDED -> "other embedded images"
        MetaKind.ORIENTATION -> if (kept) "orientation (kept, so it opens the right way up)" else "orientation"
        MetaKind.OTHER -> "other metadata"
    }

    /** The kinds in the fixed order, joined with commas. */
    fun list(kinds: Set<MetaKind>, kept: Set<MetaKind> = emptySet()): String =
        ORDER.filter { it in kinds }.joinToString(", ") { words(it, it in kept) }

    const val NOTHING: String = "Carries no metadata. The copy will be the same picture under a new name."

    /** The line for a JPEG, PNG or WebP. */
    fun carries(report: MetaReport): String =
        if (report.kinds.isEmpty()) NOTHING else "Carries: ${list(report.kinds, report.kept)}."

    const val HEIC_MORE: String = "It may carry more that this app cannot list."
    const val HEIC_NONE_LISTED: String = "This app found no metadata it can list, but a HEIC file may carry some."
    const val HEIC_OFFER: String =
        "HEIC cannot be cleaned without re-encoding. A JPEG copy at high quality (${Limits.HEIC_COPY_QUALITY}) has none of it."
    const val HEIC_CHECKBOX: String = "Make a JPEG copy"

    /** The lines of a HEIC card above its checkbox (the report is built from ExifInterface). */
    fun heic(report: MetaReport): List<String> =
        if (report.kinds.isEmpty()) listOf(HEIC_NONE_LISTED, HEIC_OFFER)
        else listOf("Carries: ${list(report.kinds)}.", HEIC_MORE, HEIC_OFFER)

    const val UNSUPPORTED: String = "Not a supported picture. Supported: JPEG, PNG, WebP, HEIC. It will be skipped."
    const val HEIC_UNDECODABLE: String = "This device cannot open HEIC pictures, so no copy can be made. It will be skipped."
    const val UNREADABLE: String = "This file cannot be read. It will be skipped."
    const val NOT_LOSSLESS: String =
        "This picture is stored in a way this app cannot clean without re-encoding it. It will be skipped."

    const val ULTRA_HDR: String =
        "Ultra HDR photos come out as standard dynamic range: the HDR layer is removed with the metadata."

    const val TITLE: String = "Remove metadata"

    fun count(n: Int): String = if (n == 1) "1 picture" else "$n pictures"

    fun cleanButton(n: Int): String = if (n == 1) "Clean 1 picture" else "Clean $n pictures"

    fun shareButton(n: Int): String = if (n == 1) "Share 1 copy" else "Share $n copies"

    fun running(current: Int, of: Int): String = "Cleaning $current of $of"

    const val WAITING: String = "Waiting"
    const val CLEANING: String = "Cleaning"
    const val READING: String = "Reading"
    const val STOP: String = "Stop"
    const val STOPPING: String = "Stopping"

    /** "Saved as PXL_1_clean.jpg, 4.20 MB (357 KB smaller)." */
    fun saved(name: String, bytesOut: Long, bytesIn: Long, bytes: (Long) -> String): String {
        val diff = when {
            bytesIn <= 0L || bytesIn == bytesOut -> ""
            bytesOut < bytesIn -> " (${bytes(bytesIn - bytesOut)} smaller)"
            else -> " (${bytes(bytesOut - bytesIn)} larger)"
        }
        return "Saved as $name, ${bytes(bytesOut)}$diff."
    }

    /** What the strip did, from its summary (never from the report). Null when it removed nothing and kept nothing. */
    fun removed(removed: Set<MetaKind>, orientationKept: Int?): String? {
        val gone = list(if (orientationKept != null) removed - MetaKind.ORIENTATION else removed)
        val keep = if (orientationKept != null) "Kept: orientation, so it opens the right way up." else null
        return when {
            gone.isEmpty() && keep == null -> null
            gone.isEmpty() -> keep
            keep == null -> "Removed: $gone."
            else -> "Removed: $gone. $keep"
        }
    }

    const val ALL_REMOVED: String = "All of it was removed."
    const val ALL_BUT_ORIENTATION: String = "All of it was removed but the orientation, kept so it opens the right way up."

    /**
     * The line under a saved copy: what the report listed ([reported]) against what the strip removed and kept (its
     * summary). "All of it" only when the two agree; otherwise the strip's own list, and anything the report listed that
     * the copy still carries, by name.
     */
    fun afterClean(reported: Set<MetaKind>, removed: Set<MetaKind>, orientationKept: Int?): String? {
        val kept = if (orientationKept != null) setOf(MetaKind.ORIENTATION) else emptySet()
        val left = reported - removed - kept
        val agree = left.isEmpty() && (removed - reported).isEmpty() && removed.isNotEmpty()
        if (agree) return if (kept.isEmpty()) ALL_REMOVED else ALL_BUT_ORIENTATION
        val base = removed(removed, orientationKept)
        val still = if (left.isEmpty()) null else "Still in the copy: ${list(left)}."
        return listOfNotNull(base, still).joinToString(" ").ifEmpty { null }
    }

    const val JPEG_COPY_CLEAN: String = "A JPEG copy with no metadata."

    fun notSaved(reason: String): String = "Not saved: $reason."
}
