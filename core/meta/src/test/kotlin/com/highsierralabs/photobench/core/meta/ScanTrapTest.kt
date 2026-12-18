package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.meta.testkit.Samples
import com.highsierralabs.photobench.core.meta.testkit.TestJpegWalker
import com.highsierralabs.photobench.core.model.fixtures.ContainerWalker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T02 M1, the trap on purpose: metadata signatures written inside scan data (as MPF turned up by chance in two of nine
 * real photos). The copy keeps them inside its scan, the walkers find no leftover segment, and a naive byte search of
 * the copy does find them: which is why every check walks.
 */
class ScanTrapTest {
    private val signatures = listOf("Exif\u0000\u0000", "MPF\u0000", "http://ns.adobe.com/xap/1.0/", "ICC_PROFILE").map { it.toByteArray(Charsets.ISO_8859_1) }

    /** ScanSignatureFixture: overwrites runs inside the first scan's data where no FF is touched or created. */
    private fun trap(jpeg: ByteArray): ByteArray {
        val b = jpeg.copyOf()
        val w = TestJpegWalker.walk(b)
        val longest = w.scans.indices.maxBy { w.scans[it].size }
        val sos = w.segments.filter { it.marker == 0xDA }[longest]
        val dataStart = sos.at + sos.total
        val dataEnd = sos.at + w.scans[longest].size
        var p = dataStart + 8
        for (sig in signatures) {
            // a window with no FF in it and no FF just before it
            while (p + sig.size < dataEnd && ((p until p + sig.size + 1).any { b[it] == 0xFF.toByte() } || b[p - 1] == 0xFF.toByte())) p++
            check(p + sig.size < dataEnd) { "scan too short for the trap" }
            System.arraycopy(sig, 0, b, p, sig.size)
            p += sig.size + 16
        }
        return b
    }

    private fun naiveFinds(b: ByteArray, sig: ByteArray): Boolean = (0..b.size - sig.size).any { i -> sig.indices.all { b[i + it] == sig[it] } }

    @Test
    fun signaturesInsideScanDataStayAndAreNotSegments() {
        for (base in listOf(Samples.jpegFixtures()[2].bytes, Samples.progressive)) {
            val trapped = trap(base)
            val orig = TestJpegWalker.walk(trapped)
            assertTrue(orig.problems.toString(), orig.ok)
            val copy = stripOk(trapped, StripMode.CLEAN, "trap")
            val w = TestJpegWalker.walk(copy)
            assertTrue(w.ok)
            assertEquals(orig.scans.size, w.scans.size)
            for (i in orig.scans.indices) assertTrue("scan $i identical", sameBytes(orig.scans[i], w.scans[i]))
            assertTrue("no leftover segment", w.segments.all { TestJpegWalker.allowedInClean(it) })
            assertEquals(emptyList<String>(), ContainerWalker.findings(copy))
            for (sig in signatures) assertTrue("a byte search finds a signature that is not a segment", naiveFinds(copy, sig))
        }
    }
}
