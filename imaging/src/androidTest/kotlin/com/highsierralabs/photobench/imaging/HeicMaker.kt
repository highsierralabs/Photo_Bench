package com.highsierralabs.photobench.imaging

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import java.io.File

/**
 * Makes a HEIC still from a bitmap with the platform only (plans/T04-imaging.md M8, route 1): one frame through the device's
 * HEIC image encoder, or else its HEVC video encoder, muxed by MediaMuxer as HEIF (API 28+), the track typed
 * image/vnd.android.heic as androidx.heifwriter does. Returns null, with [lastReason] set, when the device has neither encoder
 * or the encode fails. For tests only.
 */
object HeicMaker {
    @Volatile var lastReason: String = ""
        private set

    private const val HEIC = MediaFormat.MIMETYPE_IMAGE_ANDROID_HEIC
    private const val HEVC = MediaFormat.MIMETYPE_VIDEO_HEVC
    private const val TAG = "PB_T04_HEIC"

    fun make(bitmap: Bitmap, out: File): File? {
        val w = bitmap.width and 1.inv()
        val h = bitmap.height and 1.inv()
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        var mime = HEIC
        var fmt = MediaFormat.createVideoFormat(HEIC, w, h)
        var name = list.findEncoderForFormat(fmt.also { it.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible) })
        if (name == null) {
            mime = HEVC
            fmt = MediaFormat.createVideoFormat(HEVC, w, h)
            fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            fmt.setInteger(MediaFormat.KEY_BIT_RATE, w * h * 8)
            fmt.setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 0)
            name = list.findEncoderForFormat(fmt)
                ?: list.codecInfos.firstOrNull { it.isEncoder && it.supportedTypes.any { t -> t.equals(HEVC, true) } }?.name
        }
        if (name == null) {
            val encoders = list.codecInfos.filter { it.isEncoder }.joinToString(",") { it.name }
            lastReason = "no HEIC image encoder and no HEVC video encoder for ${w}x$h (encoders: $encoders)"
            return null
        }
        if (mime == HEIC) fmt.setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ)
        Log.i(TAG, "encoder $name for $mime ${w}x$h")
        val codec = MediaCodec.createByCodecName(name)
        var muxer: MediaMuxer? = null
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
                        val image = codec.getInputImage(i) ?: error("no input image")
                        writeYuv(argb, w, h, image)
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
            lastReason = "made with $name ($mime) and MediaMuxer HEIF"
            return out.takeIf { it.length() > 0 }
        } catch (e: Exception) {
            lastReason = "the $name encode failed: ${e.javaClass.simpleName}: ${e.message?.take(120)}"
            Log.w(TAG, lastReason, e)
            out.delete()
            return null
        } finally {
            runCatching { codec.stop() }
            codec.release()
            runCatching { muxer?.release() }
        }
    }

    /** ARGB to BT.601 limited-range YUV 4:2:0 into the codec's flexible image. */
    private fun writeYuv(argb: IntArray, w: Int, h: Int, image: android.media.Image) {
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
