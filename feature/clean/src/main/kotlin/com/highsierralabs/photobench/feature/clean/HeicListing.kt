package com.highsierralabs.photobench.feature.clean

import androidx.exifinterface.media.ExifInterface
import com.highsierralabs.photobench.core.meta.MetaLister
import com.highsierralabs.photobench.core.model.BlockKind
import com.highsierralabs.photobench.core.model.MetaBlock
import com.highsierralabs.photobench.core.model.MetaField
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.MetaListing
import com.highsierralabs.photobench.core.model.PictureFormat
import java.io.IOException
import java.io.InputStream
import java.math.BigDecimal
import java.math.RoundingMode

/** What ExifInterface read from one file, as the HEIC listing needs it (an interface, so the mapping is tested on the JVM). */
internal interface ExifAttributes {
    /** ExifInterface.getAttribute(tag) through [HeicListing.guarded], or null. */
    fun attribute(tag: String): String?

    /** ExifInterface.getAttributeBytes(tag): the value's bytes as stored in the file (logs nothing), or null. */
    fun bytes(tag: String): ByteArray?

    /** The IFD1 thumbnail's length in bytes, or null when there is none. */
    val thumbnailBytes: Long?

    /** The MakerNote's length in bytes, or null when there is none. */
    val makerNoteBytes: Long?
}

/**
 * The metadata viewer's listing for HEIC/HEIF (OUT-8): core/meta does not walk HEIF, so the fields come from AndroidX
 * ExifInterface, as far as it reads them, grouped by the rule of MetaListing.kt's KDoc. The tag names are an explicit list,
 * not reflection over ExifInterface's TAG_ fields (the release build's shrinker may remove those). Logs nothing.
 *
 * No ExifInterface helper that logs values is called (review round 1, finding 1; ExifInterface 1.4.2's bytecode): its
 * coordinate helper logs both coordinates and refs with Log.w when a conversion fails, past any runCatching, and
 * getAttribute logs the GPS time stamp's array when it is not three rationals. Coordinates and altitude are converted here
 * from the rational strings; every getAttribute call is the one in [guarded].
 */
internal object HeicListing {
    private enum class Kind { TEXT, NUMBER, SECONDS, MM, F_NUMBER, EV, METRES, ENUM, DEGREES, COORDINATE, ALTITUDE, SPEED, DISTANCE }

    /** [ref]: the tag that gives the value's sign, unit or reference, folded into it (listed by itself only without a value). */
    private class Tag(val name: String, val group: MetaGroup, val label: String, val kind: Kind = Kind.TEXT, val ref: String? = null)

