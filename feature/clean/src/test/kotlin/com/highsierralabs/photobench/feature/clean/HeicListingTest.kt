package com.highsierralabs.photobench.feature.clean

import com.highsierralabs.photobench.core.model.BlockKind
import com.highsierralabs.photobench.core.model.MetaBlock
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.MetaListing
import com.highsierralabs.photobench.core.model.PictureFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** The HEIC listing's mapping (OUT-8): ExifInterface's strings, as its getAttribute gives them, to groups, labels and values. */
class HeicListingTest {
    private class Fake(
        val tags: Map<String, String> = emptyMap(),
        override val thumbnailBytes: Long? = null,
        override val makerNoteBytes: Long? = null,
        val raw: Map<String, ByteArray> = emptyMap(),
    ) : ExifAttributes {
        override fun attribute(tag: String): String? = tags[tag]
        override fun bytes(tag: String): ByteArray? = raw[tag]
    }

    /**
     * One IFD entry as ExifInterface 1.4.2 holds it: its format and its value bytes (big-endian). [string] is what
     * getAttribute returns for it, by the library's bytecode (javap -c, ExifAttribute.getValue and getStringValue,
     * ExifInterface.getAttribute and Rational's constructor): BYTE and UNDEFINED give "0" or "1" for one byte of 0 or 1 and
     * the bytes as US-ASCII otherwise (NULs kept); ASCII stops at the first NUL (a zeroed ref is ""); SHORT is the numbers
     * joined with ","; RATIONAL is "n/d" joined with ",", a zero denominator becoming 0/1 (so a zeroed rational is "0/1");
     * GPSTimeStamp of three rationals is "%02d:%02d:%02d".
     */
    private class Entry(val tag: String, val format: Int, val bytes: ByteArray) {
        val string: String get() = when (format) {
            BYTE, UNDEFINED -> if (bytes.size == 1 && bytes[0] in 0..1) "${bytes[0]}" else String(bytes, Charsets.US_ASCII)
            ASCII -> buildString { for (c in bytes) { if (c.toInt() == 0) break; append(if (c >= 32) c.toInt().toChar() else '?') } }
            SHORT -> (0 until bytes.size / 2).joinToString(",") { "${u(it * 2) shl 8 or u(it * 2 + 1)}" }
            RATIONAL -> {
                val r = (0 until bytes.size / 8).map { i -> u32(i * 8) to u32(i * 8 + 4) }.map { (n, d) -> if (d == 0L) 0L to 1L else n to d }
                if (tag == "GPSTimeStamp" && r.size == 3) r.joinToString(":") { (n, d) -> "%02d".format((n / d).toInt()) }
                else r.joinToString(",") { (n, d) -> "$n/$d" }
            }
            else -> error("format $format")
        }

        private fun u(i: Int) = bytes[i].toInt() and 0xFF
        private fun u32(i: Int) = (u(i).toLong() shl 24) or (u(i + 1).toLong() shl 16) or (u(i + 2).toLong() shl 8) or u(i + 3).toLong()

        companion object {
            const val BYTE = 1
            const val ASCII = 2
            const val SHORT = 3
            const val RATIONAL = 5
            const val UNDEFINED = 7

            fun ascii(tag: String, s: String) = Entry(tag, ASCII, (s + "\u0000").toByteArray(Charsets.US_ASCII))
            fun rationals(tag: String, vararg nd: Long) = Entry(tag, RATIONAL, ByteArray(nd.size * 4).also { b ->
                for ((i, v) in nd.withIndex()) for (k in 0..3) b[i * 4 + k] = (v shr (24 - 8 * k)).toByte()
            })
            fun zero(tag: String, format: Int, size: Int) = Entry(tag, format, ByteArray(size))
        }
    }

    private fun fakeOf(entries: List<Entry>) = Fake(tags = entries.associate { it.tag to it.string }, raw = entries.associate { it.tag to it.bytes })

