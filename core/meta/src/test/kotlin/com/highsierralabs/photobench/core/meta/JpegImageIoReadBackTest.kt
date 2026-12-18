package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.meta.testkit.Samples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/** T02 M1: the JDK's own JPEG reader sees the same pixels and none of the dropped segments. */
class JpegImageIoReadBackTest {
    init {
        System.setProperty("java.awt.headless", "true")
    }

    private fun decode(b: ByteArray): BufferedImage = ImageIO.read(ByteArrayInputStream(b)) ?: throw AssertionError("not decodable")

    private fun rgb(i: BufferedImage) = i.getRGB(0, 0, i.width, i.height, null, 0, i.width)

    private fun tree(b: ByteArray): Element {
        val r = ImageIO.getImageReadersByFormatName("jpeg").next()
        ImageIO.createImageInputStream(ByteArrayInputStream(b)).use { iis ->
            r.input = iis
            val m = r.getImageMetadata(0)
            return m.getAsTree("javax_imageio_jpeg_image_1.0") as Element
        }
    }

    private fun all(n: Node): Sequence<Element> = sequence {
        if (n is Element) yield(n)
        var c = n.firstChild
        while (c != null) { yieldAll(all(c)); c = c.nextSibling }
    }

    @Test
    fun pixelsAndMetadataTree() {
        val fixtures = Samples.jpegFixtures().filter { it.decodable }
        assertTrue(fixtures.size >= 5)
        for (f in fixtures) for (mode in StripMode.entries) {
            val name = "${f.name}/$mode"
            val copy = stripOk(f.bytes, mode, name)
            assertTrue("$name: pixels", rgb(decode(f.bytes)).contentEquals(rgb(decode(copy))))
            val nodes = all(tree(copy)).toList()
            val unknown = nodes.filter { it.nodeName == "unknown" }.map { it.getAttribute("MarkerTag").toInt() }
            val allowedApp1 = if (mode == StripMode.CLEAN && f.orientation != 1) 1 else 0
            assertEquals("$name: APP1", allowedApp1, unknown.count { it == 0xE1 })
            assertFalse("$name: APP11", unknown.contains(0xEB))
            assertFalse("$name: APP13", unknown.contains(0xED))
            assertFalse("$name: com", nodes.any { it.nodeName == "com" })
            assertFalse("$name: JFXX", nodes.any { it.nodeName == "JFXX" })
            nodes.filter { it.nodeName == "app0JFIF" }.forEach {
                assertEquals("$name: thumbWidth", "0", it.getAttribute("thumbWidth"))
                assertEquals("$name: thumbHeight", "0", it.getAttribute("thumbHeight"))
            }
            assertEquals("$name: app2ICC", f.colourProfile, nodes.any { it.nodeName == "app2ICC" })
            if (allowedApp1 == 1) {
                // ImageIO keeps the APP1 as an unknown marker with its data: one segment of 36 bytes on disk (34 of payload).
                val u = nodes.first { it.nodeName == "unknown" && it.getAttribute("MarkerTag").toInt() == 0xE1 }
                val data = (u as javax.imageio.metadata.IIOMetadataNode).userObject as ByteArray
                assertEquals("$name: orientation APP1 payload", 32, data.size)
            }
        }
    }
}