    private val TAGS: List<Tag> = listOf(
        // LOCATION: every GPS tag ExifInterface 1.4.2 exposes (finding 2), the Ref tags folded into their values.
        Tag("GPSLatitude", MetaGroup.LOCATION, "Latitude", Kind.COORDINATE, "GPSLatitudeRef"),
        Tag("GPSLongitude", MetaGroup.LOCATION, "Longitude", Kind.COORDINATE, "GPSLongitudeRef"),
        Tag("GPSAltitude", MetaGroup.LOCATION, "Altitude", Kind.ALTITUDE, "GPSAltitudeRef"),
        Tag("GPSTimeStamp", MetaGroup.LOCATION, "GPS time (UTC)"),
        Tag("GPSDateStamp", MetaGroup.LOCATION, "GPS date"),
        Tag("GPSProcessingMethod", MetaGroup.LOCATION, "Positioning method"),
        Tag("GPSSpeed", MetaGroup.LOCATION, "Speed", Kind.SPEED, "GPSSpeedRef"),
        Tag("GPSTrack", MetaGroup.LOCATION, "Direction of travel", Kind.DEGREES, "GPSTrackRef"),
        Tag("GPSImgDirection", MetaGroup.LOCATION, "Direction the camera faced", Kind.DEGREES, "GPSImgDirectionRef"),
        Tag("GPSDestLatitude", MetaGroup.LOCATION, "Subject latitude", Kind.COORDINATE, "GPSDestLatitudeRef"),
        Tag("GPSDestLongitude", MetaGroup.LOCATION, "Subject longitude", Kind.COORDINATE, "GPSDestLongitudeRef"),
        Tag("GPSDestBearing", MetaGroup.LOCATION, "Bearing to the subject", Kind.DEGREES, "GPSDestBearingRef"),
        Tag("GPSDestDistance", MetaGroup.LOCATION, "Distance to the subject", Kind.DISTANCE, "GPSDestDistanceRef"),
        Tag("GPSHPositioningError", MetaGroup.LOCATION, "Position error", Kind.METRES),
        Tag("GPSDOP", MetaGroup.LOCATION, "Precision (DOP)", Kind.NUMBER),
        Tag("GPSStatus", MetaGroup.LOCATION, "GPS status", Kind.ENUM),
        Tag("GPSMeasureMode", MetaGroup.LOCATION, "Measurement mode", Kind.ENUM),
        Tag("GPSDifferential", MetaGroup.LOCATION, "Differential correction", Kind.ENUM),
        Tag("GPSMapDatum", MetaGroup.LOCATION, "Map datum"),
        Tag("GPSAreaInformation", MetaGroup.LOCATION, "Area"),
        Tag("GPSSatellites", MetaGroup.LOCATION, "Satellites"),
        Tag("GPSVersionID", MetaGroup.LOCATION, "GPS version"),
        // CAMERA
        Tag("Make", MetaGroup.CAMERA, "Camera maker"),
        Tag("Model", MetaGroup.CAMERA, "Camera model"),
        Tag("LensMake", MetaGroup.CAMERA, "Lens maker"),
        Tag("LensModel", MetaGroup.CAMERA, "Lens model"),
        Tag("LensSpecification", MetaGroup.CAMERA, "Lens specification", Kind.NUMBER),
        // DATES
        Tag("DateTime", MetaGroup.DATES, "Changed"),
        Tag("DateTimeOriginal", MetaGroup.DATES, "Taken"),
        Tag("DateTimeDigitized", MetaGroup.DATES, "Digitized"),
        Tag("OffsetTime", MetaGroup.DATES, "Time zone (changed)"),
        Tag("OffsetTimeOriginal", MetaGroup.DATES, "Time zone (taken)"),
        Tag("OffsetTimeDigitized", MetaGroup.DATES, "Time zone (digitized)"),
        Tag("SubSecTime", MetaGroup.DATES, "Fraction of a second (changed)"),
        Tag("SubSecTimeOriginal", MetaGroup.DATES, "Fraction of a second (taken)"),
        Tag("SubSecTimeDigitized", MetaGroup.DATES, "Fraction of a second (digitized)"),
        // CAPTURE
        Tag("ExposureTime", MetaGroup.CAPTURE, "Exposure time", Kind.SECONDS),
        Tag("FNumber", MetaGroup.CAPTURE, "Aperture", Kind.F_NUMBER),
        Tag("PhotographicSensitivity", MetaGroup.CAPTURE, "ISO"),
        Tag("FocalLength", MetaGroup.CAPTURE, "Focal length", Kind.MM),
        Tag("FocalLengthIn35mmFilm", MetaGroup.CAPTURE, "Focal length (35 mm film)", Kind.MM),
        Tag("ExposureProgram", MetaGroup.CAPTURE, "Exposure program", Kind.ENUM),
        Tag("ExposureMode", MetaGroup.CAPTURE, "Exposure mode", Kind.ENUM),
        Tag("ExposureBiasValue", MetaGroup.CAPTURE, "Exposure compensation", Kind.EV),
        Tag("Flash", MetaGroup.CAPTURE, "Flash", Kind.ENUM),
        Tag("MeteringMode", MetaGroup.CAPTURE, "Metering", Kind.ENUM),
        Tag("WhiteBalance", MetaGroup.CAPTURE, "White balance", Kind.ENUM),
        Tag("LightSource", MetaGroup.CAPTURE, "Light source"),
        Tag("ApertureValue", MetaGroup.CAPTURE, "Aperture value (APEX)", Kind.NUMBER),
        Tag("MaxApertureValue", MetaGroup.CAPTURE, "Widest aperture (APEX)", Kind.NUMBER),
        Tag("ShutterSpeedValue", MetaGroup.CAPTURE, "Shutter speed value (APEX)", Kind.NUMBER),
        Tag("BrightnessValue", MetaGroup.CAPTURE, "Brightness value (APEX)", Kind.NUMBER),
        Tag("SubjectDistance", MetaGroup.CAPTURE, "Subject distance", Kind.METRES),
        Tag("DigitalZoomRatio", MetaGroup.CAPTURE, "Digital zoom", Kind.NUMBER),
        Tag("SceneCaptureType", MetaGroup.CAPTURE, "Scene type", Kind.ENUM),
        Tag("Contrast", MetaGroup.CAPTURE, "Contrast"),
        Tag("Saturation", MetaGroup.CAPTURE, "Saturation"),
        Tag("Sharpness", MetaGroup.CAPTURE, "Sharpness"),
        Tag("SensingMethod", MetaGroup.CAPTURE, "Sensing method"),
        // IDENTITY
        Tag("BodySerialNumber", MetaGroup.IDENTITY, "Camera serial number"),
        Tag("LensSerialNumber", MetaGroup.IDENTITY, "Lens serial number"),
        Tag("CameraOwnerName", MetaGroup.IDENTITY, "Camera owner"),
        Tag("Artist", MetaGroup.IDENTITY, "Author"),
        Tag("Copyright", MetaGroup.IDENTITY, "Copyright"),
        Tag("ImageUniqueID", MetaGroup.IDENTITY, "Unique picture ID"),
        // SOFTWARE
        Tag("Software", MetaGroup.SOFTWARE, "Software"),
        // EXIF_OTHER
        Tag("Orientation", MetaGroup.EXIF_OTHER, "Orientation", Kind.ENUM),
        Tag("ColorSpace", MetaGroup.EXIF_OTHER, "Colour space", Kind.ENUM),
        Tag("ExifVersion", MetaGroup.EXIF_OTHER, "EXIF version"),
        Tag("FlashpixVersion", MetaGroup.EXIF_OTHER, "Flashpix version"),
        Tag("PixelXDimension", MetaGroup.EXIF_OTHER, "Pixel width"),
        Tag("PixelYDimension", MetaGroup.EXIF_OTHER, "Pixel height"),
        Tag("XResolution", MetaGroup.EXIF_OTHER, "Horizontal resolution", Kind.NUMBER),
        Tag("YResolution", MetaGroup.EXIF_OTHER, "Vertical resolution", Kind.NUMBER),
        Tag("ResolutionUnit", MetaGroup.EXIF_OTHER, "Resolution unit"),
        Tag("YCbCrPositioning", MetaGroup.EXIF_OTHER, "YCbCr positioning"),
        Tag("ComponentsConfiguration", MetaGroup.EXIF_OTHER, "Components"),
        Tag("CompressedBitsPerPixel", MetaGroup.EXIF_OTHER, "Compressed bits per pixel", Kind.NUMBER),
        Tag("CustomRendered", MetaGroup.EXIF_OTHER, "Custom rendered"),
        Tag("SceneType", MetaGroup.EXIF_OTHER, "Scene"),
        Tag("FileSource", MetaGroup.EXIF_OTHER, "File source"),
        Tag("SubjectArea", MetaGroup.EXIF_OTHER, "Subject area"),
        Tag("SubjectLocation", MetaGroup.EXIF_OTHER, "Subject location"),
        Tag("InteroperabilityIndex", MetaGroup.EXIF_OTHER, "Interoperability index"),
        // COMMENTS
        Tag("ImageDescription", MetaGroup.COMMENTS, "Description"),
        Tag("UserComment", MetaGroup.COMMENTS, "Comment"),
        // XMP
        Tag("Xmp", MetaGroup.XMP, "XMP"),
    )

