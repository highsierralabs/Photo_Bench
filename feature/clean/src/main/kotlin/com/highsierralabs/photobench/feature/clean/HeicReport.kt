package com.highsierralabs.photobench.feature.clean

import androidx.exifinterface.media.ExifInterface
import com.highsierralabs.photobench.core.model.CleanBlocker
import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.MetaReport
import com.highsierralabs.photobench.core.model.PictureFormat
import java.io.InputStream

/** The tags a reader found: name to value (values are only tested for presence and never shown), and the thumbnail. */
internal interface TagSource {
    val tags: Map<String, String>
    val hasThumbnail: Boolean
}

/**
 * The HEIC report (T09 §5 M1): core/meta does not walk HEIF, so the kinds come from ExifInterface. Pure over [TagSource].
 * Tag names are ExifInterface's (written out here so the mapping is testable on the JVM).
 */
internal object HeicReport {
    private val LOCATION = setOf(
        "GPSLatitude", "GPSLongitude", "GPSAltitude", "GPSDestLatitude", "GPSDestLongitude", "GPSAreaInformation",
        "GPSProcessingMethod", "GPSTimeStamp", "GPSDateStamp", "GPSSpeed", "GPSTrack", "GPSImgDirection", "GPSDestBearing",
        "GPSDestDistance", "GPSSatellites", "GPSMapDatum", "GPSHPositioningError",
        // Review round 1, finding 2's sibling: the rest of the GPS tags ExifInterface 1.4.2 exposes (GPSVersionID stays structural).
        "GPSLatitudeRef", "GPSLongitudeRef", "GPSAltitudeRef", "GPSStatus", "GPSMeasureMode", "GPSDOP", "GPSSpeedRef", "GPSTrackRef",
        "GPSImgDirectionRef", "GPSDestLatitudeRef", "GPSDestLongitudeRef", "GPSDestBearingRef", "GPSDestDistanceRef", "GPSDifferential",
    )
    private val CAMERA = setOf(
        "Make", "Model", "LensMake", "LensModel", "LensSerialNumber", "LensSpecification", "BodySerialNumber", "MakerNote",
        "FNumber", "ApertureValue", "ExposureTime", "ShutterSpeedValue", "PhotographicSensitivity", "ISOSpeedRatings",
        "FocalLength", "FocalLengthIn35mmFilm", "ExposureProgram", "ExposureBiasValue", "MeteringMode", "WhiteBalance",
    )
    private val DATES = setOf(
        "DateTime", "DateTimeOriginal", "DateTimeDigitized", "OffsetTime", "OffsetTimeOriginal", "OffsetTimeDigitized",
        "SubSecTime", "SubSecTimeOriginal", "SubSecTimeDigitized",
    )
    private val SOFTWARE = setOf("Software", "ProcessingSoftware")
    private val AUTHOR = setOf("Artist", "Copyright", "CameraOwnerName")
    private val COMMENTS = setOf("ImageDescription", "UserComment")
    private val XMP = setOf("Xmp")
    private const val ORIENTATION = "Orientation"

    /** Tags that describe the picture's own pixels, or that ExifInterface fills in by itself: not metadata a person would mind. */
    private val STRUCTURAL = setOf(
        "ImageWidth", "ImageLength", "PixelXDimension", "PixelYDimension", "BitsPerSample", "Compression",
        "PhotometricInterpretation", "SamplesPerPixel", "PlanarConfiguration", "YCbCrSubSampling", "YCbCrPositioning",
        "XResolution", "YResolution", "ResolutionUnit", "ColorSpace", "ExifVersion", "FlashpixVersion", "ComponentsConfiguration",
        "InteroperabilityIndex", "ThumbnailImageWidth", "ThumbnailImageLength", "JPEGInterchangeFormat", "JPEGInterchangeFormatLength",
        "ExifIFDPointer", "GPSInfoIFDPointer", "InteroperabilityIFDPointer", "SubIFDPointer", "NewSubfileType", "SubfileType",
        "StripOffsets", "StripByteCounts", "RowsPerStrip", "GPSVersionID", "LightSource",
    )

    fun kinds(source: TagSource): Set<MetaKind> {
        val present = source.tags.filterValues { it.isNotBlank() }.keys
        val out = LinkedHashSet<MetaKind>()
        for (tag in present) {
            when {
                tag in LOCATION -> out += MetaKind.LOCATION
                tag in CAMERA -> out += MetaKind.CAMERA
                tag in DATES -> out += MetaKind.DATES
                tag in SOFTWARE -> out += MetaKind.SOFTWARE
                tag in AUTHOR -> out += MetaKind.AUTHOR
                tag in COMMENTS -> out += MetaKind.COMMENTS
                tag in XMP -> out += MetaKind.XMP
                tag == ORIENTATION -> if (orientationOf(source) != 1) out += MetaKind.ORIENTATION
                tag in STRUCTURAL -> Unit
                else -> if (source.tags[tag] != "0") out += MetaKind.OTHER
            }
        }
        if (source.hasThumbnail) out += MetaKind.THUMBNAIL
        return out
    }

    fun orientationOf(source: TagSource): Int = source.tags[ORIENTATION]?.trim()?.toIntOrNull()?.takeIf { it in 1..8 } ?: 1

    /** Not cleanable losslessly (NOT_LOSSLESS); kept is therefore empty: the JPEG copy is upright and needs no field. */
    fun report(source: TagSource): MetaReport =
        MetaReport(PictureFormat.HEIF, kinds(source), orientationOf(source), false, 0L, false, CleanBlocker.NOT_LOSSLESS)

    /** Other identifying tags, read so that they show as "other metadata". */
    private val OTHER_READ = setOf("ImageUniqueID", "SubjectArea", "SubjectLocation", "SubjectDistance")

    /**
     * Every tag the mapping reads. An explicit list, not reflection over ExifInterface's TAG_ fields: the release build's
     * shrinker may remove those fields.
     */
    internal val READ: List<String> = (LOCATION + CAMERA + DATES + SOFTWARE + AUTHOR + COMMENTS + XMP + ORIENTATION + OTHER_READ).toList()

    /** What ExifInterface reads from a stream on the stored copy. */
    fun read(input: InputStream): TagSource {
        val exif = ExifInterface(input)
        val tags = LinkedHashMap<String, String>()
        // Through the guarded accessor: no ExifInterface call that logs a value (review round 1, finding 1).
        for (tag in READ) HeicListing.guardedAttribute(exif, tag)?.let { tags[tag] = it }
        val thumb = runCatching { exif.hasThumbnail() }.getOrDefault(false)
        return object : TagSource {
            override val tags: Map<String, String> = tags
            override val hasThumbnail: Boolean = thumb
        }
    }
}
