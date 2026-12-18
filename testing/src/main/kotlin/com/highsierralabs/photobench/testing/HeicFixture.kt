package com.highsierralabs.photobench.testing

import android.graphics.Bitmap
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import java.io.File

/**
 * Makes a HEIC still with the platform only, after T04's recipe (imaging's androidTest HeicMaker, plans/T04-imaging.md M8):
 * one frame of a bitmap through an HEVC video encoder, muxed by MediaMuxer's HEIF output (API 28+) with the track typed
 * image/vnd.android.heic. The software encoder `c2.android.hevc.encoder` is named outright first, because on the
 * emulator MediaCodecList.findEncoderForFormat returns null for it although it works (AGENTS.md, T04); then any encoder
 * findEncoderForFormat offers for video/hevc; then any HEVC encoder in the list. HEIC image (tiled) encoders are not
 * used. Returns null, with [lastReason] saying why, when the device has no such encoder or the encode fails.
 */
internal object HeicFixture {
    @Volatile var lastReason: String = "heic() has not been called yet"
        private set

    private const val HEIC = MediaFormat.MIMETYPE_IMAGE_ANDROID_HEIC
    private const val HEVC = MediaFormat.MIMETYPE_VIDEO_HEVC
    private const val NAMED = "c2.android.hevc.encoder"
    private const val TAG = "PB_FIXTURES"

    private fun format(w: Int, h: Int): MediaFormat = MediaFormat.createVideoFormat(HEVC, w, h).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        setInteger(MediaFormat.KEY_BIT_RATE, w * h * 8)
        setInteger(MediaFormat.KEY_FRAME_RATE, 30)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 0)
    }

    private fun encoderName(list: MediaCodecList, fmt: MediaFormat): String? {
        val hevc = list.codecInfos.filter { it.isEncoder && it.supportedTypes.any { t -> t.equals(HEVC, true) } }
        return hevc.firstOrNull { it.name == NAMED }?.name ?: list.findEncoderForFormat(fmt) ?: hevc.firstOrNull()?.name
    }

    /** The bitmap's even-sized top-left part as a HEIC in out; null (and out deleted) when none can be made. */
    fun make(bitmap: Bitmap, out: File): File? {
        val w = bitmap.width and 1.inv()
        val h = bitmap.height and 1.inv()
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val fmt = format(w, h)
        val name = encoderName(list, fmt)
        if (name == null) {
            lastReason = "this device has no HEVC video encoder (needed to make a HEIC with the platform only)"
            return null
        }
        val codec = try {
            MediaCodec.createByCodecName(name)
        } catch (e: Exception) {
            lastReason = "the $name encoder could not be created: ${e.javaClass.simpleName}"
            return null
        }
        var muxer: MediaMuxer? = null
        var ok = false
        try {
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val argb = IntArray(w * h)
            bitmap.getPixels(argb, 0, w, 0, 0, w, h)
            var fed = false
            var track = -1
            val info = MediaCodec.BufferInfo()
            var done = false
            var spins = 0
            while (!done && spins++ < 2000) {
                if (!fed) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        writeYuv(argb, w, h, codec.getInputImage(i) ?: error("no input image"))
                        codec.queueInputBuffer(i, 0, w * h * 3 / 2, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        fed = true
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = codec.outputFormat
                    f.setString(MediaFormat.KEY_MIME, HEIC)
                    f.setInteger(MediaFormat.KEY_WIDTH, w)
                    f.setInteger(MediaFormat.KEY_HEIGHT, h)
                    muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_HEIF)
                    track = muxer.addTrack(f)
                    muxer.start()
                } else if (o >= 0) {
                    val buf = codec.getOutputBuffer(o)!!
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && muxer != null && track >= 0) {
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        info.flags = info.flags or MediaCodec.BUFFER_FLAG_KEY_FRAME
                        muxer.writeSampleData(track, buf, info)
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) done = true
                }
            }
            if (!done) { lastReason = "the $name encoder did not finish"; return null }
            muxer?.stop()
            ok = out.length() > 0
            lastReason = if (ok) "made ${w}x$h with $name and MediaMuxer HEIF" else "the $name encode wrote nothing"
            return out.takeIf { ok }
        } catch (e: Exception) {
            lastReason = "the $name encode failed: ${e.javaClass.simpleName}: ${e.message?.take(120)}"
            Log.w(TAG, lastReason, e)
            return null
        } finally {
            runCatching { codec.stop() }
            codec.release()
            runCatching { muxer?.release() }
            if (!ok) out.delete()
        }
    }

    /** ARGB to BT.601 limited-range YUV 4:2:0 into the codec's flexible image. */
    private fun writeYuv(argb: IntArray, w: Int, h: Int, image: Image) {
        val (yp, up, vp) = image.planes
        for (y in 0 until h) for (x in 0 until w) {
            val c = argb[y * w + x]
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            val yy = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
            yp.buffer.put(y * yp.rowStride + x * yp.pixelStride, yy.coerceIn(0, 255).toByte())
        }
        for (y in 0 until h / 2) for (x in 0 until w / 2) {
            var r = 0; var g = 0; var b = 0
            for (dy in 0..1) for (dx in 0..1) {
                val c = argb[(2 * y + dy) * w + 2 * x + dx]
                r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF
            }
            r /= 4; g /= 4; b /= 4
            val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
            val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
            up.buffer.put(y * up.rowStride + x * up.pixelStride, u.coerceIn(0, 255).toByte())
            vp.buffer.put(y * vp.rowStride + x * vp.pixelStride, v.coerceIn(0, 255).toByte())
        }
    }
}