    /** A full GPS IFD after MediaProvider zeroed its values: entries kept (formats and counts as EXIF 2.32), every byte 0. */
    private val zeroedGps: List<Entry> = listOf(
        Entry.zero("GPSVersionID", Entry.BYTE, 4), Entry.zero("GPSLatitudeRef", Entry.ASCII, 2), Entry.zero("GPSLatitude", Entry.RATIONAL, 24),
        Entry.zero("GPSLongitudeRef", Entry.ASCII, 2), Entry.zero("GPSLongitude", Entry.RATIONAL, 24), Entry.zero("GPSAltitudeRef", Entry.BYTE, 1),
        Entry.zero("GPSAltitude", Entry.RATIONAL, 8), Entry.zero("GPSTimeStamp", Entry.RATIONAL, 24), Entry.zero("GPSSatellites", Entry.ASCII, 3),
        Entry.zero("GPSStatus", Entry.ASCII, 2), Entry.zero("GPSMeasureMode", Entry.ASCII, 2), Entry.zero("GPSDOP", Entry.RATIONAL, 8),
        Entry.zero("GPSSpeedRef", Entry.ASCII, 2), Entry.zero("GPSSpeed", Entry.RATIONAL, 8), Entry.zero("GPSImgDirectionRef", Entry.ASCII, 2),
        Entry.zero("GPSImgDirection", Entry.RATIONAL, 8), Entry.zero("GPSMapDatum", Entry.ASCII, 7),
        Entry.zero("GPSProcessingMethod", Entry.UNDEFINED, 12), Entry.zero("GPSDateStamp", Entry.ASCII, 11),
        Entry.zero("GPSDifferential", Entry.SHORT, 2), Entry.zero("GPSHPositioningError", Entry.RATIONAL, 8),
    )

    private val full = Fake(
        tags = mapOf(
            "Make" to "TestCam", "Model" to "T-2", "LensModel" to "Wide",
            "DateTime" to "2002:03:04 05:06:07", "DateTimeOriginal" to "2002:03:04 05:06:01", "OffsetTime" to "+05:45",
            "ExposureTime" to "0.004", "FNumber" to "2.8", "PhotographicSensitivity" to "640", "FocalLength" to "435/100",
            "Flash" to "16", "BodySerialNumber" to "SERIAL-42", "Artist" to "Someone", "Software" to "Edit 2.0",
            "ColorSpace" to "1", "ExifVersion" to "0232", "UserComment" to "A comment", "Xmp" to "<x:xmpmeta>a/b 1/2</x:xmpmeta>",
            "GPSLatitudeRef" to "N", "Orientation" to "6",
            "GPSLatitude" to "12/1,30/1,0/1", "GPSLongitude" to "140/1,15/1,0/1", "GPSLongitudeRef" to "W", "GPSAltitude" to "12345/10",
        ),
        thumbnailBytes = 5123,
        makerNoteBytes = 64,
    )

    private fun MetaListing.value(key: String): String? = fields.firstOrNull { it.key == key }?.value
    private fun MetaListing.group(key: String): MetaGroup? = fields.firstOrNull { it.key == key }?.group

    @Test
    fun everyFieldInItsGroupWithItsValueFormatted() {
        val l = HeicListing.listing(full)
        assertEquals(PictureFormat.HEIF, l.format)
        assertTrue(l.complete)
        assertEquals("12.5°", l.value("GPSLatitude"))
        assertEquals("-140.25°", l.value("GPSLongitude"))
        assertEquals("1234.5 m", l.value("GPSAltitude"))
        assertEquals("0.004 s", l.value("ExposureTime"))
        assertEquals("f/2.8", l.value("FNumber"))
        assertEquals("640", l.value("PhotographicSensitivity"))
        assertEquals("4.35 mm", l.value("FocalLength"))
        assertEquals("did not fire (16)", l.value("Flash"))
        assertEquals("sRGB (1)", l.value("ColorSpace"))
        assertEquals("turned right (6)", l.value("Orientation"))
        assertEquals("2002:03:04 05:06:07", l.value("DateTime"))
        assertEquals("XMP is shown as written", "<x:xmpmeta>a/b 1/2</x:xmpmeta>", l.value("Xmp"))
        val groups = mapOf(
            "GPSLatitude" to MetaGroup.LOCATION, "Make" to MetaGroup.CAMERA, "LensModel" to MetaGroup.CAMERA, "DateTime" to MetaGroup.DATES,
            "OffsetTime" to MetaGroup.DATES, "ExposureTime" to MetaGroup.CAPTURE, "FocalLength" to MetaGroup.CAPTURE,
            "BodySerialNumber" to MetaGroup.IDENTITY, "Artist" to MetaGroup.IDENTITY, "Software" to MetaGroup.SOFTWARE,
            "ColorSpace" to MetaGroup.EXIF_OTHER, "ExifVersion" to MetaGroup.EXIF_OTHER, "UserComment" to MetaGroup.COMMENTS, "Xmp" to MetaGroup.XMP,
        )
        for ((k, g) in groups) assertEquals(k, g, l.group(k))
        // The Ref tags are folded into the signed values, not listed on their own.
        assertEquals(null, l.group("GPSLatitudeRef"))
        assertEquals("fields in MetaGroup order", l.fields.sortedBy { it.group.ordinal }, l.fields)
        assertEquals(listOf(MetaBlock(BlockKind.THUMBNAIL, "Thumbnail", 5123), MetaBlock(BlockKind.MAKER_NOTES, "Maker notes", 64)), l.blocks)
        assertTrue("labels are words, not tag names", l.fields.first { it.key == "Make" }.label == "Camera maker")
    }

