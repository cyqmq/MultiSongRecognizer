package com.multirecognize.app.recognition.netease

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 网易云听歌识曲的音频指纹算法 —— 纯 Kotlin 移植（与 wasm 逐位一致）。
 *
 * 逆向自网易云浏览器插件的 afp.wasm（hyai 音频指纹 SDK），算法由
 * NeteaseCloudMusic-Audio-Recognize-Reverse（Go，GPL-3.0）逆向并验证。
 * 无需 WASM / WebView / JS 引擎。
 *
 * 流水线：8kHz 单声道 → Hamming(2048) + KISS FFT(2048, hop 160) → |X|² 功率谱
 * → musl logf 谱 → 3×3 局部峰值 → 干扰过滤 → 竞争抑制 → 二进制序列化
 * → zlib(6) → PKCS#7 → AES-128-ECB(key="4B97221F27F02907") → base64。
 *
 * JVM 的 Float 运算是 IEEE-754 且不融合乘加，天然等价于 wasm 的非融合算术，
 * 因此与 Go 参考实现逐位一致。
 */
object NeteaseFingerprint {

    private const val FINGERPRINT_RATE = 8000
    private const val FFT_LEN = 2048
    private const val HOP_LEN = 160
    private const val SPEC_BINS = 1025
    private const val FREQ_LO_BIN = 25
    private const val FREQ_HI_BIN = 1024   // exclusive
    private const val BAND_BINS = FREQ_HI_BIN - FREQ_LO_BIN // 999
    private const val NMS_FREQ_RAD = 30
    private const val NMS_TIME_RAD = 8
    private const val FILTER_FREQ = 10
    private const val FILTER_TIME = 5
    private const val VER_STR = "hyai_1.2.0_client_1.0.0"
    private const val AES_KEY = "4B97221F27F02907"
    private const val EPS = 1.119209287026024e-06f

    private val BUCKETS = intArrayOf(2, 3, 4, 6, 9, 12, 15)
    private const val TOLERANCE = 1.0
    private const val MAX_SECONDS = 16.0
    private const val MIN_SECONDS = 1.0

    private val hamming = FloatArray(FFT_LEN) { i ->
        (0.54 - 0.46 * cos(2.0 * PI * i / (FFT_LEN - 1))).toFloat()
    }

    private val fft = KissFFT(FFT_LEN)

    /** 指纹结果：rawdata(base64) + 应发送给接口的 duration */
    data class Fingerprint(
        val rawdata: String,
        val duration: Int,
        val usedSeconds: Double
    )

    /**
     * 对单声道 PCM（float，-1..1，sampleRate 任意）自适应时长生成指纹。
     * offsetSec 起始偏移；seconds<=0 表示用全部可用音频（封顶 16s）。
     */
    fun fingerprintAdaptive(
        pcm: FloatArray,
        sampleRate: Int,
        offsetSec: Double,
        seconds: Double
    ): Fingerprint {
        require(sampleRate > 0) { "invalid sample rate" }
        val start = offsetSec * sampleRate
        require(start < pcm.size) { "offset is past the end of audio" }
        val available = (pcm.size - start) / sampleRate
        val req = if (seconds <= 0 || seconds > available) available else seconds
        val (used, form, _) = chooseAdaptiveLength(req)
        val n = round(used * FINGERPRINT_RATE).toInt()
        require(n >= FFT_LEN) { "audio too short: $n samples" }
        val resampled = resampleAt(pcm, sampleRate, offsetSec, n)
        val raw = fingerprintRawSamples(resampled)
        return Fingerprint(
            rawdata = Base64.getEncoder().encodeToString(raw),
            duration = form,
            usedSeconds = n.toDouble() / FINGERPRINT_RATE
        )
    }

    /* ---------------- 自适应时长 ---------------- */

    private data class LengthChoice(val used: Double, val form: Int, val action: String)

