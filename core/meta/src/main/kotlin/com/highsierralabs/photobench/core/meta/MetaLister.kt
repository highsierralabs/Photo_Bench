package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.model.MetaListing
import com.highsierralabs.photobench.core.model.MetadataLister
import com.highsierralabs.photobench.core.model.PictureFormat
import java.io.InputStream
import java.util.concurrent.CancellationException

/**
 * (v1.1, OUT-8) The metadata viewer's lister: every value the app can read in a JPEG, PNG or WebP, grouped and formatted by
 * the rules in `MetaListing`'s KDoc. It runs the same walks as [Meta.report] and [Meta.strip] (one stream, one 64 KiB
 * buffer plus one segment or chunk at a time), with a listing sink attached.
 *
 * - JPEG: EXIF (IFD0, Exif, GPS, Interop; IFD1's thumbnail as a block; the maker note as a block), XMP and extended XMP as
 *   text, IPTC-IIM datasets from APP13, COM comments; content credentials (APP11), gain map (MPF, ISO 21496-1, the image after
 *   the primary EOI) and every other APPn but JFIF, ICC and Adobe as blocks with their size.
 * - PNG: tEXt, zTXt and iTXt (XMP and raw profiles decoded; other keywords in the group of their meaning, `Png.textGroup`),
 *   eXIf, tIME; caBX, gmAP/gdAT and other ancillary chunks as blocks.
 * - Dates (v1.1 fixes): EXIF date-times as `YYYY-MM-DD HH:MM:SS` with their OffsetTime, IPTC dates and times likewise;
 *   anything that does not parse as written.
 * - WebP: EXIF and XMP chunks (in ANMF frames too); C2PA and unknown chunks as blocks.
 * - HEIF and OTHER: [MetaListing.empty] (the clean screen reads HEIC through ExifInterface).
 *
 * Calls [open] once and closes the stream. Blocking: a worker thread. Damaged or truncated content never throws: what was
 * read comes back with `complete = false`, as does a stream whose content is not [format]. Only an IOException from the
 * stream (and a CancellationException) passes out. Nothing is logged, stored or copied.
 */
object MetaLister : MetadataLister {
    private const val BUFFER = 1 shl 16

    override fun list(open: () -> InputStream, format: PictureFormat): MetaListing {
        if (format != PictureFormat.JPEG && format != PictureFormat.PNG && format != PictureFormat.WEBP) return MetaListing.empty(format)
        val sink = ListingSink()
        var complete = true
        open().use { s ->
            val r = Reader(s, ByteArray(BUFFER))
            if (PictureFormat.sniff(r.head(32)) != format) return MetaListing(format, emptyList(), emptyList(), complete = false)
            val found = Found(format, sink)
            val scratch = ByteArray(BUFFER)
            try {
                when (format) {
                    PictureFormat.JPEG -> Jpeg.walk(r, found, scratch, headersOnly = false)
                    PictureFormat.PNG -> Png.walk(r, found, scratch)
                    else -> Webp.walk(r, found, scratch)
                }
            } catch (e: MetaException) {
                complete = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                complete = false
            }
        }
        return sink.finish(format, complete)
    }
}
