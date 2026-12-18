package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.meta.testkit.Samples
import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.PictureFormat
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater

/**
 * (M9) Codex review round 1, items 7 to 9: an unfinished inflate, inflate work past the field cap and across the file, and
 * extended XMP assembled by GUID and offset. The values are fabricated test strings; failures name keys only.
 */
class ListerReviewTest {
    private fun png(vararg chunks: ByteArray): ByteArray = Samples.splicePng(Samples.pngRgb, chunks.toList())

    private fun ztxt(keyword: String, zlib: ByteArray) = Samples.chunk("zTXt", Samples.a(keyword + "\u0000") + byteArrayOf(0) + zlib)

    /** A zlib stream of [mib] MiB of zeros (about 1 KiB a MiB). */
    private fun zeros(mib: Int): ByteArray {
        val d = Deflater()
        val out = ByteArrayOutputStream()
        val z = ByteArray(1 shl 20)
        val buf = ByteArray(1 shl 16)
        repeat(mib) {
            d.setInput(z)
            while (!d.needsInput()) { val k = d.deflate(buf); out.write(buf, 0, k) }
        }
        d.finish()
        while (!d.finished()) { val k = d.deflate(buf); out.write(buf, 0, k) }
        d.end()
        return out.toByteArray()
    }

    // ------------------------------------------------------------------ 7: an unfinished inflate

    @Test
    fun anUnfinishedInflateIsIncomplete() {
        val whole = Samples.deflate(Samples.a("x-ztxt-comment and some more words to compress"))
        assertTrue("the whole stream reads complete", L.list(png(ztxt("Comment", whole)), PictureFormat.PNG).complete)
        val noTrailer = whole.copyOf(whole.size - 4) // the Adler-32 checksum removed; the chunk CRC is computed anew
        val half = whole.copyOf(whole.size / 2)
        for ((name, z) in listOf("no checksum" to noTrailer, "cut in half" to half)) {
            val l = L.list(png(ztxt("Comment", z)), PictureFormat.PNG)
            assertFalse("$name: incomplete", l.complete)
        }
    }

    @Test
    fun aDeflateBombCutAtTheCapIsIncomplete() {
        val l = L.list(png(ztxt("Comment", zeros(4))), PictureFormat.PNG)
        assertFalse("cut at 1 MiB: incomplete", l.complete)
        L.assertBounded(l)
    }

    // ------------------------------------------------------------------ 8: inflate work is bounded

    @Test
    fun manyCompressedChunksCostLittle() {
        val one = zeros(1)
        val many = (0 until 10_000).map { ztxt("Comment", one) }.toTypedArray()
        val file = png(*many)
        val started = System.nanoTime()
        val l = L.list(file, PictureFormat.PNG)
        val listMs = (System.nanoTime() - started) / 1_000_000
        assertTrue("listing 10,000 compressed chunks took $listMs ms", listMs < 2_000)
        assertFalse("incomplete", l.complete)
        L.assertBounded(l)

        val xmp = png(*(0 until 10_000).map { ztxt("XML:com.adobe.xmp", one) }.toTypedArray())
        val t = System.nanoTime()
        val d = (Meta.detailedReport(ByteSource.of(xmp)) as MetaResult.Ok).value
        val reportMs = (System.nanoTime() - t) / 1_000_000
        assertTrue("the report over 10,000 compressed XMP chunks took $reportMs ms", reportMs < 2_000)
        assertTrue("XMP", MetaKind.XMP in d.report.kinds)
        assertTrue("not read to the end: content", KindDetail.XMP_CONTENT in d.details)
    }

    // ------------------------------------------------------------------ 9: extended XMP by GUID and offset

    private val guidA = "0123456789ABCDEF0123456789ABCDEF"
    private val guidB = "FEDCBA9876543210FEDCBA9876543210"

    private fun be32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())

    private fun ext(guid: String, full: Int, offset: Int, piece: String): ByteArray =
        Samples.seg(0xE1, Samples.a(Jpeg.EXT_XMP_ID + "\u0000" + guid) + be32(full) + be32(offset) + Samples.a(piece))

    private fun jpeg(vararg segs: ByteArray): ByteArray = Samples.assemble(*segs, Samples.bodyAfterApp0(Samples.baseline))

    private val p1 = "<x:xmpmeta><rdf:RDF><rdf:Description rdf:about=\"\"><dc:a>x-ext-first</dc:a>"
    private val p2 = "<dc:b>x-ext-second</dc:b>"
    private val p3 = "</rdf:Description></rdf:RDF></x:xmpmeta>"
    private val whole = p1 + p2 + p3

    @Test
    fun extendedPiecesAreJoinedByOffset() {
        val n = whole.length
        val inOrder = L.list(jpeg(ext(guidA, n, 0, p1), ext(guidA, n, p1.length, p2), ext(guidA, n, p1.length + p2.length, p3)), PictureFormat.JPEG)
        val expected = L.value(inOrder, "XMP:extended")
        assertTrue("in order: complete", inOrder.complete)
        assertTrue("in order: the whole packet", expected == Text.xmp(Samples.a(whole), 0, n))
        val reversed = L.list(jpeg(ext(guidA, n, p1.length + p2.length, p3), ext(guidA, n, p1.length, p2), ext(guidA, n, 0, p1)), PictureFormat.JPEG)
        assertTrue("reversed: complete", reversed.complete)
        assertTrue("reversed: read in offset order", L.value(reversed, "XMP:extended") == expected)
    }

    @Test
    fun aGapOrAShortPacketIsIncomplete() {
        val n = whole.length
        val gap = L.list(jpeg(ext(guidA, n, 0, p1), ext(guidA, n, p1.length + p2.length, p3)), PictureFormat.JPEG)
        assertFalse("a missing middle piece: incomplete", gap.complete)
        assertFalse("nothing after the gap is shown", L.value(gap, "XMP:extended").contains("rdf:RDF></x:xmpmeta"))
        val short = L.list(jpeg(ext(guidA, n, 0, p1), ext(guidA, n, p1.length, p2)), PictureFormat.JPEG)
        assertFalse("the declared length not reached: incomplete", short.complete)
        val other = L.list(jpeg(ext(guidA, n, 0, p1), ext(guidB, 10, 0, "x-other-gu"), ext(guidA, n, p1.length, p2), ext(guidA, n, p1.length + p2.length, p3)), PictureFormat.JPEG)
        assertFalse("another GUID's piece is not joined in", L.value(other, "XMP:extended").contains("x-other-gu"))
        assertFalse("another GUID's piece is not listed: incomplete", other.complete)
        val past = L.list(jpeg(ext(guidA, n, 0, p1), ext(guidA, n, p1.length, p2), ext(guidA, n, p1.length + p2.length, p3), ext(guidA, n, n - 2, "x-past")), PictureFormat.JPEG)
        assertFalse("a piece past the declared length: incomplete", past.complete)
    }
}