    private fun chooseAdaptiveLength(sec: Double): LengthChoice {
        require(!sec.isNaN() && !sec.isInfinite()) { "invalid duration" }
        require(sec >= MIN_SECONDS) { "audio too short: need at least ${MIN_SECONDS}s" }

        var best = 0
        var bestDiff = Double.MAX_VALUE
        for (b in BUCKETS) {
            val d = abs(b - sec)
            if (d <= TOLERANCE && d <= bestDiff) { best = b; bestDiff = d }
        }
        if (best != 0) return LengthChoice(sec, best, "keep")

        if (sec > MAX_SECONDS) {
            return LengthChoice(MAX_SECONDS, BUCKETS.last(), "truncate")
        }

        var lowerF = 0; var upperF = 0
        var lowerTarget = 0.0; var upperTarget = 0.0
        for (b in BUCKETS) {
            if (b + TOLERANCE < sec) { lowerF = b; lowerTarget = b + TOLERANCE }
            if (b - TOLERANCE > sec && upperF == 0) { upperF = b; upperTarget = b - TOLERANCE }
        }
        if (lowerF == 0 || upperF == 0) {
            return LengthChoice(MAX_SECONDS, BUCKETS.last(), "truncate")
        }
        return if (upperTarget - sec <= sec - lowerTarget) {
            LengthChoice(upperTarget, upperF, "pad")
        } else {
            LengthChoice(lowerTarget, lowerF, "truncate")
        }
    }

    /* ---------------- 重采样到 8kHz ---------------- */

    private fun resampleAt(pcm: FloatArray, sampleRate: Int, offsetSec: Double, n: Int): FloatArray {
        val out = FloatArray(n)
        if (sampleRate <= 0 || n <= 0) return out
        val start = offsetSec * sampleRate
        val step = sampleRate.toDouble() / FINGERPRINT_RATE
        for (i in 0 until n) {
            val pos = start + i * step
            val k = pos.toInt()
            if (k < 0 || k >= pcm.size) break
            val frac = (pos - k).toFloat()
            if (frac == 0f || k + 1 >= pcm.size) {
                out[i] = pcm[k]
            } else {
                out[i] = pcm[k] * (1f - frac) + pcm[k + 1] * frac
            }
        }
        return out
    }

    /* ---------------- 谱图 ---------------- */

    private fun spectrogram(pcm: FloatArray): Pair<FloatArray, Int> {
        require(pcm.size >= FFT_LEN) { "audio too short" }
        val frames = 1 + (pcm.size - FFT_LEN) / HOP_LEN
        val spec = FloatArray(frames * SPEC_BINS)
        val bufRe = FloatArray(FFT_LEN)
        val bufIm = FloatArray(FFT_LEN)
        val outRe = FloatArray(FFT_LEN)
        val outIm = FloatArray(FFT_LEN)
        for (f in 0 until frames) {
            val base = f * HOP_LEN
            for (i in 0 until FFT_LEN) {
                bufRe[i] = pcm[base + i] * hamming[i]
                bufIm[i] = 0f
            }
            fft.transform(bufRe, bufIm, outRe, outIm)
            val off = f * SPEC_BINS
            for (b in 0 until SPEC_BINS) {
                val re = outRe[b]; val im = outIm[b]
                spec[off + b] = re * re + im * im
            }
        }
        return spec to frames
    }

    /* ---------------- KISS FFT（与 wasm 逐位一致） ---------------- */

    private class KissFFT(val n: Int) {
        private val factors = factor(n)
        private val twRe = FloatArray(n)
        private val twIm = FloatArray(n)

        init {
            val s = 2.0 * PI / n
            for (i in 0 until n) {
                val p = -s * i
                twRe[i] = cos(p).toFloat()
                twIm[i] = sin(p).toFloat()
            }
        }

        /** 前向变换：in → out（两者不得别名）。 */
        fun transform(inRe: FloatArray, inIm: FloatArray, outRe: FloatArray, outIm: FloatArray) {
            work(outRe, outIm, 0, inRe, inIm, 0, 1, 1, factors, 0)
        }

