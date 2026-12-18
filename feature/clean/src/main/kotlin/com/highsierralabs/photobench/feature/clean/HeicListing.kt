package com.highsierralabs.photobench.feature.clean

import androidx.exifinterface.media.ExifInterface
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
    /** ExifInterface.getAttribute(tag), or null. */
    fun attribute(tag: String): String?

    /** Signed decimal degrees (latitude, longitude), or null. */
    val latLong: DoubleArray?

    /** Signed metres (below sea level negative), or null when the file has no altitude. */
    val altitude: Double?

    /** The IFD1 thumbnail's length in bytes, or null when there is none. */
    val thumbnailBytes: Long?

    /** The MakerNote's length in bytes, or null when there is none. */
    val makerNoteBytes: Long?
}

/**
 * The metadata viewer's listing for HEIC/HEIF (OUT-8): core/meta does not walk HEIF, so the fields come from AndroidX
 * ExifInterface, as far as it reads them, grouped by the rule of MetaListing.kt's KDoc. The tag names are an explicit list,
 * not reflection over ExifInterface's TAG_ fields (the release build's shrinker may remove those). Logs nothing.
 */
internal object HeicListing {
    private enum class Kind { TEXT, NUMBER, SECONDS, MM, F_NUMBER, EV, METRES, ENUM, DEGREES }

    private class Tag(val name: String, val group: MetaGroup, val label: String, val kind: Kind = Kind.TEXT)

    private val TAGS: List<Tag> = listOf(
        // LOCATION (latitude, longitude and altitude come from latLong and altitude, the Ref tags folded in)
        Tag("GPSTimeStamp", MetaGroup.LOCATION, "GPS time (UTC)"),
        Tag("GPSDateStamp", MetaGroup.LOCATION, "GPS date"),
        Tag("GPSProcessingMethod", MetaGroup.LOCATION, "Positioning method"),
        Tag("GPSSpeed", MetaGroup.LOCATION, "Speed", Kind.NUMBER),
        Tag("GPSTrack", MetaGroup.LOCATION, "Direction of travel", Kind.DEGREES),
        Tag("GPSImgDirection", MetaGroup.LOCATION, "Direction the camera faced", Kind.DEGREES),
        Tag("GPSDestBearing", MetaGroup.LOCATION, "Bearing to the subject", Kind.DEGREES),
        Tag("GPSHPositioningError", MetaGroup.LOCATION, "Position error", Kind.METRES),
        Tag("GPSMapDatum", MetaGroup.LOCATION, "Map datum"),
        Tag("GPSAreaInformation", MetaGroup.LOCATION, "Area"),
        Tag("GPSSatellites", MetaGroup.LOCATION, "Satellites"),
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
        a.latLong?.takeIf { it.size == 2 && it.all { d -> d.isFinite() } }?.let { (lat, lon) ->
            fields += MetaField(MetaGroup.LOCATION, "GPSLatitude", "Latitude", "${decimal(lat, 7)}°")
            fields += MetaField(MetaGroup.LOCATION, "GPSLongitude", "Longitude", "${decimal(lon, 7)}°")
        }
        a.altitude?.takeIf { it.isFinite() }?.let { fields += MetaField(MetaGroup.LOCATION, "GPSAltitude", "Altitude", "${decimal(it, 3)} m") }
        for (t in TAGS) {
            val raw = a.attribute(t.name)?.trim()?.trimEnd('\u0000')?.takeIf { it.isNotEmpty() } ?: continue
            // ExifInterface fills a few values in by itself (addDefaultValuesForCompatibility: Orientation 0, LightSource 0,
            // ImageWidth and ImageLength 0) and takes Orientation from the HEIF container (1 when nothing turns it): such a
            // value says nothing about the file, so it is shown only when it does.
            if (t.name in COMPAT_DEFAULTS && raw in COMPAT_DEFAULTS.getValue(t.name)) continue
            val value = if (t.group == MetaGroup.XMP) raw else format(t.name, t.kind, raw).let { if (it.length > MAX_VALUE) it.take(MAX_VALUE) + "…" else it }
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

    /** A value as a person reads it. */
    private fun format(tag: String, kind: Kind, raw: String): String = when (kind) {
        Kind.TEXT -> raw
        Kind.NUMBER -> numbers(raw)
        Kind.SECONDS -> "${numbers(raw)} s"
        Kind.MM -> "${numbers(raw)} mm"
        Kind.F_NUMBER -> "f/${numbers(raw)}"
        Kind.EV -> "${numbers(raw)} EV"
        Kind.METRES -> "${numbers(raw)} m"
        Kind.DEGREES -> "${numbers(raw)}°"
        Kind.ENUM -> enumName(tag, raw)?.let { "$it ($raw)" } ?: raw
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
        val n = raw.toIntOrNull() ?: return null
        return when (tag) {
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

    /** The ExifAttributes of an ExifInterface (each getter guarded: ExifInterface may throw on odd data). */
    fun attributes(exif: ExifInterface): ExifAttributes = object : ExifAttributes {
        override fun attribute(tag: String): String? = runCatching { exif.getAttribute(tag) }.getOrNull()
        override val latLong: DoubleArray? = runCatching { exif.latLong }.getOrNull()
        override val altitude: Double? =
            if (runCatching { exif.getAttribute(ExifInterface.TAG_GPS_ALTITUDE) }.getOrNull() == null) null
            else runCatching { exif.getAltitude(Double.NaN) }.getOrNull()?.takeIf { it.isFinite() }
        override val thumbnailBytes: Long? = if (runCatching { exif.hasThumbnail() }.getOrDefault(false)) {
            runCatching { exif.thumbnailRange?.get(1) }.getOrNull() ?: runCatching { exif.thumbnailBytes?.size?.toLong() }.getOrNull()
        } else {
            null
        }
        override val makerNoteBytes: Long? = runCatching { exif.getAttributeBytes(ExifInterface.TAG_MAKER_NOTE)?.size?.toLong() }.getOrNull()
    }
}