    private val COMPAT_DEFAULTS: Map<String, Set<String>> = mapOf("Orientation" to setOf("0", "1"), "LightSource" to setOf("0"))

    /** The longest value shown for one field (an XMP packet is kept whole). */
    private const val MAX_VALUE = 2000

    /** The listing of what [a] holds, grouped and formatted; [complete] as the read said. */
    fun listing(a: ExifAttributes, complete: Boolean = true): MetaListing {
        val fields = ArrayList<MetaField>()
        fun clean(tag: String): String? = a.attribute(tag)?.trim()?.trimEnd('\u0000')?.trim()?.takeIf { it.isNotEmpty() }
        val hidden = gpsZeroed(a)
        if (hidden) fields += MetaField(MetaGroup.LOCATION, MetaLister.GPS_HIDDEN_KEY, "Location", MetaLister.GPS_HIDDEN)
        for (t in TAGS) {
            if (hidden && t.group == MetaGroup.LOCATION) continue
            if (t.group == MetaGroup.XMP) {
                // D-37: a packet Android blanked, all or part, is said so as core/meta says it (an all-NUL one would
                // otherwise vanish in clean()); any other packet is shown as ExifInterface gives it, as before.
                val shown = a.bytes(t.name)?.let { xmpHidden(it) } ?: clean(t.name)
                if (shown != null) fields += MetaField(t.group, t.name, t.label, shown)
                continue
            }
            val ref = t.ref?.let { clean(it) }
            val raw = clean(t.name)
            if (raw == null) {
                // A ref with no value is still something the file holds.
                if (t.ref != null && ref != null) fields += MetaField(t.group, t.ref, "${t.label} reference", cut(ref))
                continue
            }
            // ExifInterface fills a few values in by itself (addDefaultValuesForCompatibility: Orientation 0, LightSource 0,
            // ImageWidth and ImageLength 0) and takes Orientation from the HEIF container (1 when nothing turns it): such a
            // value says nothing about the file, so it is shown only when it does.
            if (t.name in COMPAT_DEFAULTS && raw in COMPAT_DEFAULTS.getValue(t.name)) continue
            val value = cut(format(t.name, t.kind, raw, ref))
            fields += MetaField(t.group, t.name, t.label, value)
        }
        // MetaGroup order, the list's order inside a group.
        val ordered = MetaGroup.entries.flatMap { g -> fields.filter { it.group == g } }
        val blocks = buildList {
            a.thumbnailBytes?.takeIf { it > 0 }?.let { add(MetaBlock(BlockKind.THUMBNAIL, "Thumbnail", it)) }
            a.makerNoteBytes?.takeIf { it > 0 }?.let { add(MetaBlock(BlockKind.MAKER_NOTES, "Maker notes", it)) }
        }
        return MetaListing(PictureFormat.HEIF, ordered, blocks, complete)
    }