        private fun work(
            outRe: FloatArray, outIm: FloatArray, outOff: Int,
            inRe: FloatArray, inIm: FloatArray, inOff: Int,
            fstride: Int, inStride: Int, factors: IntArray, fo: Int
        ) {
            val p = factors[fo]
            val m = factors[fo + 1]
            if (m == 1) {
                var fi = 0
                for (j in 0 until p) {
                    outRe[outOff + j] = inRe[inOff + fi]
                    outIm[outOff + j] = inIm[inOff + fi]
                    fi += fstride * inStride
                }
            } else {
                var fi = 0
                for (j in 0 until p) {
                    work(outRe, outIm, outOff + j * m, inRe, inIm, inOff + fi, fstride * p, inStride, factors, fo + 2)
                    fi += fstride * inStride
                }
            }
            when (p) {
                2 -> bfly2(outRe, outIm, outOff, fstride, m)
                4 -> bfly4(outRe, outIm, outOff, fstride, m)
                else -> error("kissFFT: unsupported radix (size must be power of two)")
            }
        }

        private fun bfly2(outRe: FloatArray, outIm: FloatArray, off: Int, fstride: Int, m: Int) {
            var tw = 0
            for (i in 0 until m) {
                val bRe = outRe[off + i + m]; val bIm = outIm[off + i + m]
                val wRe = twRe[tw]; val wIm = twIm[tw]
                val tRe = bRe * wRe - bIm * wIm
                val tIm = bRe * wIm + bIm * wRe
                tw += fstride
                outRe[off + i + m] = outRe[off + i] - tRe
                outIm[off + i + m] = outIm[off + i] - tIm
                outRe[off + i] += tRe
                outIm[off + i] += tIm
            }
        }

        private fun bfly4(outRe: FloatArray, outIm: FloatArray, off: Int, fstride: Int, m: Int) {
            var tw1 = 0; var tw2 = 0; var tw3 = 0
            val m2 = 2 * m; val m3 = 3 * m
            for (i in 0 until m) {
                val aRe = outRe[off + i]; val aIm = outIm[off + i]
                val b0Re = outRe[off + i + m]; val b0Im = outIm[off + i + m]
                val b1Re = outRe[off + i + m2]; val b1Im = outIm[off + i + m2]
                val b2Re = outRe[off + i + m3]; val b2Im = outIm[off + i + m3]

                val s0Re = b0Re * twRe[tw1] - b0Im * twIm[tw1]
                val s0Im = b0Re * twIm[tw1] + b0Im * twRe[tw1]
                val s1Re = b1Re * twRe[tw2] - b1Im * twIm[tw2]
                val s1Im = b1Re * twIm[tw2] + b1Im * twRe[tw2]
                val s2Re = b2Re * twRe[tw3] - b2Im * twIm[tw3]
                val s2Im = b2Re * twIm[tw3] + b2Im * twRe[tw3]

                val s5Re = aRe - s1Re; val s5Im = aIm - s1Im
                outRe[off + i] = aRe + s1Re; outIm[off + i] = aIm + s1Im
                val s3Re = s0Re + s2Re; val s3Im = s0Im + s2Im
                val s4Re = s0Re - s2Re; val s4Im = s0Im - s2Im
                outRe[off + i + m2] = outRe[off + i] - s3Re
                outIm[off + i + m2] = outIm[off + i] - s3Im
                tw1 += fstride; tw2 += fstride * 2; tw3 += fstride * 3
                outRe[off + i] += s3Re; outIm[off + i] += s3Im
                outRe[off + i + m] = s5Re + s4Im; outIm[off + i + m] = s5Im - s4Re
                outRe[off + i + m3] = s5Re - s4Im; outIm[off + i + m3] = s5Im + s4Re
            }
        }