    @Test
    fun nothingGivesAnEmptyCompleteListing() {
        // Blank values, and the values ExifInterface fills in by itself for a HEIF with no EXIF (seen on the emulator).
        val l = HeicListing.listing(Fake(tags = mapOf("Make" to "  ", "Model" to "", "LightSource" to "0", "Orientation" to "1")))
        assertTrue(l.isEmpty)
        assertTrue(l.complete)
    }

    @Test
    fun aReadThatThrowsIsIncomplete() {
        val l = HeicListing.read { throw IOException("gone") }
        assertTrue(l.isEmpty)
        assertFalse(l.complete)
        assertEquals(PictureFormat.HEIF, l.format)
    }

    @Test
    fun numbersAreRead() {
        assertEquals("12, 30, 0", HeicListing.numbers("12/1,30/1,0/1"))
        assertEquals("4.35", HeicListing.numbers("435/100"))
        assertEquals("-0.333333", HeicListing.numbers("-1/3"))
        assertEquals("0/0", HeicListing.numbers("0/0"))
        assertEquals("abc", HeicListing.numbers("abc"))
        assertEquals("72", HeicListing.numbers("72.0"))
    }

    // Review round 1, finding 1: coordinates are converted here from ExifInterface's rational strings, never by its
    // coordinate helper (which logs both coordinates and refs when a conversion fails).
    @Test
    fun coordinatesAreConvertedFromTheRationalStrings() {
        val l = HeicListing.listing(
            Fake(
                tags = mapOf(
                    "GPSLatitude" to "37/1,46/1,3000/100", "GPSLatitudeRef" to "S",
                    "GPSLongitude" to "122/1,25/1,0/1", "GPSLongitudeRef" to "W",
                    "GPSAltitude" to "1234/10", "GPSAltitudeRef" to "1",
                ),
            ),
        )
        assertEquals("-37.775°", l.value("GPSLatitude"))
        assertEquals("-122.4166667°", l.value("GPSLongitude"))
        assertEquals("-123.4 m", l.value("GPSAltitude"))
        val n = HeicListing.listing(Fake(tags = mapOf("GPSLatitude" to "12/1,30/1,0/1", "GPSLatitudeRef" to "N", "GPSAltitude" to "5/2", "GPSAltitudeRef" to "0")))
        assertEquals("12.5°", n.value("GPSLatitude"))
        assertEquals("2.5 m", n.value("GPSAltitude"))
        assertTrue("no ref tag is listed on its own when its value is there", n.fields.none { it.key.endsWith("Ref") })
    }

    @Test
    fun anUnreadableCoordinateIsShownAsWrittenNotDropped() {
        val l = HeicListing.listing(Fake(tags = mapOf("GPSLatitude" to "37/1,46/1,30/1", "GPSLatitudeRef" to "X", "GPSLongitude" to "1/0,2/1,3/1", "GPSLongitudeRef" to "E")))
        assertEquals("37, 46, 30 (X)", l.value("GPSLatitude"))
        assertEquals("1/0, 2, 3 (E)", l.value("GPSLongitude"))
    }

    // Finding 2: every GPS tag ExifInterface 1.4.2 exposes is listed, with its unit or reference.
    private val allGps = listOf(
        "GPSVersionID", "GPSLatitudeRef", "GPSLatitude", "GPSLongitudeRef", "GPSLongitude", "GPSAltitudeRef", "GPSAltitude",
        "GPSTimeStamp", "GPSSatellites", "GPSStatus", "GPSMeasureMode", "GPSDOP", "GPSSpeedRef", "GPSSpeed", "GPSTrackRef",
        "GPSTrack", "GPSImgDirectionRef", "GPSImgDirection", "GPSMapDatum", "GPSDestLatitudeRef", "GPSDestLatitude",
        "GPSDestLongitudeRef", "GPSDestLongitude", "GPSDestBearingRef", "GPSDestBearing", "GPSDestDistanceRef",
        "GPSDestDistance", "GPSProcessingMethod", "GPSAreaInformation", "GPSDateStamp", "GPSDifferential", "GPSHPositioningError",
    )

