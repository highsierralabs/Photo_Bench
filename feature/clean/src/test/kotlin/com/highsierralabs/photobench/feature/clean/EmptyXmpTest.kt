package com.highsierralabs.photobench.feature.clean

import com.highsierralabs.photobench.core.meta.MetaLister
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.PictureFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/**
 * v1.1 fixes 1.9 (the orchestrator's question): what core/meta's lister gives for the stranger's XMP, a packet of 58
 * characters with no property in it, and for the same packet with its bytes blanked to zeros (as a redacting reader
 * might serve it). Fabricated bytes only.
 */
class EmptyXmpTest {
    private val packet = "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF/></x:xmpmeta>"

    private fun jpegWithXmp(body: ByteArray): ByteArray {
        val id = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.ISO_8859_1)
        val len = 2 + id.size + body.size
        return ByteArrayOutputStream().apply {
            write(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte(), (len shr 8).toByte(), len.toByte()))
            write(id)
            write(body)
            write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
        }.toByteArray()
    }

    private fun xmpValue(bytes: ByteArray): String =
        MetaLister.list({ bytes.inputStream() }, PictureFormat.JPEG).fields.single { it.group == MetaGroup.XMP }.value

    @Test
    fun theListerKeepsTheMarkupOfAPacketWithNoProperties() {
        assertEquals(58, packet.length)
        val v = xmpValue(jpegWithXmp(packet.toByteArray(Charsets.UTF_8)))
        assertEquals(packet, v)
        assertTrue(MetaDetail.isEmptyXmp(v))
        assertEquals(ViewerWording.XMP_NO_PROPERTIES, ViewerWording.xmpNote(v))
    }

    /**
     * Since T02 M9 (architecture.md D-37) a packet Android blanked to zeros is reported as hidden, not empty (this case
     * expected "(empty)" before): the summary says so and never "an empty XMP packet", and the viewer adds no "empty" note.
     */
    @Test
    fun aBlankedPacketReadsAsHiddenNotEmpty() {
        val v = xmpValue(jpegWithXmp(ByteArray(packet.length)))
        assertEquals(MetaLister.XMP_HIDDEN, v)
        assertEquals(null, ViewerWording.xmpNote(v))
        val d = MetaDetail.of(MetaLister.list({ jpegWithXmp(ByteArray(packet.length)).inputStream() }, PictureFormat.JPEG))
        assertEquals(false, d.xmpEmpty)
        assertEquals(true, d.xmpHidden)
        val words = MetaWording.words(com.highsierralabs.photobench.core.model.MetaKind.XMP, detail = d)
        assertEquals("extra description data (XMP), some or all hidden by Android", words)
    }
}