    private val GPS_TAGS: List<String> = TAGS.filter { it.group == MetaGroup.LOCATION }.flatMap { listOfNotNull(it.name, it.ref) }

    /** The GPS tags whose EXIF type is RATIONAL (ExifInterface skips an entry of another type, UNDEFINED aside). */
    private val GPS_RATIONALS = setOf(
        "GPSLatitude", "GPSLongitude", "GPSAltitude", "GPSTimeStamp", "GPSDOP", "GPSSpeed", "GPSTrack", "GPSImgDirection",
        "GPSDestLatitude", "GPSDestLongitude", "GPSDestBearing", "GPSDestDistance", "GPSHPositioningError",
    )

    /** core/meta's REDACTION_SCAN: past this many GPS value bytes the block is not called hidden. */
    private const val REDACTION_SCAN = 1 shl 16

    /**
     * True when the GPS IFD is what Android serves an app without ACCESS_MEDIA_LOCATION (D-37): core/meta's rule for JPEG,
     * PNG and WebP, over the value bytes as stored ([ExifAttributes.bytes]): at least one rational-typed GPS tag with a
     * value, and every GPS tag's value bytes zero. Bytes, not getAttribute's strings: ExifInterface 1.4.2's Rational turns a
     * zero denominator into 0/1, so a zeroed rational and a real 0 read alike ("0/1"); in bytes a real 0/1 has a non-zero
     * denominator. A value given without its bytes (not seen from ExifInterface) is not known to be zero.
     */
    private fun gpsZeroed(a: ExifAttributes): Boolean {
        val present = GPS_TAGS.mapNotNull { t -> a.bytes(t)?.let { t to it } }
        if (present.none { (t, b) -> t in GPS_RATIONALS && b.isNotEmpty() }) return false
        var budget = REDACTION_SCAN
        for ((_, b) in present) {
            if (b.size > budget) return false
            budget -= b.size
            if (b.any { it.toInt() != 0 }) return false
        }
        val withBytes = present.map { it.first }.toSet()
        return GPS_TAGS.none { it !in withBytes && a.attribute(it) != null }
    }