    @Test
    fun everyGpsTagAloneIsListedAsLocation() {
        for (tag in allGps) {
            val l = HeicListing.listing(Fake(tags = mapOf(tag to "1")))
            assertFalse("$tag alone lists as empty", l.isEmpty)
            assertEquals(tag, listOf(tag), l.fields.map { it.key })
            assertEquals(tag, MetaGroup.LOCATION, l.group(tag))
        }
    }

    @Test
    fun destinationOnlyIsLocationWithUnits() {
        val l = HeicListing.listing(
            Fake(
                tags = mapOf(
                    "GPSDestLatitude" to "10/1,30/1,0/1", "GPSDestLatitudeRef" to "N", "GPSDestLongitude" to "20/1,15/1,0/1",
                    "GPSDestLongitudeRef" to "W", "GPSDestDistance" to "25/2", "GPSDestDistanceRef" to "K",
                ),
            ),
        )
        assertFalse(l.isEmpty)
        assertEquals("10.5°", l.value("GPSDestLatitude"))
        assertEquals("-20.25°", l.value("GPSDestLongitude"))
        assertEquals("12.5 km", l.value("GPSDestDistance"))
        assertTrue(l.fields.all { it.group == MetaGroup.LOCATION })
        assertFalse(MetaDetail.of(l).nothing)
    }

    @Test
    fun speedAndDirectionsCarryTheirReference() {
        val l = HeicListing.listing(
            Fake(
                tags = mapOf(
                    "GPSSpeed" to "50/1", "GPSSpeedRef" to "K", "GPSTrack" to "90/1", "GPSTrackRef" to "M",
                    "GPSImgDirection" to "181/2", "GPSImgDirectionRef" to "T", "GPSDestBearing" to "45/1", "GPSDestBearingRef" to "M",
                    "GPSDestDistance" to "3/1", "GPSDestDistanceRef" to "N",
                ),
            ),
        )
        assertEquals("50 km/h", l.value("GPSSpeed"))
        assertEquals("90° (magnetic north)", l.value("GPSTrack"))
        assertEquals("90.5° (true north)", l.value("GPSImgDirection"))
        assertEquals("45° (magnetic north)", l.value("GPSDestBearing"))
        assertEquals("3 nautical miles", l.value("GPSDestDistance"))
        assertEquals("12 mph", HeicListing.listing(Fake(tags = mapOf("GPSSpeed" to "12/1", "GPSSpeedRef" to "M"))).value("GPSSpeed"))
        assertEquals("7 knots", HeicListing.listing(Fake(tags = mapOf("GPSSpeed" to "7/1", "GPSSpeedRef" to "N"))).value("GPSSpeed"))
        assertEquals("an unknown reference is shown as written", "7 (Q)", HeicListing.listing(Fake(tags = mapOf("GPSSpeed" to "7/1", "GPSSpeedRef" to "Q"))).value("GPSSpeed"))
        assertTrue(l.fields.none { it.key.endsWith("Ref") })
    }

    /**
     * Finding 1, the whole class: no ExifInterface helper that logs values is called from this module's code. In
     * ExifInterface 1.4.2 (read from its bytecode) these are the coordinate helpers, setAttribute and the GPS date-time
     * helper; getAttribute logs the GPS time stamp's array when it is not three rationals, so every getAttribute call goes
     * through the one guarded accessor in HeicListing.kt.
     */
    @Test
    fun noExifInterfaceHelperThatLogsValuesIsCalled() {
        val root = java.io.File("src/main/kotlin")
        assertTrue("run from the module folder", root.isDirectory)
        val code = root.walkTopDown().filter { it.extension == "kt" }.associate { f ->
            f.name to f.readLines().filterNot { val t = it.trim(); t.startsWith("*") || t.startsWith("/*") || t.startsWith("//") }.joinToString("\n")
        }
        val banned = Regex("""\b(latLong|getLatLong|setLatLong|setGpsInfo|gpsDateTime|getGpsDateTime|setAttribute|saveAttributes)\b""")
        for ((name, text) in code) assertEquals("$name calls a helper that logs values", null, banned.find(text)?.value)
        val calls = code.mapValues { (_, text) -> Regex("""\.getAttribute\(""").findAll(text).count() }.filterValues { it > 0 }
        assertEquals("getAttribute is called in one place, the guarded accessor", mapOf("HeicListing.kt" to 1), calls)
    }

