package com.highsierralabs.photobench.feature.clean

import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.MetaReport
import com.highsierralabs.photobench.ui.common.Formats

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

    /** Only the orientation, which the copy keeps. */
    const val NOTHING_TO_REMOVE: String = "Carries nothing to remove. The copy will be the same picture under a new name."

    /** What the copy keeps, on its own line, never in the "Carries" sentence (pre-review fix C-1). */
    const val KEPT_ORIENTATION: String = "Kept: the orientation, so it opens the right way up."

    /**
     * The lines for a JPEG, PNG or WebP: "Carries: ..." lists only what the copy will lose; what it keeps (the
     * orientation of a turned picture, MetaReport.kept) follows on its own line.
     */
    fun carriesLines(report: MetaReport): List<String> {
        if (report.kinds.isEmpty()) return listOf(NOTHING)
        val kept = report.kept intersect report.kinds
        val going = report.kinds - kept
        val first = if (going.isEmpty()) NOTHING_TO_REMOVE else "Carries: ${list(going)}."
        return if (MetaKind.ORIENTATION in kept) listOf(first, KEPT_ORIENTATION) else listOf(first)
    }

    /** [carriesLines] as the card shows them, one per line. */
    fun carries(report: MetaReport): String = carriesLines(report).joinToString("\n")

    /** The notice when a copy keeps a real file name (C-3; the help screen says the same, T10). */
    const val NAME_KEPT: String = "The file name is kept. Rename the copy if the name itself gives something away."

    const val HEIC_MORE: String = "It may carry more that this app cannot list."
    const val HEIC_NONE_LISTED: String = "This app found no metadata it can list, but a HEIC file may carry some."
    const val HEIC_OFFER: String =
        "HEIC cannot be cleaned without re-encoding. A JPEG copy at high quality (${Limits.HEIC_COPY_QUALITY}) has none of it."
    const val HEIC_CHECKBOX: String = "Make a JPEG copy"

    /**
     * The lines of a HEIC card above its checkbox (the report is built from ExifInterface). When the JPEG copy of [ref]
     * would be over the pixel cap, a last line names the size the export will save it at (R10, PF-2), from the export's
     * own formula (Limits.capToPixels of the unedited document's output size, as imaging's OutputPlans) and in the app's
     * shared cap wording (Formats.capNotice).
     */
    fun heic(report: MetaReport, ref: SourceRef.File? = null): List<String> {
        val lines = if (report.kinds.isEmpty()) listOf(HEIC_NONE_LISTED, HEIC_OFFER)
        else listOf("Carries: ${list(report.kinds)}.", HEIC_MORE, HEIC_OFFER)
        val notice = ref?.let { capNotice(it) } ?: return lines
        return lines + notice
    }

    /** "This picture is W x H (N MP). It will be saved at W' x H' to stay under the 64 MP limit.", or null under the cap. */
    fun capNotice(ref: SourceRef.File): String? {
        if (ref.size.isEmpty) return null
        val natural = EditDoc.unedited(ref).outputPixelSize()
        val capped = Limits.capToPixels(natural)
        return if (capped == natural) null else Formats.capNotice(natural, capped)
    }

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
        val keep = if (orientationKept != null) KEPT_ORIENTATION else null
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

    const val ALL_LISTED: String = "Everything listed was removed."
    const val ALL_LISTED_BUT_ORIENTATION: String = "Everything listed was removed but the orientation."
    const val SOME_LEFT: String = "Some of it is still in the copy: see the details."
    const val SOME_REMOVED: String = "Its metadata was removed."
    const val SHOW_DETAILS: String = "Details"
    const val HIDE_DETAILS: String = "Hide details"

    /** "Saved as X_clean.jpg, 42 KB smaller." The short form shown after a clean (C-4); [saved] is the detail. */
    fun savedShort(name: String, bytesOut: Long, bytesIn: Long, bytes: (Long) -> String): String {
        val how = when {
            bytesIn <= 0L -> bytes(bytesOut)
            bytesOut < bytesIn -> "${bytes(bytesIn - bytesOut)} smaller"
            bytesOut > bytesIn -> "${bytes(bytesOut - bytesIn)} larger"
            else -> "the same size"
        }
        return "Saved as $name, $how."
    }

    /** The short verdict after a clean (C-4), from the report against the strip's summary; null when nothing was there. */
    fun afterCleanShort(reported: Set<MetaKind>, removed: Set<MetaKind>, orientationKept: Int?): String? {
        val kept = if (orientationKept != null) setOf(MetaKind.ORIENTATION) else emptySet()
        val left = reported - removed - kept
        return when {
            left.isNotEmpty() -> SOME_LEFT
            reported.isEmpty() && removed.isEmpty() -> null
            reported.isEmpty() -> SOME_REMOVED
            kept.isNotEmpty() && MetaKind.ORIENTATION in reported -> ALL_LISTED_BUT_ORIENTATION
            else -> ALL_LISTED
        }
    }

    /** One short line per saved picture (C-4): "Saved as X_clean.jpg, 42 KB smaller. Everything listed was removed." */
    fun savedSummary(copy: CopyRecord, reported: Set<MetaKind>, bytes: (Long) -> String): String {
        val head = savedShort(copy.name, copy.bytesOut, copy.bytesIn, bytes)
        val tail = if (copy.jpegCopy) JPEG_COPY_CLEAN else afterCleanShort(reported, copy.removed, copy.orientationKept)
        return if (tail == null) head else "$head $tail"
    }

    fun notSaved(reason: String): String = "Not saved: $reason."
}
