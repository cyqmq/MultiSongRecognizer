package com.multirecognize.app.recognition

import com.multirecognize.app.data.PlatformLink
import com.multirecognize.app.data.RecognitionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Shazam 听歌识曲客户端（免注册、免费、全球覆盖）。
 *
 * 参考 shazamio/ShazamIO（MIT）：
 *  - 端点：POST https://amp.shazam.com/discovery/v5/{language}/{country}/{device}/-/tag/{u1}/{u2}
 *  - 请求体：{timezone, signature:{uri:"data:audio/vnd.shazam.sig;base64,...", samplems}, timestamp, context:{}, geolocation:{}}
 *  - 响应：{track:{key,title,subtitle,sections}, matches:[...]}；无匹配时 track 为 null。
 *  - 429 = 限流；>=15s 窗口返回无匹配。
 */
object ShazamClient {

    private const val ENDPOINT =
        "https://amp.shazam.com/discovery/v5/%s/%s/%s/-/tag/%s/%s?sync=true&webv3=true" +
            "&sampling=true&connected=&shazamapiversion=v3&sharehub=true" +
            "&hubv5minorversion=v5.1&hidelb=true&video=v3"
    private const val LANGUAGE = "en-US"
    private const val COUNTRY = "GB"
    private const val DEVICE = "iphone"
    private const val TIMEZONE = "Europe/Paris"
    private const val JSON_MEDIA = "application/json; charset=utf-8"

    private val USER_AGENTS = listOf(
        "Dalvik/2.1.0 (Linux; U; Android 5.0.2; VS980 4G Build/LRX22G)",
        "Dalvik/2.1.0 (Linux; U; Android 5.1.1; SM-N910G Build/LMY47X)",
        "Dalvik/2.1.0 (Linux; U; Android 6.0.1; SM-G920F Build/MMB29K)",
        "Dalvik/1.6.0 (Linux; U; Android 4.4.2; SM-G7102 Build/KOT49H)",
        "Dalvik/2.1.0 (Linux; U; Android 5.0; SM-N9005 Build/LRX21V)",
        "Dalvik/2.1.0 (Linux; U; Android 6.0.1; SM-G928F Build/MMB29K)",
        "Dalvik/1.6.0 (Linux; U; Android 4.4.4; SM-J110F Build/KTU84P)",
        "Dalvik/2.1.0 (Linux; U; Android 5.1.1; SM-J500FN Build/LMY48B)",
        "Dalvik/2.1.0 (Linux; U; Android 5.0; Fire Pro Build/LRX21M)",
        "Dalvik/2.1.0 (Linux; U; Android 6.0.1; D6603 Build/23.5.A.0.570)",
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    /** 识别一段录音（m4a），返回多平台结果。 */
    suspend fun recognize(audioFile: File): RecognitionResult = withContext(Dispatchers.IO) {
        // 解码 → 16kHz 单声道 16-bit PCM → 签名
        val (pcm, sampleRate) = AudioUtil.decodeM4a(audioFile)
        val shorts = AudioUtil.toPcm16kShorts(pcm, sampleRate)
        if (shorts.size < ShazamFingerprint.MIN_SAMPLES) {
            throw RecognitionException("录音太短，无法生成 Shazam 签名")
        }
        val fingerprint = ShazamFingerprint.fingerprint(shorts)
        val uri = fingerprint.toDataUri()

        val body = JSONObject()
        body.put("timezone", TIMEZONE)
        body.put("signature", JSONObject().put("uri", uri).put("samplems", fingerprint.durationMs))
        body.put("timestamp", System.currentTimeMillis())
        body.put("context", JSONObject())
        body.put("geolocation", JSONObject())

        val url = ENDPOINT.format(LANGUAGE, COUNTRY, DEVICE, uuid(), uuid())
        val request = Request.Builder()
            .url(url)
            .header("X-Shazam-Platform", "IPHONE")
            .header("X-Shazam-AppVersion", "14.1.0")
            .header("Accept", "*/*")
            .header("Accept-Language", LANGUAGE)
            .header("Accept-Encoding", "gzip, deflate")
            .header("User-Agent", USER_AGENTS.random())
            .post(body.toString().toRequestBody(JSON_MEDIA.toMediaType()))
            .build()

        client.newCall(request).execute().use { resp ->
            if (resp.code == 429) {
                throw RecognitionException("Shazam 请求过于频繁，请稍后再试")
            }
            val text = resp.body?.string() ?: throw RecognitionException("Shazam 服务器无响应")
            parse(text)
        }
    }

    private fun uuid(): String = UUID.randomUUID().toString().uppercase()

    private fun parse(jsonText: String): RecognitionResult {
        var root = JSONObject(jsonText)
        // 端点可能返回数组（取第一个），也可能返回对象
        if (jsonText.trimStart().startsWith("[")) {
            val arr = JSONArray(jsonText)
            if (arr.length() == 0) throw RecognitionException("未能识别出歌曲，请再试一次")
            root = arr.getJSONObject(0)
        }

        val track = root.optJSONObject("track")
            ?: throw RecognitionException("未能识别出歌曲，请再试一次")
        val title = track.optString("title", "").trim()
        if (title.isBlank()) throw RecognitionException("未能识别出歌曲，请再试一次")

        val artist = track.optString("subtitle", "").trim()
        val album = extractAlbum(track)
        val key = track.optInt("key", 0)
        val songLink = if (key != 0) "https://www.shazam.com/track/$key" else null

        // 平台链接由 MultiRecognizer.resolveLinks() 统一替换为 15 平台直链/搜索链
        val platforms = mutableListOf<PlatformLink>()
        if (songLink != null) platforms += PlatformLink("Shazam", songLink, 0xFF0088FF)
        return RecognitionResult(title, artist, album, songLink, platforms)
    }

    private fun extractAlbum(track: JSONObject): String? {
        val sections = track.optJSONArray("sections") ?: return null
        for (i in 0 until sections.length()) {
            val sec = sections.optJSONObject(i) ?: continue
            if (sec.optString("type") != "SONG") continue
            val metadata = sec.optJSONArray("metadata") ?: continue
            for (j in 0 until metadata.length()) {
                val m = metadata.optJSONObject(j) ?: continue
                if (m.optString("title") == "Album") {
                    return m.optString("text").takeIf { it.isNotBlank() }
                }
            }
        }
        return null
    }
}
