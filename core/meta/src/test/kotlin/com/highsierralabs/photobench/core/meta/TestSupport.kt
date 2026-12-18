package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.model.fixtures.Planted
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import java.io.ByteArrayOutputStream

/** One strip into memory: the result and the bytes written. */
internal class Stripped(val result: MetaResult<StripSummary>, val bytes: ByteArray) {
    val summary: StripSummary
        get() = (result as? MetaResult.Ok)?.value ?: throw AssertionError("expected Ok, got $result")
}

internal fun strip(b: ByteArray, mode: StripMode = StripMode.EXPORT, source: ByteSource = ByteSource.of(b)): Stripped {
    val out = ByteArrayOutputStream()
    val r = Meta.strip(source, out, mode)
    return Stripped(r, out.toByteArray())
}

internal fun stripOk(b: ByteArray, mode: StripMode = StripMode.EXPORT, name: String = ""): ByteArray {
    val s = strip(b, mode)
    if (s.result !is MetaResult.Ok) fail("$name: expected Ok, got ${s.result}")
    assertEquals("$name: bytesOut", s.bytes.size.toLong(), s.summary.bytesOut)
    assertEquals("$name: bytesIn", b.size.toLong(), s.summary.bytesIn)
    return s.bytes
}

/** True when text contains none of the planted marker strings. */
internal fun noPlanted(text: String): Boolean = Planted.ALL.none { text.contains(it) }

internal fun assertNoPlanted(what: String, text: String) {
    assertTrue("$what holds a planted value", noPlanted(text))
}

internal fun sameBytes(a: ByteArray, b: ByteArray) = a.contentEquals(b)
