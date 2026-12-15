package com.multirecognize.app.recognition

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.CRC32
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin

/**
 * Shazam 签名生成器。
 *
 * 移植自 shazamio/shazamio-core（MIT）的 Rust 算法（src/fingerprinting/algorithm.rs +
 * signature_format.rs）。输入为 16kHz 单声道 16-bit PCM，输出为标准 Shazam 签名的
 * data URI（`data:audio/vnd.shazam.sig;base64,...`），可直接 POST 到 discovery/v5 端点。
 *
 * 关键参数（与参考实现一致）：
 *  - 帧长 2048 / hop 128，Hann 窗，非归一化 DFT（归一化常数 131072）
 *  - 峰值检测：4 个频带（250-520/520-1450/1450-3500/3500-5500 Hz），细化到 1/64 bin
 *  - 序列化：48 字节头 + CRC32 + 4 段频带（delta 编码峰值）
 */
object ShazamFingerprint {

    const val SAMPLE_RATE_HZ = 16000
    const val MIN_SAMPLES = 2048

    private const val FRAME_LENGTH = 2048
    private const val HOP_LENGTH = 128
    private const val BIN_COUNT = FRAME_LENGTH / 2 + 1          // 1025
    private const val HISTORY_LENGTH = 256
    private const val PEAK_LAG = 45
    private const val REFERENCE_LAG = 48
    private val FREQUENCY_NEIGHBOUR_DISTANCES = intArrayOf(2, 3, 6, 9)
    private val TIME_NEIGHBOUR_DISTANCES = intArrayOf(4, 7, 14, 21, 28, 35, 42)
    private val SPREAD_BACK_LAGS = intArrayOf(1, 3, 6)
    private const val FIRST_PEAK_BIN = 10
    private const val LAST_PEAK_BIN = 1014
    private const val MIN_PEAK_POWER = 1.0f / 64.0f
    private const val REFINED_BIN_HZ_NUMERATOR = 125
    private const val REFINED_BIN_HZ_DENOMINATOR = 1024
    private const val DEFAULT_SEGMENT_SECONDS = 12

    // 签名格式常量
    private const val HEADER_MAGIC = 0xcafe2580.toInt()
    private const val HEADER_SECOND_MAGIC = 0x94119c00.toInt()
    private const val HEADER_FIXED_VALUE = 0x007c0000
    private const val SAMPLE_RATE_ID_SHIFT = 27
    private const val BODY_MAGIC = 0x40000000
    private const val BAND_MARKER_BASE = 0x60030040
    private const val FRAME_ESCAPE = 0xff
    private const val DATA_URI_PREFIX = "data:audio/vnd.shazam.sig;base64,"

    /** 一个频带峰值（frame 为 hop 序号，refinedBin 为 1/64 bin 精度）。 */
    data class Peak(val frame: Int, val magnitude: Int, val refinedBin: Int)

    /** 指纹结果。 */
    class Result(
        val sampleRateHz: Int,
        val sampleCount: Int,
        val peaksByBand: Map<Int, List<Peak>>,
    ) {
        /** 时长（毫秒），f32 截断，与参考实现一致。 */
        val durationMs: Int
            get() = (sampleCount.toFloat() / sampleRateHz.toFloat() * 1000f).toInt()

        /** 序列化为 Shazam data URI。 */
        fun toDataUri(): String = DATA_URI_PREFIX + Base64.getEncoder().encodeToString(encode())

        private fun encode(): ByteArray {
            val body = ByteArrayOutputStream()
            for (band in peaksByBand.keys.sorted()) {
                val peaks = peaksByBand[band] ?: continue
                val encoded = encodePeaks(peaks)
                writeLe32(body, BAND_MARKER_BASE + band)
                writeLe32(body, encoded.size)
                body.write(encoded)
                while (body.size() % 4 != 0) body.write(0)
            }
            val bodyLength = body.size() + 8
            val paddedSampleCount = sampleCount + sampleRateHz * 24 / 100
            val sampleRateId = when (sampleRateHz) {
                8000 -> 1; 11025 -> 2; 16000 -> 3; 32000 -> 4; 44100 -> 5; 48000 -> 6
                else -> throw RecognitionException("Shazam 不支持的采样率 $sampleRateHz")
            }

            val sig = ByteArrayOutputStream(48 + bodyLength)
            writeLe32(sig, HEADER_MAGIC)
            writeLe32(sig, 0)                                   // 校验和占位
            writeLe32(sig, bodyLength)
            writeLe32(sig, HEADER_SECOND_MAGIC)
            writeLe32(sig, 0); writeLe32(sig, 0); writeLe32(sig, 0)
            writeLe32(sig, sampleRateId shl SAMPLE_RATE_ID_SHIFT)
            writeLe32(sig, 0); writeLe32(sig, 0)
            writeLe32(sig, paddedSampleCount)
            writeLe32(sig, HEADER_FIXED_VALUE)
            writeLe32(sig, BODY_MAGIC)
            writeLe32(sig, bodyLength)
            sig.write(body.toByteArray())

            val bytes = sig.toByteArray()
            val crc = CRC32()
            crc.update(bytes, 8, bytes.size - 8)
            val checksum = crc.value.toInt()
            bytes[4] = (checksum and 0xFF).toByte()
            bytes[5] = ((checksum shr 8) and 0xFF).toByte()
            bytes[6] = ((checksum shr 16) and 0xFF).toByte()
            bytes[7] = ((checksum shr 24) and 0xFF).toByte()
            return bytes
        }
    }