    /** core/meta's Text.XMP_CUT and Text.MARK (internal there). */
    private const val XMP_CUT = 20_000
    private const val CUT_MARK = " ... (cut)"
    private val XPACKET = Regex("<\\?xpacket[^>]*\\?>")
    private val NUL_RUN = Regex("\u0000+")

    /**
     * D-37 for a HEIC's XMP [b]: MetaLister.XMP_HIDDEN when Android blanked all of it, XMP_PART_HIDDEN and the marked text
     * when it blanked a part, null when it did not. Built as core/meta's Text.xmpShown and Hints.xmpBlanking build it
     * (both internal to core/meta, so the rule is repeated here): only NULs and XML whitespace with at least one NUL is all;
     * a NUL before the last other byte is part.
     */
    fun xmpHidden(b: ByteArray): String? {
        var last = b.size - 1
        while (last >= 0 && b[last].toInt() == 0) last--
        val trailing = last < b.size - 1
        var inner = false
        var other = false
        for (i in 0..last) when (b[i].toInt()) {
            0 -> inner = true
            0x20, 0x09, 0x0A, 0x0D -> Unit
            else -> other = true
        }
        if (!other) return if (inner || trailing) MetaLister.XMP_HIDDEN else null
        if (!inner) return null
        val max = XMP_CUT - MetaLister.XMP_PART_HIDDEN.length
        val raw = String(b, 0, last + 1, Charsets.UTF_8)
        val marked = XPACKET.replace(NUL_RUN.replace(raw, MetaLister.XMP_HIDDEN_MARK).trimStart('﻿'), "")
        val t = marked.filter { !((it < ' ' && it != '\n' && it != '\t' && it != '\r') || it == '\u007F') }.trim()
        val shown = if (t.length > max) {
            var k = max
            if (Character.isHighSurrogate(t[k - 1])) k--
            t.substring(0, k).trimEnd() + CUT_MARK
        } else {
            t
        }
        return MetaLister.XMP_PART_HIDDEN + shown
    }

    private fun cut(s: String): String = if (s.length > MAX_VALUE) s.take(MAX_VALUE) + "…" else s

