package com.multirecognize.app.recognition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import java.util.zip.CRC32
import kotlin.math.PI
import kotlin.math.sin

/**
 * Shazam 指纹算法的结构性验证。
 *
 * 信号复刻 shazamio-core 的 probe（`aevalsrc`，含扫频 + 定频分量），另加一个
 * 3500-5400 Hz 扫频以稳定覆盖最高频带。参考实现测试
 * `the_whole_pipeline_peaks_in_every_band` 对 probe 断言 4 个频带都有峰值。
 */
class ShazamFingerprintTest {

    private val sampleRate = 16000

    @Test
    fun fingerprintCoversAllFourBands() {
        val samples = probeSignal(8.0)
        val result = ShazamFingerprint.fingerprint(samples)

        assertTrue(
            "所有 4 个频带都应有峰值，实际: ${result.peaksByBand.keys}",
            result.peaksByBand.keys.containsAll(listOf(0, 1, 2, 3))
        )
        // 12 秒窗口：8 秒录音取整段
        assertEquals(8 * sampleRate, result.sampleCount)
    }

    @Test
    fun dataUriHasValidStructure() {
        val samples = probeSignal(8.0)
        val uri = ShazamFingerprint.fingerprint(samples).toDataUri()

        assertTrue(uri.startsWith("data:audio/vnd.shazam.sig;base64,"))
        val bytes = Base64.getDecoder().decode(uri.substringAfter("base64,"))
        assertTrue("签名非空", bytes.size > 48)

        // 头部字段
        assertEquals(0xcafe2580.toInt(), readLe32(bytes, 0))
        assertEquals(0x94119c00.toInt(), readLe32(bytes, 12))
        assertEquals(3 shl 27, readLe32(bytes, 28))          // 16kHz → sample_rate_id 3
        assertEquals(0x007c0000, readLe32(bytes, 44))
        assertEquals(0x40000000, readLe32(bytes, 48))        // body magic

        // CRC32 覆盖 [8..end]
        val crc = CRC32()
        crc.update(bytes, 8, bytes.size - 8)
        assertEquals(crc.value.toInt(), readLe32(bytes, 4))

        // body 长度 = 签名总长 - 48
        val bodyLength = readLe32(bytes, 8)
        assertEquals(bodyLength, bytes.size - 48)
        assertEquals(bodyLength, readLe32(bytes, 52))        // body 内复制长度

        // samplems：8s @16kHz → 8000ms（f32 截断）
        assertEquals(8000, ShazamFingerprint.fingerprint(samples).durationMs)
    }

    @Test
    fun fingerprintIsDeterministic() {
        val samples = probeSignal(8.0)
        val a = ShazamFingerprint.fingerprint(samples).toDataUri()
        val b = ShazamFingerprint.fingerprint(samples).toDataUri()
        assertEquals(a, b)
    }

    @Test
    fun tooShortAudioYieldsEmptyPeaks() {
        val samples = probeSignal(0.3)  // 不足 12s，但够一帧
        val result = ShazamFingerprint.fingerprint(samples)
        assertTrue(result.peaksByBand.isEmpty())
    }

    private fun probeSignal(seconds: Double): ShortArray {
        val n = (seconds * sampleRate).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / sampleRate
            val left = 0.30 * sin(2 * PI * (300.0 + 180.0 * t) * t)
                + 0.22 * sin(2 * PI * 1237.0 * t)
                + 0.16 * sin(2 * PI * 3001.0 * t)
            val right = 0.28 * sin(2 * PI * (450.0 + 240.0 * t) * t)
                + 0.20 * sin(2 * PI * 1601.0 * t)
                + 0.14 * sin(2 * PI * 2699.0 * t)
            // 额外扫频覆盖最高频带（3500-5400 Hz）
            val high = 0.12 * sin(2 * PI * (3800.0 + 180.0 * t) * t)
            val mono = (left + right) / 2.0 + high
            out[i] = (mono.coerceIn(-1.0, 1.0) * 32767.0).toInt().toShort()
        }
        return out
    }

    private fun readLe32(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
}
