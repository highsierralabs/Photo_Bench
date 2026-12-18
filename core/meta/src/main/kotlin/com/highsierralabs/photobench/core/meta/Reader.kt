package com.highsierralabs.photobench.core.meta

import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32

/**
 * A forward-only reader over one stream through one buffer of its own. Keeps the absolute position and a CRC-32 of every
 * byte consumed while [crcOn] (pass 1 and pass 2 compare it to tell that the source did not change). Running out of
 * bytes throws MetaException(TRUNCATED).
 */
internal class Reader(private val input: InputStream, private val buf: ByteArray) {
    private var base = 0L
    private var bufPos = 0
    private var bufLen = 0
    private var crcFrom = 0
    private var crcOn = true
    private val crc = CRC32()

    /** Absolute offset of the next byte. */
    val pos: Long get() = base + bufPos

    /** CRC-32 of the bytes consumed so far while the CRC was on. */
    fun crcValue(): Long {
        flushCrc()
        return crc.value
    }

    /** Stops feeding the CRC (after the region a plan depends on). */
    fun stopCrc() {
        flushCrc()
        crcOn = false
    }

    private fun flushCrc() {
        if (crcOn && bufPos > crcFrom) crc.update(buf, crcFrom, bufPos - crcFrom)
        crcFrom = bufPos
    }

    /** Loads the next block; false at the end of the stream. */
    private fun refill(): Boolean {
        flushCrc()
        base += bufLen
        bufPos = 0
        bufLen = 0
        crcFrom = 0
        while (true) {
            val n = input.read(buf, 0, buf.size)
            if (n < 0) return false
            if (n > 0) {
                bufLen = n
                return true
            }
        }
    }

    private fun truncated(): Nothing = fail(MetaFailure.TRUNCATED, "file ends at $pos")

    /** At offset 0 only: the first n bytes (fewer at the end of the stream), without consuming them. */
    fun head(n: Int): ByteArray {
        check(base == 0L && bufPos == 0) { "head is read at offset 0" }
        while (bufLen < n) {
            val k = input.read(buf, bufLen, n - bufLen)
            if (k < 0) break
            bufLen += k
        }
        return buf.copyOf(minOf(n, bufLen))
    }

    /** True when at least one more byte exists. */
    fun hasMore(): Boolean = bufPos < bufLen || refill()

    fun u8(): Int {
        if (bufPos >= bufLen && !refill()) truncated()
        return buf[bufPos++].toInt() and 0xFF
    }

    fun be16(): Int = (u8() shl 8) or u8()
    fun be32(): Long = (be16().toLong() shl 16) or be16().toLong()
    fun le32(): Long = u8().toLong() or (u8().toLong() shl 8) or (u8().toLong() shl 16) or (u8().toLong() shl 24)

    /** Reads exactly len bytes into dst at off, feeding [tap] too. */
    fun read(dst: ByteArray, off: Int, len: Int, tap: CRC32? = null) {
        var o = off
        var left = len
        while (left > 0) {
            if (bufPos >= bufLen && !refill()) truncated()
            val k = minOf(left, bufLen - bufPos)
            System.arraycopy(buf, bufPos, dst, o, k)
            tap?.update(buf, bufPos, k)
            bufPos += k
            o += k
            left -= k
        }
    }

    /** Skips exactly n bytes (they are read, so they count in the CRC), feeding [tap] too. */
    fun skip(n: Long, tap: CRC32? = null) {
        var left = n
        while (left > 0) {
            if (bufPos >= bufLen && !refill()) truncated()
            val k = minOf(left, (bufLen - bufPos).toLong()).toInt()
            tap?.update(buf, bufPos, k)
            bufPos += k
            left -= k
        }
    }

    /** Copies exactly n bytes to out. */
    fun copyTo(out: OutputStream, n: Long) {
        var left = n
        while (left > 0) {
            if (bufPos >= bufLen && !refill()) truncated()
            val k = minOf(left, (bufLen - bufPos).toLong()).toInt()
            out.write(buf, bufPos, k)
            bufPos += k
            left -= k
        }
    }

    /** Advances to the next 0xFF byte without consuming it. */
    fun skipToFF() {
        while (true) {
            if (bufPos >= bufLen && !refill()) truncated()
            val b = buf
            var i = bufPos
            val end = bufLen
            while (i < end && b[i] != FF) i++
            bufPos = i
            if (i < end) return
        }
    }

    /** Consumes and counts every remaining byte. */
    fun countRest(): Long {
        var n = (bufLen - bufPos).toLong()
        bufPos = bufLen
        while (refill()) {
            n += bufLen
            bufPos = bufLen
        }
        return n
    }

    private companion object {
        const val FF: Byte = -1
    }
}