        private fun factor(n: Int): IntArray {
            val out = ArrayList<Int>()
            var nn = n
            var p = 4
            val floorSqrt = floor(sqrt(n.toDouble())).toInt()
            while (true) {
                while (nn % p != 0) {
                    p = when (p) {
                        4 -> 2
                        2 -> 3
                        else -> p + 2
                    }
                    if (p > floorSqrt) p = nn
                }
                nn /= p
                out.add(p); out.add(nn)
                if (nn <= 1) return out.toIntArray()
            }
        }
    }

    /* ---------------- musl logf（与 wasm 逐位一致） ---------------- */

    private fun logf32(x: Float): Float {
        val ln2Hi = 0.6931381225585938f
        val ln2Lo = 9.05800061445916e-06f
        val lg1 = 0.6666666269302368f
        val lg2 = 0.40000972151756287f
        val lg3 = 0.2849878668785095f
        val lg4 = 0.24279078841209412f

        var ix = x.toBits()
        var k = -127
        var xx = x
        when {
            ix < 0x00800000 || ix < 0 -> {
                if (ix shl 1 == 0) return Float.NEGATIVE_INFINITY
                if (ix < 0) return Float.NaN
                k = -152
                xx = xx * 33554432f
                ix = xx.toBits()
            }
            ix > 0x7f7fffff -> return x
            ix == 0x3f800000 -> return 0f
        }
        ix += 4913933
        val dk = (k + (ix shr 23)).toFloat()
        ix = (ix and 0x007fffff) + 0x3f3504f3
        val f = Float.fromBits(ix) - 1f
        val s = f / (f + 2f)
        val z = s * s
        val w = z * z
        val t1 = w * (w * lg4 + lg2)
        val t2 = z * (w * lg3 + lg1)
        val r = t2 + t1
        val hfsq = f * f * 0.5f
        var inner = s * (hfsq + r)
        inner = dk * ln2Lo + inner
        inner -= hfsq
        inner += f
        return dk * ln2Hi + inner
    }

    /* ---------------- 峰值提取 ---------------- */

    private data class Peak(val bin: Int, val frame: Int, val value: Float)

    private fun extractPeaks(spec: FloatArray, frames: Int): List<Peak> {
        // 转置 25..1023 bin 带为 bin 主序，sqrt(64)→logf→减全局均值
        val mat = FloatArray(BAND_BINS * frames)
        var idx = 0
        for (b in 0 until BAND_BINS) {
            val off = b + FREQ_LO_BIN
            for (f in 0 until frames) {
                val s = sqrt(spec[f * SPEC_BINS + off].toDouble()).toFloat()
                mat[idx++] = logf32(if (s < EPS) EPS else s)
            }
        }
        var sum = 0.0
        for (i in mat.indices) sum += mat[i]
        val mean = (sum / mat.size).toFloat()
        for (i in mat.indices) mat[i] -= mean

        // 3×3 局部最大值（出现峰值后时间帧跳 2）
        val peaks = ArrayList<Peak>()
        for (b in 0 until BAND_BINS) {
            val b0 = maxOf(0, b - 1)
            val b1 = minOf(BAND_BINS, b + 2)
            val row = b * frames
            var f = 0
            while (f < frames) {
                val c = mat[row + f]
                val f0 = maxOf(0, f - 1)
                val f1 = minOf(frames, f + 2)
                var isMax = true
                outer@ for (bb in b0 until b1) {
                    val r = bb * frames
                    for (ff in f0 until f1) {
                        if (mat[r + ff] > c) { isMax = false; break@outer }
                    }
                }
                if (isMax) {
                    peaks.add(Peak(b, f, c))
                    f += 2
                } else {
                    f += 1
                }
            }
        }

        // 干扰过滤：±10 bin / ±5 frame 邻域均值 > 2 或 峰值-均值 > 1；丢弃 <=0
        val filtered = ArrayList<Peak>(peaks.size)
        for (p in peaks) {
            val c = p.value
            if (c <= 0f) continue
            val b0 = maxOf(0, p.bin - FILTER_FREQ)
            val b1 = minOf(BAND_BINS, p.bin + FILTER_FREQ + 1)
            val f0 = maxOf(0, p.frame - FILTER_TIME)
            val f1 = minOf(frames, p.frame + FILTER_TIME + 1)
            var s = 0f
            var count = 0
            for (bb in b0 until b1) {
                val r = bb * frames
                for (ff in f0 until f1) {
                    s += mat[r + ff]; count++
                }
            }
            val m = s / count
            if (m > 2f || c - m > 1f) filtered.add(p)
        }

        // 竞争抑制：±30 bin / ±8 frame 内有严格更大值则丢弃；否则 bin+25
        val survived = ArrayList<Peak>(filtered.size)
        for (p in filtered) {
            val c = p.value
            val b0 = maxOf(0, p.bin - NMS_FREQ_RAD)
            val b1 = minOf(BAND_BINS, p.bin + NMS_FREQ_RAD + 1)
            val f0 = maxOf(0, p.frame - NMS_TIME_RAD)
            val f1 = minOf(frames, p.frame + NMS_TIME_RAD + 1)
            var shadowed = false
            outer2@ for (bb in b0 until b1) {
                val r = bb * frames
                for (ff in f0 until f1) {
                    if (mat[r + ff] > c) { shadowed = true; break@outer2 }
                }
            }
            if (!shadowed) survived.add(Peak(p.bin + FREQ_LO_BIN, p.frame, c))
        }

        return survived.sortedWith(compareBy({ it.frame }, { it.bin }))
    }

