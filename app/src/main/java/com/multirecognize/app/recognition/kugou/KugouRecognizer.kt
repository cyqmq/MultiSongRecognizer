package com.multirecognize.app.recognition.kugou

import com.multirecognize.app.data.PlatformLink
import com.multirecognize.app.data.RecognitionResult
import com.multirecognize.app.recognition.AudioUtil
import com.multirecognize.app.recognition.RecognitionException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.math.BigInteger
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * 酷狗音乐听歌识曲客户端（逆向接口，免注册）。
 *
 * 协议逆向自 KuGouMusicApi / MoeKoeMusic（MIT），参考实现见
 * mytv-android/myMusic 的 KugouProvider.matchAudio（协议参考，个人学习使用）。
 *
 * 接口：POST https://gateway.kugou.com/fingerprint.service/v1/music_trackid_mulit
 * body：8kHz 单声道 16bit 小端 PCM（实测 16kHz 不匹配，必须 8kHz）
 * 签名：md5(KUGOU_LITE_SIGN + 排序后的 k=v 串 + PCM 原始字节 + KUGOU_LITE_SIGN)，小写 hex
 *
 * 免登录、匿名可用；返回 data 数组（未命中时为空对象）。
 */
object KugouRecognizer {

    private const val MATCH_API = "https://gateway.kugou.com/fingerprint.service/v1/music_trackid_mulit"
    private const val LITE_SIGN = "LnT6xpN3khm36zse0QzvmgTZ3waWdRSA"
    private const val APP_ID = "3116"
    private const val CLIENT_VER = "11440"
    private const val USER_AGENT = "KuGou/11490 (Android)"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    /** 识别一段录音（m4a），返回酷狗命中的多平台结果。 */
    suspend fun recognize(audioFile: File): RecognitionResult =
        withContext(Dispatchers.IO) {
            val (pcm, sampleRate) = AudioUtil.decodeM4a(audioFile)
            val body = AudioUtil.toPcm8k16Bit(pcm, sampleRate, maxSeconds = 20.0)
            if (body.isEmpty()) throw RecognitionException("录音解码失败")

            val dfid = randomDfid()
            val mid = randomMid()
            val clienttime = (System.currentTimeMillis() / 1000).toString()

            val params = linkedMapOf(
                "fpid" to System.currentTimeMillis().toString(),
                "area_code" to "1",
                "include_unpublish" to "1",
                "useid" to "0",
                "multi_result" to "1",
                "dfid" to dfid,
                "mid" to mid,
                "uuid" to "-",
                "appid" to APP_ID,
                "clientver" to CLIENT_VER,
                "clienttime" to clienttime,
            )
            val signature = matchSignature(params, body)
            val url = MATCH_API + "?" + query(params + ("signature" to signature))

            val request = Request.Builder()
                .url(url)
                .header("dfid", dfid)
                .header("clienttime", clienttime)
                .header("mid", mid)
                .header("kg-rc", "1")
                .header("kg-thash", "5d816a0")
                .header("kg-rec", "1")
                .header("kg-rf", "B9EDA08A64250DEFFBCADDEE00F8F25F")
                .header("user-agent", USER_AGENT)
                .post(body.toRequestBody("application/octet-stream".toMediaType()))
                .build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw RecognitionException("酷狗服务器返回错误 (${resp.code})")
                val text = resp.body?.string() ?: throw RecognitionException("酷狗服务器无响应")
                parse(text)
            }
        }

    /* ---------------- 响应解析 ---------------- */

    private fun parse(jsonText: String): RecognitionResult {
        val root = JSONObject(jsonText)
        val data = root.optJSONArray("data")
        if (data == null || data.length() == 0) {
            throw RecognitionException("未能识别出歌曲，请再试一次")
        }
        val item = data.optJSONObject(0)
            ?: throw RecognitionException("未能识别出歌曲，请再试一次")

        val title = item.optString("songname", "").trim()
        if (title.isBlank()) throw RecognitionException("未能识别出歌曲，请再试一次")
        val artist = item.optString("singername", "").trim()

        // 专辑：album 是数组，取第一个的 albumname
        val album = (item.optJSONArray("album")?.optJSONObject(0)
            ?.optString("albumname", "") ?: "").takeIf { it.isNotBlank() }

        // 歌曲 hash：128/320/flac/high 取第一个非空
        val hash = firstNonBlank(
            item.optString("hash_128", ""),
            item.optString("hash_320", ""),
            item.optString("hash_flac", ""),
            item.optString("hash_high", ""),
        )
        if (hash.isBlank()) throw RecognitionException("未能识别出歌曲，请再试一次")

        val kugouLink = "https://www.kugou.com/song/#hash=$hash"

        // 其余平台用搜索链接（MultiRecognizer 会再统一升级为直链）
        val query = URLEncoder.encode("$title $artist".trim(), "UTF-8")
        val platforms = listOf(
            PlatformLink("酷狗音乐", kugouLink, 0xFF2B67C8),
            PlatformLink("网易云音乐", "https://music.163.com/#/search/m/?s=$query&type=1", 0xFFC20C0C),
            PlatformLink("QQ音乐", "https://y.qq.com/n/ryqq/search?w=$query&t=song", 0xFF31C27C),
            PlatformLink("Spotify", "https://open.spotify.com/search/$query", 0xFF1DB954),
            PlatformLink("Apple Music", "https://music.apple.com/search?term=$query", 0xFFFA243C),
            PlatformLink("Deezer", "https://www.deezer.com/search/$query", 0xFFA238FF),
            PlatformLink("YouTube", "https://www.youtube.com/results?search_query=$query", 0xFFFF0000),
            PlatformLink("YouTube Music", "https://music.youtube.com/search?q=$query", 0xFFFF0000),
            PlatformLink("哔哩哔哩", "https://search.bilibili.com/all?keyword=$query", 0xFFFB7299),
        )
        return RecognitionResult(title, artist, album, kugouLink, platforms)
    }

    /* ---------------- 签名 / 参数 ---------------- */

    /** md5(LITE_SIGN + 排序后的 k=v 串(UTF-8) + PCM 原始字节 + LITE_SIGN)，小写 hex。 */
    private fun matchSignature(params: Map<String, String>, pcm: ByteArray): String {
        val salt = LITE_SIGN.toByteArray(Charsets.UTF_8)
        val sorted = params.keys.sorted().joinToString("") { "$it=${params[it]}" }
            .toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("MD5")
        digest.update(salt)
        digest.update(sorted)
        digest.update(pcm)
        digest.update(salt)
        return digest.digest().toHexLower()
    }

    /** 参数按 key 排序 + URL 编码拼接。 */
    private fun query(params: Map<String, String>): String =
        params.entries.sortedBy { it.key }.joinToString("&") { (k, v) ->
            URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8")
        }

    private fun randomDfid(): String =
        md5Hex(System.nanoTime().toString()).uppercase().take(24)

    /** mid = 随机 GUID 的 MD5 当无符号大整数（与酷狗客户端签名一致）。 */
    private fun randomMid(): String {
        val guid = UUID.randomUUID().toString().replace("-", "")
        return BigInteger(1, md5Bytes(guid)).toString()
    }

    private fun firstNonBlank(vararg values: String): String =
        values.firstOrNull { it.isNotBlank() } ?: ""

    private fun md5Hex(value: String): String = md5Bytes(value).toHexLower()

    private fun md5Bytes(value: String): ByteArray =
        MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))

    private fun ByteArray.toHexLower(): String {
        val sb = StringBuilder(size * 2)
        for (b in this) sb.append("%02x".format(b.toInt() and 0xFF))
        return sb.toString()
    }
}
