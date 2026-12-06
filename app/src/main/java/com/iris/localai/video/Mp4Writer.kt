package com.iris.localai.video

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream

/** Header of an RTAV file (native/video/iris_video.h): "RTAV", then int32 LE width, height, frames, fps. */
data class RtavHeader(val width: Int, val height: Int, val frames: Int, val fps: Int) {
    val frameBytes: Int get() = width * height * 3

    companion object {
        const val SIZE = 20

        fun read(input: InputStream): RtavHeader {
            val b = ByteArray(SIZE)
            DataInputStream(input).readFully(b)
            if (String(b, 0, 4, Charsets.US_ASCII) != "RTAV") throw IOException("not an RTAV file")
            fun i(o: Int) = (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8) or
                ((b[o + 2].toInt() and 0xff) shl 16) or ((b[o + 3].toInt() and 0xff) shl 24)
            val h = RtavHeader(i(4), i(8), i(12), i(16))
            if (h.width <= 0 || h.height <= 0 || h.frames <= 0 || h.fps <= 0 || h.width > 4096 || h.height > 4096) throw IOException("bad RTAV header")
            return h
        }
    }
}

/** RGB → BT.601 limited-range YUV, the way H.264 players expect it. Pure (unit-tested). */
object Yuv {
    fun y(r: Int, g: Int, b: Int): Int = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
    fun u(r: Int, g: Int, b: Int): Int = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
    fun v(r: Int, g: Int, b: Int): Int = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
}

/** Encodes an RTAV clip into an H.264 MP4 with the phone's own encoder (MediaCodec + MediaMuxer). */
object Mp4Writer {

    fun convert(raw: File, mp4: File) {
        raw.inputStream().buffered(1 shl 20).use { input ->
            val h = RtavHeader.read(input)
            encode(h, mp4) { frame ->
                try { DataInputStream(input).readFully(frame); true } catch (_: EOFException) { false }
            }
        }
    }

    private fun encode(h: RtavHeader, out: File, next: (ByteArray) -> Boolean) {
        val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, h.width, h.height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, (h.width * h.height * h.fps * 0.25).toInt().coerceAtLeast(500_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, h.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var started = false
        try {
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val rgb = ByteArray(h.frameBytes)
            val info = MediaCodec.BufferInfo()
            var index = 0
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val pts = index * 1_000_000L / h.fps
                        if (index < h.frames && next(rgb)) {
                            val img = codec.getInputImage(i) ?: throw IOException("encoder has no input image")
                            fill(img, rgb, h.width, h.height)
                            codec.queueInputBuffer(i, 0, h.width * h.height * 3 / 2, pts, 0)
                            index++
                        } else {
                            codec.queueInputBuffer(i, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(codec.outputFormat); muxer.start(); started = true
                    }
                    o >= 0 -> {
                        val buf = codec.getOutputBuffer(o)
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (buf != null && info.size > 0 && started) {
                            buf.position(info.offset); buf.limit(info.offset + info.size)
                            muxer.writeSampleData(track, buf, info)
                        }
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
            if (index == 0) throw IOException("no frames")
        } finally {
            runCatching { codec.stop() }; codec.release()
            runCatching { if (started) muxer.stop() }; muxer.release()
        }
    }

    /** Writes one RGB frame into the encoder's YUV 4:2:0 image, whatever its plane layout. */
    private fun fill(img: android.media.Image, rgb: ByteArray, w: Int, h: Int) {
        val (yp, up, vp) = img.planes
        val yb = yp.buffer; val ub = up.buffer; val vb = vp.buffer
        for (y in 0 until h) {
            val row = y * yp.rowStride
            for (x in 0 until w) {
                val p = (y * w + x) * 3
                yb.put(row + x * yp.pixelStride, Yuv.y(rgb[p].toInt() and 0xff, rgb[p + 1].toInt() and 0xff, rgb[p + 2].toInt() and 0xff).toByte())
            }
        }
        for (y in 0 until h / 2) {
            for (x in 0 until w / 2) {
                // average the 2x2 block
                var r = 0; var g = 0; var b = 0
                for (dy in 0..1) for (dx in 0..1) {
                    val p = ((y * 2 + dy) * w + x * 2 + dx) * 3
                    r += rgb[p].toInt() and 0xff; g += rgb[p + 1].toInt() and 0xff; b += rgb[p + 2].toInt() and 0xff
                }
                r /= 4; g /= 4; b /= 4
                ub.put(y * up.rowStride + x * up.pixelStride, Yuv.u(r, g, b).toByte())
                vb.put(y * vp.rowStride + x * vp.pixelStride, Yuv.v(r, g, b).toByte())
            }
        }
    }
}
