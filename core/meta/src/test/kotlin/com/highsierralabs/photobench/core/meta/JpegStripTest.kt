package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.meta.testkit.Samples
import com.highsierralabs.photobench.core.meta.testkit.TestJpegWalker
import com.highsierralabs.photobench.core.model.fixtures.ContainerWalker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** T02 M1: every JPEG fixture's copy holds exactly the kept segments, its scans byte-identical, ending at its EOI. */
class JpegStripTest {
    private fun expectedLabels(orig: TestJpegWalker.Walk): List<String> {
        var jfifSeen = false
        return orig.segments.filter { s ->
            if (s.marker == 0xE0 && s.ident == "JFIF") { val first = !jfifSeen; jfifSeen = true; first }
            else TestJpegWalker.allowedInClean(s)
        }.map { it.label }
    }

    @Test
    fun everyFixtureStripsToTheKeptSegments() {
        for (f in Samples.jpegFixtures()) for (mode in StripMode.entries) {
            val name = "${f.name}/$mode"
            val orig = TestJpegWalker.walk(f.bytes)
            assertTrue("$name: original walks", orig.ok)
            val copy = stripOk(f.bytes, mode, name)
            val w = TestJpegWalker.walk(copy)
            assertTrue("$name: copy walks ${w.problems}", w.ok)
            assertEquals("$name: ends at its EOI", copy.size, w.end)
            assertEquals("$name: no trailing byte", 0, w.trailing.size)
            val expected = expectedLabels(orig).toMutableList()
            if (mode == StripMode.CLEAN && f.orientation != 1) {
                val at = expected.indexOf("APP0:JFIF").let { if (it >= 0) it + 1 else 1 }
                expected.add(at, "APP1:Exif")
            }
            assertEquals("$name: segments", expected, w.labels)
            assertEquals("$name: scan count", orig.scans.size, w.scans.size)
            for (i in orig.scans.indices) assertTrue("$name: scan $i identical", sameBytes(orig.scans[i], w.scans[i]))
            // Everything from the first SOS to the EOI is the same (tables between progressive scans included).
            assertEquals("$name: image data hash", ContainerWalker.imageDataHash(f.bytes), ContainerWalker.imageDataHash(copy))
            w.segments.filter { it.marker == 0xE0 }.forEach { j ->
                assertEquals("$name: JFIF is 16 bytes long", 18, j.total)
                assertEquals("$name: JFIF thumbnail width", 0, j.payload[12].toInt())
                assertEquals("$name: JFIF thumbnail height", 0, j.payload[13].toInt())
            }
            assertEquals("$name: independent findings", emptyList<String>(), ContainerWalker.findings(copy, allowOrientation = mode == StripMode.CLEAN))
        }
    }

    @Test
    fun iccChunksKeepTheirOrder() {
        val f = Samples.jpegFixtures().first { it.name == "jpeg-baseline-everything" }
        val copy = stripOk(f.bytes)
        val icc = TestJpegWalker.walk(copy).segments.filter { it.ident == "ICC_PROFILE" }
        assertEquals(2, icc.size)
        assertEquals(1, icc[0].payload[12].toInt())
        assertEquals(2, icc[1].payload[12].toInt())
        assertTrue(sameBytes(Samples.iccSegments[0], copy.copyOfRange(icc[0].at, icc[0].at + icc[0].total)))
    }

    @Test
    fun summaryNamesWhatWasRemoved() {
        for (f in Samples.jpegFixtures()) {
            val s = strip(f.bytes, StripMode.EXPORT).summary
            assertEquals(f.name, f.kinds, s.removed)
            assertEquals(f.name, null, s.orientationKept)
        }
    }
}