    private val lister = com.highsierralabs.photobench.core.meta.MetaLister

    /** The card's summary lines for [l], with the report from the same strings (HeicReport's path). */
    private fun summary(l: MetaListing, tags: Map<String, String>): String =
        MetaWording.heic(HeicReport.report(object : TagSource { override val tags = tags; override val hasThumbnail = false }), detail = MetaDetail.of(l)).first()

    /**
     * D-37 for HEIC (confirmation round, "## 3. Android redaction"): Android zeroes every GPS value byte for an app without
     * ACCESS_MEDIA_LOCATION. Through ExifInterface 1.4.2 that reads as rationals "0/1" (its constructor turns 0/0 into 0/1),
     * refs "", a version of four NULs, a BYTE ref "0", a stamp "00:00:00": listed as core/meta's one hidden field, not as
     * zeros, and the summary still says location.
     */
    @Test
    fun aGpsBlockAndroidZeroedIsOneHiddenLocationField() {
        val entries = zeroedGps + Entry.ascii("Make", "TestCam")
        val fake = fakeOf(entries)
        // The representation, as the library gives it (not 0/0).
        assertEquals("0/1,0/1,0/1", fake.tags["GPSLatitude"])
        assertEquals("", fake.tags["GPSLatitudeRef"])
        assertEquals("\u0000\u0000\u0000\u0000", fake.tags["GPSVersionID"])
        assertEquals("0", fake.tags["GPSAltitudeRef"])
        assertEquals("00:00:00", fake.tags["GPSTimeStamp"])
        assertEquals("0", fake.tags["GPSDifferential"])
        val l = HeicListing.listing(fake)
        assertEquals(listOf(lister.GPS_HIDDEN_KEY to lister.GPS_HIDDEN), l.fields.filter { it.group == MetaGroup.LOCATION }.map { it.key to it.value })
        assertEquals("TestCam", l.value("Make"))
        val words = summary(l, fake.tags)
        assertTrue(words, words.startsWith("Carries: location"))
        // Only the latitude and its ref zeroed is enough too.
        val lat = fakeOf(listOf(Entry.zero("GPSLatitude", Entry.RATIONAL, 24), Entry.zero("GPSLatitudeRef", Entry.ASCII, 2)))
        assertEquals(lister.GPS_HIDDEN, HeicListing.listing(lat).value(lister.GPS_HIDDEN_KEY))
    }

    /** A real 0 (0/1: a denominator byte that is not zero) is a value, with refs or without; one real value is not zeroed. */
    @Test
    fun aRealZeroCoordinateIsACoordinate() {
        val real = fakeOf(listOf(Entry.rationals("GPSLatitude", 0, 1, 0, 1, 0, 1), Entry.ascii("GPSLatitudeRef", "N"), Entry.zero("GPSAltitudeRef", Entry.BYTE, 1)))
        assertEquals("0/1,0/1,0/1", real.tags["GPSLatitude"])
        val l = HeicListing.listing(real)
        assertEquals("0°", l.value("GPSLatitude"))
        assertEquals(null, l.value(lister.GPS_HIDDEN_KEY))
        val alone = HeicListing.listing(fakeOf(listOf(Entry.rationals("GPSAltitude", 0, 1), Entry.zero("GPSAltitudeRef", Entry.BYTE, 1))))
        assertEquals("0 m", alone.value("GPSAltitude"))
        assertEquals(null, alone.value(lister.GPS_HIDDEN_KEY))
        val mixed = HeicListing.listing(fakeOf(zeroedGps.filter { it.tag != "GPSDateStamp" } + Entry.ascii("GPSDateStamp", "2002:03:04")))
        assertEquals(null, mixed.value(lister.GPS_HIDDEN_KEY))
        assertEquals("2002:03:04", mixed.value("GPSDateStamp"))
        // Zero bytes with no rational-typed tag (no tell) are listed as they are.
        assertEquals(null, HeicListing.listing(fakeOf(listOf(Entry.zero("GPSAltitudeRef", Entry.BYTE, 1)))).value(lister.GPS_HIDDEN_KEY))
    }

