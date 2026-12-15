package com.multirecognize.app.recognition

import com.multirecognize.app.data.PlatformLink
import com.multirecognize.app.data.RecognitionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * AudD 听歌识曲客户端。
 *
 * 上传一段录音，返回歌曲信息以及 Spotify / Apple Music / Deezer / YouTube 等
 * 多平台链接，并补充国内平台（网易云、QQ、酷狗、B站）的搜索链接。
 */
object AuddClient {

    private const val ENDPOINT = "https://api.audd.io/"
    private const val RETURN_FIELDS = "spotify,apple_music,deezer,youtube,song_link"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .writeTimeout(40, TimeUnit.SECONDS)
        .build()

    /**
     * 识别一段录音，返回多平台结果。
     */
    suspend fun recognize(apiToken: String, audioFile: File): RecognitionResult =
        withContext(Dispatchers.IO) {
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("api_token", apiToken)
                .addFormDataPart("return", RETURN_FIELDS)
                .addFormDataPart(
                    "file",
                    audioFile.name,
                    audioFile.asRequestBody("audio/mp4".toMediaType())
                )
                .build()

            val request = Request.Builder()
                .url(ENDPOINT)
                .post(body)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw RecognitionException("服务器返回错误 (${response.code})")
                }
                val text = response.body?.string()
                    ?: throw RecognitionException("服务器无响应")
                parse(text)
            }
        }

    private fun parse(jsonText: String): RecognitionResult {
        val root = JSONObject(jsonText)
        val status = root.optString("status")
        if (status != "success") {
            val error = root.optJSONObject("error")
            val msg = error?.optString("error_message") ?: "识别失败"
            throw RecognitionException(msg)
        }

        val result = root.optJSONObject("result")
        if (result == null || result.isNull("title")) {
            throw RecognitionException("未能识别出歌曲，请再试一次")
        }

        val title = result.optString("title")
        val artist = result.optString("artist", "")
        val album = result.optString("album").takeIf { it.isNotBlank() }
        val songLink = result.optString("song_link").takeIf { it.isNotBlank() }

        val platforms = mutableListOf<PlatformLink>()

        // AudD 直接返回的海外平台链接
        extractLink(result.opt("spotify"), "url")?.let {
            platforms += PlatformLink("Spotify", it, 0xFF1DB954)
        }
        extractLink(result.opt("apple_music"), "url")?.let {
            platforms += PlatformLink("Apple Music", it, 0xFFFA243C)
        }
        extractLink(result.opt("deezer"), "link")?.let {
            platforms += PlatformLink("Deezer", it, 0xFFA238FF)
        }
        extractLink(result.opt("youtube"), "url")?.let {
            platforms += PlatformLink("YouTube", it, 0xFFFF0000)
        }

        // 兜底：各平台搜索链接，保证每个平台都能跳转
        val query = URLEncoder.encode("$title $artist".trim(), "UTF-8")
        platforms += PlatformLink("YouTube Music", "https://music.youtube.com/search?q=$query", 0xFFFF0000)
        platforms += PlatformLink("网易云音乐", "https://music.163.com/#/search/m/?s=$query&type=1", 0xFFC20C0C)
        platforms += PlatformLink("QQ音乐", "https://y.qq.com/n/ryqq/search?w=$query&t=song", 0xFF31C27C)
        platforms += PlatformLink("酷狗音乐", "https://www.kugou.com/yy/html/search.html#searchType=song&searchKeyWord=$query", 0xFF2B67C8)
        platforms += PlatformLink("哔哩哔哩", "https://search.bilibili.com/all?keyword=$query", 0xFFFB7299)

        return RecognitionResult(title, artist, album, songLink, platforms)
    }

    /**
     * 兼容 AudD 返回的平台字段：可能是对象或数组，从各种可能的字段名中提取 URL。
     */
    private fun extractLink(value: Any?, vararg urlFields: String): String? {
        fun fromObj(o: JSONObject): String? {
            for (field in urlFields) {
                val v = o.optString(field)
                if (v.isNotBlank()) return v
            }
            // 兼容嵌套结构
            for (key in listOf("data", "track", "album", "item")) {
                val nested = o.optJSONObject(key) ?: continue
                fromObj(nested)?.let { return it }
            }
            return null
        }

        return when (value) {
            null -> null
            is JSONObject -> fromObj(value)
            is JSONArray -> {
                for (i in 0 until value.length()) {
                    val o = value.optJSONObject(i) ?: continue
                    fromObj(o)?.let { return it }
                }
                null
            }
            else -> value.toString()
        }
    }
}

class RecognitionException(message: String) : Exception(message)