    /** A value as a person reads it; [ref] is its Ref tag's value, when it has one. */
    private fun format(tag: String, kind: Kind, raw: String, ref: String? = null): String = when (kind) {
        Kind.TEXT -> raw
        Kind.NUMBER -> numbers(raw)
        Kind.SECONDS -> "${numbers(raw)} s"
        Kind.MM -> "${numbers(raw)} mm"
        Kind.F_NUMBER -> "f/${numbers(raw)}"
        Kind.EV -> "${numbers(raw)} EV"
        Kind.METRES -> "${numbers(raw)} m"
        Kind.DEGREES -> "${numbers(raw)}°" + when (ref?.uppercase()) {
            null -> ""
            "T" -> " (true north)"
            "M" -> " (magnetic north)"
            else -> " ($ref)"
        }
        Kind.ENUM -> enumName(tag, raw)?.let { "$it ($raw)" } ?: raw
        Kind.COORDINATE -> coordinate(raw, ref)?.let { "${decimal(it, 7)}°" } ?: (numbers(raw) + (ref?.let { " ($it)" } ?: ""))
        Kind.ALTITUDE -> {
            val m = single(raw)
            when {
                m == null -> "${numbers(raw)} m" + (ref?.let { " ($it)" } ?: "")
                ref == null || ref == "0" -> "${decimal(m, 3)} m"
                ref == "1" -> "${decimal(-m, 3)} m"
                else -> "${decimal(m, 3)} m ($ref)"
            }
        }
        Kind.SPEED -> numbers(raw) + when (ref?.uppercase()) {
            null -> ""
            "K" -> " km/h"
            "M" -> " mph"
            "N" -> " knots"
            else -> " ($ref)"
        }
        Kind.DISTANCE -> numbers(raw) + when (ref?.uppercase()) {
            null -> ""
            "K" -> " km"
            "M" -> " miles"
            "N" -> " nautical miles"
            else -> " ($ref)"
        }
    }

