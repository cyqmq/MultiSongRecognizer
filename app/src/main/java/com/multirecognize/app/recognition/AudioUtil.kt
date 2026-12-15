package com.multirecognize.app.recognition

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteOrder

/**
 * 音频工具：m4a → 单声道 float PCM，以及重采样到 8kHz 16bit 小端（听歌识曲接口通用格式）。
 */
object AudioUtil {

    private const val TARGET_RATE = 8000

    /**
     * 用 MediaExtractor + MediaCodec 把 m4a/AAC 解码成单声道 float PCM。
     * 返回 (PCM, sampleRate)。
     */
    fun decodeM4a(file: File): Pair<FloatArray, Int> {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            var trackIndex = -1
            var mime: String? = null
            for (i in 0 until extractor.trackCount) {
                val m = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                if (m.startsWith("audio/")) {
                    trackIndex = i; mime = m; break
                }
            }
            if (trackIndex < 0) throw RecognitionException("录音中没有音频轨道")
            extractor.selectTrack(trackIndex)

            val format = extractor.getTrackFormat(trackIndex)
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            val codec = MediaCodec.createDecoderByType(mime!!)
            try {
                codec.configure(format, null, null, 0)
                codec.start()

                val samples = ArrayList<Float>(sampleRate * 10)
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                var guard = 0

                while (!outputDone && guard < 4000) {
                    guard++
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(10000)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)!!
                            val size = extractor.readSampleData(inBuf, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val outIdx = codec.dequeueOutputBuffer(info, 10000)
                    when {
                        outIdx >= 0 -> {
                            if (info.size > 0) {
                                val outBuf = codec.getOutputBuffer(outIdx)!!
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                // 取第一声道（去交错）
                                var s = 0
                                val total = shortBuf.remaining()
                                while (s < total) {
                                    samples.add(shortBuf.get(s) / 32768f)
                                    s += channelCount
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { }
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (inputDone) outputDone = true
                        }
                    }
                }
                if (samples.size < 2048) throw RecognitionException("录音解码失败")
                return samples.toFloatArray() to sampleRate
            } finally {
                try { codec.stop() } catch (_: Exception) {}
                codec.release()
            }
        } finally {
            extractor.release()
        }
    }

    /**
     * 把单声道 float PCM 重采样到 8kHz，并转成 16bit 小端字节。
     * maxSeconds 截断（<=0 表示不截断）。
     */
    fun toPcm8k16Bit(pcm: FloatArray, sampleRate: Int, maxSeconds: Double = 0.0): ByteArray {
        val shorts = toPcmShorts(pcm, sampleRate, TARGET_RATE, maxSeconds)
        val bytes = ByteArray(shorts.size * 2)
        for (i in shorts.indices) {
            val v = shorts[i].toInt()
            bytes[i * 2] = (v and 0xFF).toByte()
            bytes[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        return bytes
    }

    /** 重采样到 16kHz，返回 16-bit 单声道 PCM（Shazam 签名所需）。 */
    fun toPcm16kShorts(pcm: FloatArray, sampleRate: Int, maxSeconds: Double = 0.0): ShortArray =
        toPcmShorts(pcm, sampleRate, 16000, maxSeconds)

    /**
     * 线性插值重采样到目标采样率，返回 16-bit 单声道 PCM。
     * maxSeconds 截断（<=0 表示不截断）。
     */
    fun toPcmShorts(pcm: FloatArray, sampleRate: Int, targetRate: Int, maxSeconds: Double = 0.0): ShortArray {
        if (pcm.isEmpty() || sampleRate <= 0 || targetRate <= 0) return ShortArray(0)
        val maxLen = if (maxSeconds > 0) (maxSeconds * sampleRate).toInt() else pcm.size
        val usable = minOf(pcm.size, maxLen)
        val outLen = (usable.toDouble() * targetRate / sampleRate).toInt()
        val shorts = ShortArray(outLen)
        val step = sampleRate.toDouble() / targetRate
        var idx = 0
        for (i in 0 until outLen) {
            val pos = i * step
            val k = pos.toInt()
            val sample = if (k + 1 < usable) {
                val frac = (pos - k).toFloat()
                pcm[k] * (1f - frac) + pcm[k + 1] * frac
            } else {
                if (k < usable) pcm[k] else 0f
            }
            val v = (sample.coerceIn(-1f, 1f) * 32767f).toInt()
            shorts[idx++] = v.toShort()
        }
        return shorts
    }
}
