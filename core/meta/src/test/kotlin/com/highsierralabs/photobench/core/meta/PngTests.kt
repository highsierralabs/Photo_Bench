package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.meta.testkit.Samples
import com.highsierralabs.photobench.core.meta.testkit.TestPngWalker
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.fixtures.ContainerWalker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/** T02 M4: each PNG copy holds exactly the kept chunks in the original order, image data byte-identical, ending at IEND. */
class PngStripTest {
    @Test
    fun everyFixture() {
        for (f in Samples.pngFixtures()) for (mode in StripMode.entries) {
            val name = "${f.name}/$mode"
            val orig = TestPngWalker.walk(f.bytes)
            assertTrue("$name: original walks", orig.ok)
            val copy = stripOk(f.bytes, mode, name)
            val w = TestPngWalker.walk(copy)
            assertTrue("$name: copy walks ${w.problems}", w.ok)
            assertEquals("$name: ends at IEND", copy.size, w.end)
            val expected = orig.types.filter { it in TestPngWalker.ALLOWED_IN_CLEAN }.toMutableList()
            if (mode == StripMode.CLEAN && f.orientation != 1) expected.add(1, "eXIf")
            assertEquals("$name: chunks", expected, w.types)
            val imageOrig = orig.chunks.filter { it.type == "IDAT" || it.type == "fdAT" || it.type == "fcTL" || it.type == "acTL" }
            val imageCopy = w.chunks.filter { it.type == "IDAT" || it.type == "fdAT" || it.type == "fcTL" || it.type == "acTL" }
            assertEquals(imageOrig.size, imageCopy.size)
            for (i in imageOrig.indices) assertTrue("$name: ${imageOrig[i].type} $i identical", sameBytes(imageOrig[i].data, imageCopy[i].data))
            assertEquals("$name: image data hash", ContainerWalker.imageDataHash(f.bytes), ContainerWalker.imageDataHash(copy))
            assertEquals("$name: findings", emptyList<String>(), ContainerWalker.findings(copy).filter { !(mode == StripMode.CLEAN && f.orientation != 1 && it.startsWith("PNG eXIf")) })
            assertEquals("$name: colour profile kept", f.colourProfile, w.types.any { it == "iCCP" || it == "sRGB" })
        }
    }

    @Test
    fun refusals() {
        val base = Samples.pngRgb
        fun failure(b: ByteArray) = (strip(b).result as MetaResult.Failed).failure
        assertEquals(MetaFailure.UNSUPPORTED_FEATURE, failure(Samples.insertBeforeIdat(base, Samples.chunk("ZZZZ", ByteArray(3)))))
        // a CRC mismatch on a kept chunk is MALFORMED; on a dropped chunk it is ignored
        val badIdat = base.copyOf().also { val c = TestPngWalker.walk(base).chunks.first { it.type == "IDAT" }; it[c.at + 8 + c.data.size] = (it[c.at + 8 + c.data.size] + 1).toByte() }
        assertEquals(MetaFailure.MALFORMED, failure(badIdat))
        val text = Samples.text("Comment", "x")
        val badText = text.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        assertTrue(strip(Samples.insertBeforeIdat(base, badText)).result is MetaResult.Ok)
        // first chunk not IHDR; a bad type; no IDAT
        val w = TestPngWalker.walk(base)
        val noIhdr = base.copyOfRange(0, 8) + base.copyOfRange(w.chunks[1].at, base.size)
        assertEquals(MetaFailure.MALFORMED, failure(noIhdr))
        assertEquals(MetaFailure.MALFORMED, failure(Samples.insertBeforeIdat(base, byteArrayOf(0, 0, 0, 0, 0x31, 0x32, 0x33, 0x34, 0, 0, 0, 0))))
        val noIdat = base.copyOfRange(0, w.chunks[1].at) + base.copyOfRange(w.chunks.last().at, base.size)
        assertEquals(MetaFailure.MALFORMED, failure(noIdat))
    }
}

/** T02 M4: ImageIO decodes the same pixels and its PNG metadata tree has no text, time or unknown chunk. */
class PngImageIoReadBackTest {
    init {
        System.setProperty("java.awt.headless", "true")
    }

    private fun all(n: Node): Sequence<Element> = sequence {
        if (n is Element) yield(n)
        var c = n.firstChild
        while (c != null) { yieldAll(all(c)); c = c.nextSibling }
    }

    @Test
    fun pixelsAndTree() {
        for (f in Samples.pngFixtures().filter { it.decodable }) for (mode in StripMode.entries) {
            val name = "${f.name}/$mode"
            val copy = stripOk(f.bytes, mode, name)
            val a = ImageIO.read(ByteArrayInputStream(f.bytes)); val b = ImageIO.read(ByteArrayInputStream(copy))
            assertTrue("$name: raster", a.raster.getPixels(0, 0, a.width, a.height, null as IntArray?).contentEquals(b.raster.getPixels(0, 0, b.width, b.height, null as IntArray?)))
            assertTrue("$name: rgb", a.getRGB(0, 0, a.width, a.height, null, 0, a.width).contentEquals(b.getRGB(0, 0, b.width, b.height, null, 0, b.width)))
            val r = ImageIO.getImageReadersByFormatName("png").next()
            val tree = ImageIO.createImageInputStream(ByteArrayInputStream(copy)).use { iis -> r.input = iis; r.getImageMetadata(0).getAsTree("javax_imageio_png_1.0") }
            val nodes = all(tree).map { it.nodeName }.toSet()
            for (n in listOf("tEXt", "zTXt", "iTXt", "tIME")) assertFalse("$name: $n", n in nodes)
            val unknown = all(tree).filter { it.nodeName == "UnknownChunk" }.map { it.getAttribute("type") }.toList()
            val allowed = if (mode == StripMode.CLEAN && f.orientation != 1) listOf("eXIf") else emptyList()
            assertEquals("$name: unknown chunks", allowed, unknown)
        }
    }
}

class PngTruncationTest {
    @Test
    fun everyPrefix() {
        val fx = Samples.pngFixtures()
        Robustness.truncation("rgb", PictureFormat.PNG, Samples.pngRgb)
        Robustness.truncation("exif-o6", PictureFormat.PNG, fx.first { it.name == "png-exif-o6" }.bytes)
        Robustness.truncation("apng", PictureFormat.PNG, fx.first { it.name == "png-apng" }.bytes)
    }
}

class PngFuzzTest {
    @Test
    fun mutations() {
        val fx = Samples.pngFixtures()
        Robustness.fuzz("everything", PictureFormat.PNG, fx.first { it.name == "png-rgb-everything" }.bytes, 3000, 201)
        Robustness.fuzz("fabricated", PictureFormat.PNG, fx.first { it.name == "png-fabricated-full" }.bytes, 3000, 202)
        Robustness.fuzz("apng", PictureFormat.PNG, fx.first { it.name == "png-apng" }.bytes, 3000, 203)
    }
}