    /** One rational or decimal as a Double, or null. */
    private fun single(raw: String): Double? {
        val p = raw.trim()
        RATIONAL.matchEntire(p)?.let { m ->
            val den = m.groupValues[2].toDoubleOrNull() ?: return null
            val num = m.groupValues[1].toDoubleOrNull() ?: return null
            return if (den == 0.0) null else (num / den).takeIf { it.isFinite() }
        }
        return p.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    /**
     * Signed decimal degrees from EXIF's "d/1,m/1,s/100" and its ref (N or E positive, S or W negative), or null when either
     * is not in that form: the value is then shown as written. Converted here, never by ExifInterface (finding 1).
     */
    fun coordinate(raw: String, ref: String?): Double? {
        val sign = when (ref?.trim()?.uppercase()) {
            "N", "E" -> 1.0
            "S", "W" -> -1.0
            else -> return null
        }
        val parts = raw.split(',')
        if (parts.size != 3) return null
        val (d, m, s) = parts.map { single(it) ?: return null }
        return (sign * (d + m / 60.0 + s / 3600.0)).takeIf { it.isFinite() }
    }

    /** "435/100" to "4.35"; "12/1,30/1,0/1" to "12, 30, 0"; anything else as given. */
    fun numbers(raw: String): String = raw.split(',').joinToString(", ") { part ->
        val p = part.trim()
        val m = RATIONAL.matchEntire(p)
        when {
            m != null -> {
                val den = m.groupValues[2].toBigDecimal()
                if (den.signum() == 0) p else decimal(m.groupValues[1].toBigDecimal().divide(den, 6, RoundingMode.HALF_UP))
            }
            p.toDoubleOrNull() != null && p.toDouble().isFinite() -> decimal(p.toDouble(), 6)
            else -> p
        }
    }

    private val RATIONAL = Regex("""(-?\d+)/(-?\d+)""")

    private fun decimal(x: Double, scale: Int): String = decimal(BigDecimal(x).setScale(scale, RoundingMode.HALF_UP))

    private fun decimal(x: BigDecimal): String = x.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString()

    /** The few enums a person may want by name (EXIF 2.32's values); null when unknown. */
    private fun enumName(tag: String, raw: String): String? {
        if (tag == "GPSStatus") return when (raw.uppercase()) { "A" -> "measuring"; "V" -> "interrupted"; else -> null }
        val n = raw.toIntOrNull() ?: return null
        return when (tag) {
            "GPSMeasureMode" -> when (n) { 2 -> "2D"; 3 -> "3D"; else -> null }
            "GPSDifferential" -> when (n) { 0 -> "no correction"; 1 -> "corrected"; else -> null }
            "Orientation" -> when (n) {
                1 -> "upright"; 2 -> "mirrored"; 3 -> "upside down"; 4 -> "upside down, mirrored"
                5 -> "turned, mirrored"; 6 -> "turned right"; 7 -> "turned, mirrored"; 8 -> "turned left"; else -> null
            }
            "ColorSpace" -> when (n) { 1 -> "sRGB"; 65535 -> "uncalibrated"; else -> null }
            "WhiteBalance" -> when (n) { 0 -> "auto"; 1 -> "manual"; else -> null }
            "ExposureMode" -> when (n) { 0 -> "auto"; 1 -> "manual"; 2 -> "auto bracket"; else -> null }
            "ExposureProgram" -> when (n) {
                0 -> "not defined"; 1 -> "manual"; 2 -> "normal"; 3 -> "aperture priority"; 4 -> "shutter priority"
                5 -> "creative"; 6 -> "action"; 7 -> "portrait"; 8 -> "landscape"; else -> null
            }
            "MeteringMode" -> when (n) {
                0 -> "unknown"; 1 -> "average"; 2 -> "centre weighted"; 3 -> "spot"; 4 -> "multi-spot"; 5 -> "pattern"
                6 -> "partial"; 255 -> "other"; else -> null
            }
            "SceneCaptureType" -> when (n) { 0 -> "standard"; 1 -> "landscape"; 2 -> "portrait"; 3 -> "night"; else -> null }
            "Flash" -> if (n and 1 == 1) "fired" else "did not fire"
            else -> null
        }
    }

    /**
     * Reads [open]'s stream with ExifInterface. A read that throws gives what is known: nothing, with complete = false.
     * Blocking: call it off the main thread.
     */
    fun read(open: () -> InputStream): MetaListing {
        val exif = try {
            open().use { ExifInterface(it) }
        } catch (e: IOException) {
            return MetaListing(PictureFormat.HEIF, emptyList(), emptyList(), complete = false)
        } catch (e: RuntimeException) {
            return MetaListing(PictureFormat.HEIF, emptyList(), emptyList(), complete = false)
        }
        return listing(attributes(exif))
    }

    /** Shown for a GPS time stamp that is there but not three rationals (its value is not read: see [guarded]). */
    const val UNREADABLE: String = "(in the file, not in a readable form)"

    private const val GPS_TIME_STAMP = "GPSTimeStamp"

    /**
     * getAttribute(tag) as [get] gives it, never letting ExifInterface 1.4.2 log a value: it logs the GPS time stamp's whole
     * array when the stamp is not three rationals, so that tag is asked for only when its raw value ([rawBytes]) is 24
     * bytes, and is [UNREADABLE] otherwise. Any throw is null.
     */
    fun guarded(tag: String, get: (String) -> String?, rawBytes: (String) -> ByteArray?): String? {
        if (tag == GPS_TIME_STAMP) {
            val bytes = runCatching { rawBytes(tag) }.getOrNull() ?: return null
            if (bytes.size != 24) return UNREADABLE
            return runCatching { get(tag) }.getOrNull() ?: UNREADABLE
        }
        return runCatching { get(tag) }.getOrNull()
    }

    /** ExifInterface's attribute through [guarded]: the one getAttribute call of this module. */
    fun guardedAttribute(exif: ExifInterface, tag: String): String? = guarded(tag, { exif.getAttribute(it) }, { exif.getAttributeBytes(it) })

    /** The ExifAttributes of an ExifInterface (each getter guarded: ExifInterface may throw on odd data). */
    fun attributes(exif: ExifInterface): ExifAttributes = object : ExifAttributes {
        override fun attribute(tag: String): String? = guardedAttribute(exif, tag)
        override fun bytes(tag: String): ByteArray? = runCatching { exif.getAttributeBytes(tag) }.getOrNull()
        override val thumbnailBytes: Long? = if (runCatching { exif.hasThumbnail() }.getOrDefault(false)) {
            runCatching { exif.thumbnailRange?.get(1) }.getOrNull() ?: runCatching { exif.thumbnailBytes?.size?.toLong() }.getOrNull()
        } else {
            null
        }
        override val makerNoteBytes: Long? = runCatching { exif.getAttributeBytes(ExifInterface.TAG_MAKER_NOTE)?.size?.toLong() }.getOrNull()
    }
}