    /** Review round 2, the false positive: only rational-typed tags count, and an ASCII "0/0" is bytes that are not zero. */
    @Test
    fun anAsciiSatellitesValueOfZeroSlashZeroIsShownNotHidden() {
        val sat = fakeOf(listOf(Entry.ascii("GPSSatellites", "0/0")))
        assertEquals("0/0", sat.tags["GPSSatellites"])
        val l = HeicListing.listing(sat)
        assertEquals(null, l.value(lister.GPS_HIDDEN_KEY))
        assertEquals("0/0", l.value("GPSSatellites"))
        // Beside a zeroed block it is one real value: not hidden either.
        val beside = HeicListing.listing(fakeOf(zeroedGps.filter { it.tag != "GPSSatellites" } + Entry.ascii("GPSSatellites", "0/0")))
        assertEquals(null, beside.value(lister.GPS_HIDDEN_KEY))
        assertEquals("0/0", beside.value("GPSSatellites"))
    }

    /** HEIC XMP through core/meta's rule: all NULs is XMP_HIDDEN, NUL runs are XMP_PART_HIDDEN with marks; summary says so. */
    @Test
    fun anXmpPacketAndroidBlankedIsHiddenNotGone() {
        val all = Entry.zero("Xmp", Entry.BYTE, 64)
        val l = HeicListing.listing(fakeOf(listOf(all)))
        assertEquals(lister.XMP_HIDDEN, l.value("Xmp"))
        val d = MetaDetail.of(l)
        assertFalse("the (i) stays", d.nothing)
        assertTrue(d.xmpHidden)
        val words = summary(l, fakeOf(listOf(all)).tags)
        assertTrue(words, words.contains("hidden by Android"))

        val packet = "<x:xmpmeta><rdf:RDF><rdf:Description><exif:GPSLatitude>XXXX</exif:GPSLatitude><dc:title>T</dc:title></rdf:Description></rdf:RDF></x:xmpmeta>"
        val b = packet.toByteArray(Charsets.UTF_8)
        val at = packet.indexOf("<exif:GPSLatitude>")
        val end = packet.indexOf("</exif:GPSLatitude>") + "</exif:GPSLatitude>".length
        for (i in at until end) b[i] = 0
        val part = Entry("Xmp", Entry.BYTE, b)
        val p = HeicListing.listing(fakeOf(listOf(part)))
        val v = p.value("Xmp")!!
        assertEquals(
            lister.XMP_PART_HIDDEN + "<x:xmpmeta><rdf:RDF><rdf:Description>${lister.XMP_HIDDEN_MARK}<dc:title>T</dc:title></rdf:Description></rdf:RDF></x:xmpmeta>",
            v,
        )
        assertTrue(MetaDetail.of(p).xmpHidden)
        assertTrue(summary(p, fakeOf(listOf(part)).tags).contains("hidden by Android"))
        // A plain packet is shown as before.
        assertEquals(packet, HeicListing.listing(fakeOf(listOf(Entry("Xmp", Entry.BYTE, packet.toByteArray())))).value("Xmp"))
    }

    /** getAttribute("GPSTimeStamp") logs the array when it is not three rationals: it is then never asked for. */
    @Test
    fun aTimeStampThatIsNotThreeRationalsIsNeverAskedFor() {
        val refuse: (String) -> String? = { throw AssertionError("getAttribute($it) called on a stamp it would log") }
        assertEquals(HeicListing.UNREADABLE, HeicListing.guarded("GPSTimeStamp", refuse) { ByteArray(16) })
        assertEquals(HeicListing.UNREADABLE, HeicListing.guarded("GPSTimeStamp", refuse) { ByteArray(32) })
        assertEquals(null, HeicListing.guarded("GPSTimeStamp", refuse) { null })
        assertEquals("05:06:07", HeicListing.guarded("GPSTimeStamp", { "05:06:07" }) { ByteArray(24) })
        // 24 bytes that are not rationals: ExifInterface logs only the format number and gives null; still listed.
        assertEquals(HeicListing.UNREADABLE, HeicListing.guarded("GPSTimeStamp", { null }) { ByteArray(24) })
        assertEquals("other tags are read as they are", "x", HeicListing.guarded("Make", { "x" }) { throw AssertionError() })
        assertEquals(null, HeicListing.guarded("Make", { throw IllegalStateException() }) { null })
    }

    @Test
    fun aLongValueIsCutButXmpIsNot() {
        val long = "x".repeat(5000)
        val l = HeicListing.listing(Fake(tags = mapOf("UserComment" to long, "Xmp" to long)))
        assertEquals(2001, l.value("UserComment")!!.length)
        assertEquals(5000, l.value("Xmp")!!.length)
    }
}
