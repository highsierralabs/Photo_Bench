package com.highsierralabs.photobench.core.model

/**
 * (v1.1, OUT-8) The metadata viewer's value types: every value the app can read in a picture, grouped for reading. Separate
 * from [MetaReport], which stays "kinds only, never a value" (architecture.md §4), so nothing that logs or tests a report
 * can carry a value. Nothing here is logged, stored in a session or copied: these types live only while the viewer is open.
 *
 * The groups, in display order. Which group a field belongs to (the rule T02's lister follows; T09 shows the groups in this
 * order and leaves empty ones out):
 *
 * - [LOCATION]: every tag of the GPS IFD. GPSLatitude, GPSLongitude and GPSAltitude are one field each, a signed decimal
 *   with its Ref folded in (south, west and below sea level negative); their Ref tags are not listed on their own.
 * - [CAMERA]: Make, Model, LensMake, LensModel, LensSpecification.
 * - [DATES]: DateTime, DateTimeOriginal, DateTimeDigitized, OffsetTime, OffsetTimeOriginal, OffsetTimeDigitized, the
 *   SubSecTime tags; PNG tIME.
 * - [CAPTURE]: how the picture was taken: ExposureTime, FNumber, PhotographicSensitivity, FocalLength, ExposureProgram,
 *   ExposureBiasValue, Flash, MeteringMode, WhiteBalance, FocalLengthIn35mmFilm, ApertureValue, ShutterSpeedValue and the like.
 * - [IDENTITY]: serial numbers, owner and authorship: BodySerialNumber, LensSerialNumber, CameraOwnerName, Artist,
 *   Copyright, ImageUniqueID.
 * - [SOFTWARE]: Software, ProcessingSoftware, HostComputer.
 * - [EXIF_OTHER]: every other EXIF field, known or not (ExifVersion, ColorSpace, an unknown tag by number).
 * - [IPTC]: IPTC-IIM datasets (JPEG APP13; PNG "Raw profile type iptc").
 * - [COMMENTS]: JPEG COM segments; PNG tEXt, zTXt and iTXt chunks other than XMP and raw profiles; EXIF UserComment and
 *   ImageDescription.
 * - [XMP]: each XMP packet as text (extended XMP as its own field).
 */
enum class MetaGroup { LOCATION, CAMERA, DATES, CAPTURE, IDENTITY, SOFTWARE, EXIF_OTHER, IPTC, COMMENTS, XMP }

/** A block the viewer shows only as present, with its size: never decoded or shown. (An ICC profile is not metadata: not listed.) */
enum class BlockKind {
    /** C2PA content credentials: JPEG APP11 JUMBF, PNG caBX, WebP "C2PA". */
    CONTENT_CREDENTIALS,

    /** HDR gain map: a JPEG after the primary image's EOI, MPF and ISO 21496-1 segments, PNG gmAP/gdAT. */
    GAIN_MAP,

    /** EXIF MakerNote (0x927C). */
    MAKER_NOTES,

    /** The EXIF IFD1 thumbnail. */
    THUMBNAIL,

    /** A segment or chunk the app does not know. */
    UNKNOWN,
}

/**
 * One value, formatted for reading. [key] is stable and independent of wording, for tests and for telling fields apart:
 *
 * - an EXIF tag: its name as AndroidX ExifInterface's TAG_ constants spell it ("Make", "GPSLatitude",
 *   "PhotographicSensitivity", "BodySerialNumber"); a tag the lister does not know: "0x" and four upper-case hex digits
 *   ("0xBEEF");
 * - IPTC: "IPTC:<record>:<dataset>" ("IPTC:2:120"); a repeated dataset gives one field per occurrence, in file order;
 * - a JPEG comment: "COM"; PNG text: "PNG:<chunk type>:<keyword>" ("PNG:tEXt:Comment"); PNG tIME: "PNG:tIME";
 * - XMP: "XMP" (an extended XMP packet: "XMP:extended").
 *
 * [label] is what a person reads ("Camera maker", "Latitude"); [value] the display string (rationals as numbers, GPS as
 * signed decimal degrees, known enums by name, an unknown tag's raw value cut to a readable length; no thousands
 * separators). [toString] prints group, key and label only, never the value.
 */
data class MetaField(val group: MetaGroup, val key: String, val label: String, val value: String) {
    override fun toString(): String = "MetaField(group=$group, key=$key, label=$label)"
}

/**
 * A block shown only as present. [name] says what it is in plain words (never content read from it). [bytes] is how much of
 * the file it takes, container headers included: a JPEG segment from its marker to its end (all segments of the block
 * summed; a trailing gain map from its SOI to the end of the file), a PNG chunk with length, type and CRC, a WebP chunk with
 * its header and padding byte; inside EXIF, the value's bytes (count x the type's size; a thumbnail:
 * JPEGInterchangeFormatLength).
 */
data class MetaBlock(val kind: BlockKind, val name: String, val bytes: Long)

/**
 * Everything the lister read in one picture. [fields] in the lister's order (file order within a group); [complete] is false
 * when the walk stopped early on damaged or truncated data (what was read before is listed). [toString] prints the format,
 * the counts and [complete] only.
 */
data class MetaListing(
    val format: PictureFormat,
    val fields: List<MetaField>,
    val blocks: List<MetaBlock>,
    val complete: Boolean = true,
) {
    /** The groups that have at least one field, in display order. */
    val groups: List<MetaGroup> get() = MetaGroup.entries.filter { g -> fields.any { it.group == g } }

    /** The fields of [group], in the listing's order. */
    fun fieldsIn(group: MetaGroup): List<MetaField> = fields.filter { it.group == group }

    val isEmpty: Boolean get() = fields.isEmpty() && blocks.isEmpty()

    override fun toString(): String = "MetaListing(format=$format, fields=${fields.size}, blocks=${blocks.size}, complete=$complete)"

    companion object {
        fun empty(format: PictureFormat): MetaListing = MetaListing(format, emptyList(), emptyList())
    }
}

/**
 * (v1.1, OUT-8) The seam that hands a lister to the clean screen (T09) while T02 writes the real one, `MetaLister` in
 * core/meta. [list] reads the picture through [open], which returns a new stream at the file's start on every call (the
 * lister may call it more than once and closes every stream it opens). [format] is the picture's sniffed format
 * (`SourceRef.File.format`): JPEG, PNG and WEBP are walked; HEIF and OTHER give `MetaListing.empty(format)` (the clean
 * screen reads HEIC through ExifInterface itself). Blocking: a worker thread, never main. Damaged or truncated content never
 * throws: what was read comes back with `complete = false`. Only an IOException from [open] or the stream passes out. The
 * lister logs, stores and copies no value.
 */
fun interface MetadataLister {
    fun list(open: () -> java.io.InputStream, format: PictureFormat): MetaListing
}
