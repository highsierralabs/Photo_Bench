package com.highsierralabs.photobench.core.model

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MetaReportTest {
    private fun report(orientation: Int, cleanable: Boolean) =
        MetaReport(PictureFormat.JPEG, setOf(MetaKind.LOCATION), orientation, true, 100, cleanable, if (cleanable) null else CleanBlocker.MALFORMED)

    @Test fun keptIsOrientationOnlyWhenCleanableAndSideways() {
        assertEquals(emptySet<MetaKind>(), report(1, true).kept)
        assertEquals(setOf(MetaKind.ORIENTATION), report(6, true).kept)
        assertEquals(setOf(MetaKind.ORIENTATION), report(3, true).kept)
        assertEquals(emptySet<MetaKind>(), report(6, false).kept)
    }
}

class PictureFormatTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
    private fun ftyp(major: String, vararg compatible: String): ByteArray {
        val size = 16 + 4 * compatible.size
        val s = StringBuilder()
        s.append("ftyp").append(major).append("\u0000\u0000\u0000\u0000")
        compatible.forEach { s.append(it) }
        return bytes(0, 0, 0, size) + s.toString().toByteArray(Charsets.ISO_8859_1)
    }

    @Test fun eachFormatsFirstBytes() {
        assertEquals(PictureFormat.JPEG, PictureFormat.sniff(bytes(0xFF, 0xD8, 0xFF, 0xE0)))
        assertEquals(PictureFormat.PNG, PictureFormat.sniff(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0)))
        assertEquals(PictureFormat.WEBP, PictureFormat.sniff("RIFF\u0000\u0000\u0000\u0000WEBPVP8L".toByteArray(Charsets.ISO_8859_1)))
        assertEquals(PictureFormat.OTHER, PictureFormat.sniff("GIF89a\u0001\u0000\u0001\u0000".toByteArray(Charsets.ISO_8859_1)))
        assertEquals(PictureFormat.OTHER, PictureFormat.sniff(bytes(1, 2, 3, 4)))
        assertEquals(PictureFormat.OTHER, PictureFormat.sniff(ByteArray(0)))
    }

    @Test fun everyHeifBrandAsMajorAndAsCompatible() {
        for (b in listOf("heic", "heix", "hevc", "hevx", "heim", "heis", "mif1", "msf1")) {
            assertEquals("major $b", PictureFormat.HEIF, PictureFormat.sniff(ftyp(b)))
            assertEquals("compatible $b", PictureFormat.HEIF, PictureFormat.sniff(ftyp("isom", "iso8", b)))
        }
    }

    @Test fun avifIsOther() {
        assertEquals(PictureFormat.OTHER, PictureFormat.sniff(ftyp("avif", "mif1", "miaf")))
        assertEquals(PictureFormat.OTHER, PictureFormat.sniff(ftyp("avis", "msf1")))
        assertEquals(PictureFormat.OTHER, PictureFormat.sniff(ftyp("mif1", "avif", "miaf")))
        assertEquals(PictureFormat.HEIF, PictureFormat.sniff(ftyp("mif1", "avif", "heic")))
        assertEquals(PictureFormat.HEIF, PictureFormat.sniff(ftyp("mif1", "heic")))
        assertEquals(PictureFormat.OTHER, PictureFormat.sniff(ftyp("isom", "mp41")))
    }
}

class PixelsTest {
    @Test fun readRowAndColumnOnA3x2Array() {
        val p = Pixels(3, 2, intArrayOf(1, 2, 3, 4, 5, 6), IntSize(30, 20))
        val out = IntArray(3)
        p.readRow(1, 0, 3, out); assertArrayEquals(intArrayOf(4, 5, 6), out)
        p.readRow(0, 1, 2, out); assertArrayEquals(intArrayOf(2, 3), out.copyOf(2))
        p.readColumn(2, 0, 2, out); assertArrayEquals(intArrayOf(3, 6), out.copyOf(2))
        p.readColumn(0, 1, 1, out); assertEquals(4, out[0])
    }
}