    /* ---------------- 序列化 + 加密 ---------------- */

    private fun fingerprintRawSamples(pcm: FloatArray): ByteArray {
        val (spec, frames) = spectrogram(pcm)
        val peaks = extractPeaks(spec, frames)
        val plain = buildPlaintext(peaks, pcm.size.toFloat() / FINGERPRINT_RATE)
        return encryptFingerprint(plain)
    }

    private fun buildPlaintext(peaks: List<Peak>, duration: Float): ByteArray {
        val out = ByteArrayOutputStream(128 + peaks.size * 12)
        val ver = VER_STR.toByteArray(Charsets.US_ASCII)
        out.writeU32(ver.size.toLong())
        out.write(ver)
        out.writeU32(0)
        out.writeF32(0f)
        out.writeF32(duration)
        out.write("FPVER".toByteArray(Charsets.US_ASCII))
        out.writeU32(ver.size.toLong())
        out.write(ver)
        out.write("Peak".toByteArray(Charsets.US_ASCII))
        out.writeU32(peaks.size.toLong())
        for (p in peaks) {
            out.writeU32(p.bin.toLong())
            out.writeU32(p.frame.toLong())
            out.writeF32(p.value)
        }
        return out.toByteArray()
    }

    private fun ByteArrayOutputStream.writeU32(v: Long) {
        write((v and 0xFF).toInt())
        write(((v shr 8) and 0xFF).toInt())
        write(((v shr 16) and 0xFF).toInt())
        write(((v shr 24) and 0xFF).toInt())
    }

    private fun ByteArrayOutputStream.writeF32(v: Float) {
        writeU32(v.toBits().toLong() and 0xFFFFFFFFL)
    }

    /** zlib(level6) → PKCS#7 → AES-128-ECB(key="4B97221F27F02907") */
    private fun encryptFingerprint(plain: ByteArray): ByteArray {
        val deflater = Deflater(6)
        deflater.setInput(plain)
        deflater.finish()
        val compressed = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (!deflater.finished()) {
            val c = deflater.deflate(buf)
            compressed.write(buf, 0, c)
        }
        deflater.end()

        val data = compressed.toByteArray()
        val pad = 16 - data.size % 16
        val padded = ByteArray(data.size + pad)
        data.copyInto(padded)
        for (i in data.size until padded.size) padded[i] = pad.toByte()

        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(AES_KEY.toByteArray(Charsets.US_ASCII), "AES"))
        return cipher.doFinal(padded)
    }
}