    /** 对 16kHz PCM 生成签名。超长时取中间 12 秒，与参考实现一致。 */
    fun fingerprint(samples: ShortArray): Result {
        val segment = middleSegment(samples)
        val spec = Spectrogram()
        var hop = 0
        while (hop + HOP_LENGTH <= segment.size) {
            spec.pushHop(segment, hop)
            hop += HOP_LENGTH
        }
        val peaks = HashMap<Int, List<Peak>>()
        for (band in 0..3) {
            if (spec.peaks[band].isNotEmpty()) peaks[band] = spec.peaks[band].toList()
        }
        return Result(SAMPLE_RATE_HZ, segment.size, peaks)
    }

    private fun middleSegment(samples: ShortArray): ShortArray {
        val segmentSamples = DEFAULT_SEGMENT_SECONDS * SAMPLE_RATE_HZ
        if (samples.size <= segmentSamples) return samples
        val middle = samples.size / 2
        val half = segmentSamples / 2
        return samples.copyOfRange(middle - half, middle + half)
    }

    private class Frame {
        val power = FloatArray(BIN_COUNT)
        val spread = FloatArray(BIN_COUNT)
    }

    private class History {
        val frames = Array(HISTORY_LENGTH) { Frame() }
        var count = 0
        fun slot(lag: Int) = (count + HISTORY_LENGTH - 1 - lag) % HISTORY_LENGTH
        fun ago(lag: Int) = frames[slot(lag)]
    }

    private class Spectrogram {
        private val window = FloatArray(FRAME_LENGTH) { i ->
            val pos = i + 1
            val s = sin(PI * pos / (FRAME_LENGTH + 1.0))
            (s * s).toFloat()
        }
        private val frame = ShortArray(FRAME_LENGTH)
        private val fftRe = DoubleArray(FRAME_LENGTH)
        private val fftIm = DoubleArray(FRAME_LENGTH)
        private val history = History()
        val peaks = Array(4) { ArrayList<Peak>() }

        fun pushHop(samples: ShortArray, start: Int) {
            System.arraycopy(frame, HOP_LENGTH, frame, 0, FRAME_LENGTH - HOP_LENGTH)
            System.arraycopy(samples, start, frame, FRAME_LENGTH - HOP_LENGTH, HOP_LENGTH)

            val power = powerSpectrum()
            val spread = power.copyOf()
            for (bin in 0 until BIN_COUNT - 2) {
                spread[bin] = maxOf(power[bin], power[bin + 1], power[bin + 2])
            }

            history.count += 1
            for (lag in SPREAD_BACK_LAGS) {
                val earlier = history.ago(lag).spread
                for (i in earlier.indices) {
                    val s = spread[i]
                    if (s > earlier[i]) earlier[i] = s
                }
            }
            val f = history.ago(0)
            System.arraycopy(power, 0, f.power, 0, BIN_COUNT)
            System.arraycopy(spread, 0, f.spread, 0, BIN_COUNT)

            if (history.count > PEAK_LAG) pickPeaks()
        }

        private fun powerSpectrum(): FloatArray {
            for (i in 0 until FRAME_LENGTH) {
                fftRe[i] = frame[i].toDouble() * window[i].toDouble()
                fftIm[i] = 0.0
            }
            fft(fftRe, fftIm)
            val power = FloatArray(BIN_COUNT)
            for (k in 0 until BIN_COUNT) {
                val re = fftRe[k]
                val im = fftIm[k]
                val p = ((re * re + im * im) / 131072.0).toFloat()
                power[k] = if (p > 1e-10f) p else 1e-10f
            }
            return power
        }

        /** 非归一化 radix-2 Cooley-Tukey 正向 DFT（实数输入）。 */
        private fun fft(re: DoubleArray, im: DoubleArray) {
            val n = re.size
            var j = 0
            for (i in 1 until n) {
                var bit = n shr 1
                while (j and bit != 0) {
                    j = j xor bit
                    bit = bit shr 1
                }
                j = j xor bit
                if (i < j) {
                    var t = re[i]; re[i] = re[j]; re[j] = t
                    t = im[i]; im[i] = im[j]; im[j] = t
                }
            }
            var len = 2
            while (len <= n) {
                val ang = -2.0 * PI / len
                val wRe = cos(ang)
                val wIm = sin(ang)
                val half = len shr 1
                var i = 0
                while (i < n) {
                    var curRe = 1.0
                    var curIm = 0.0
                    for (k in 0 until half) {
                        val a = i + k
                        val b = a + half
                        val uRe = re[a]; val uIm = im[a]
                        val vRe = re[b] * curRe - im[b] * curIm
                        val vIm = re[b] * curIm + im[b] * curRe
                        re[a] = uRe + vRe; im[a] = uIm + vIm
                        re[b] = uRe - vRe; im[b] = uIm - vIm
                        val nRe = curRe * wRe - curIm * wIm
                        curIm = curRe * wIm + curIm * wRe
                        curRe = nRe
                    }
                    i += len
                }
                len = len shl 1
            }
        }

        private fun pickPeaks() {
            val frameIndex = history.count - 1 - PEAK_LAG
            val candidate = history.ago(PEAK_LAG).power
            val reference = history.ago(REFERENCE_LAG).spread
            val timeNeighbours = TIME_NEIGHBOUR_DISTANCES.flatMap {
                listOf(history.ago(REFERENCE_LAG - it).spread, history.ago(REFERENCE_LAG + it).spread)
            }

            for (bin in FIRST_PEAK_BIN..LAST_PEAK_BIN) {
                val power = candidate[bin]
                val below = bin - 1
                if (power < MIN_PEAK_POWER || power < reference[below]) continue

                var beatsFreq = true
                for (d in FREQUENCY_NEIGHBOUR_DISTANCES) {
                    if (power <= reference[below - d] || power <= reference[below + d]) {
                        beatsFreq = false; break
                    }
                }
                if (!beatsFreq) continue

                var beatsTime = true
                for (neighbour in timeNeighbours) {
                    if (power <= neighbour[below]) { beatsTime = false; break }
                }
                if (!beatsTime) continue

                val magnitude = logMagnitude(power)
                val refinedBin = refineBin(
                    bin,
                    logMagnitude(candidate[bin - 1]),
                    magnitude,
                    logMagnitude(candidate[bin + 1]),
                )
                val freqHz = refinedBin * REFINED_BIN_HZ_NUMERATOR / REFINED_BIN_HZ_DENOMINATOR
                val band = bandFor(freqHz) ?: continue
                peaks[band].add(Peak(frameIndex, magnitude.toInt() and 0xFFFF, refinedBin))
            }
        }
    }

    private fun logMagnitude(power: Float): Float {
        val l = ln(power.toDouble()).toFloat()
        return (if (l < MIN_PEAK_POWER) MIN_PEAK_POWER else l) * 1477.3f + 6144.0f
    }

    private fun refineBin(bin: Int, below: Float, peak: Float, above: Float): Int {
        val curvature = peak * 2f - below - above
        val vertexOffset = (above - below) * 32f / curvature
        return (bin * 64 + vertexOffset.toInt()) and 0xFFFF
    }

    private fun bandFor(freqHz: Int): Int? = when (freqHz) {
        in 250..519 -> 0
        in 520..1449 -> 1
        in 1450..3499 -> 2
        in 3500..5500 -> 3
        else -> null
    }

    private fun encodePeaks(peaks: List<Peak>): ByteArray {
        val out = ByteArrayOutputStream(peaks.size * 5)
        var previousFrame = 0
        for (peak in peaks) {
            var delta = peak.frame - previousFrame
            if (delta >= FRAME_ESCAPE) {
                out.write(FRAME_ESCAPE)
                writeLe32(out, peak.frame)
                delta = 0
            }
            out.write(delta and 0xFF)
            out.write(peak.magnitude and 0xFF)
            out.write((peak.magnitude shr 8) and 0xFF)
            out.write(peak.refinedBin and 0xFF)
            out.write((peak.refinedBin shr 8) and 0xFF)
            previousFrame = peak.frame
        }
        return out.toByteArray()
    }

    private fun writeLe32(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
        out.write((value shr 16) and 0xFF)
        out.write((value shr 24) and 0xFF)
    }
}
