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
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * AudD.info 听歌识曲客户端（需 API Token，dashboard.audd.io 免费注册）。
 *
 * 接口：POST https://api.audd.io/（multipart: api_token + file）
 * 新账号前 300 次识别免费，无需信用卡。
 * 响应：{status:"success", result:{title, artist, album, song_link,...}}；
 *       result:null 表示未命中；status:"error" 表示请求出错（HTTP 仍为 200）。
 */
object AuddClient {

    private const val ENDPOINT = "https://api.audd.io/"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    /** 识别一段录音（m4a），返回多平台结果。 */
    suspend fun recognize(apiToken: String, audioFile: File): RecognitionResult =
        withContext(Dispatchers.IO) {
            if (apiToken.isBlank()) throw RecognitionException("请先配置 AudD API Token")

            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("api_token", apiToken)
                .addFormDataPart("return", "apple_music,spotify,deezer")
                .addFormDataPart("file", audioFile.name, audioFile.asRequestBody("audio/mp4".toMediaType()))
                .build()

            val request = Request.Builder()
                .url(ENDPOINT)
                .post(body)
                .build()

            client.newCall(request).execute().use { resp ->
                val text = resp.body?.string() ?: throw RecognitionException("AudD 服务器无响应")
                parse(text)
            }
        }

    private fun parse(jsonText: String): RecognitionResult {
        val root = JSONObject(jsonText)
        when (root.optString("status")) {
            "error" -> {
                val msg = root.optJSONObject("error")?.optString("error_message", "")
                throw RecognitionException(msg?.takeIf { it.isNotBlank() } ?: "AudD 识别失败")
            }
            "success" -> { }
            else -> throw RecognitionException("AudD 响应异常")
        }
        val result = root.optJSONObject("result")
            ?: throw RecognitionException("未能识别出歌曲，请再试一次")

        val title = result.optString("title", "").trim()
        val artist = result.optString("artist", "").trim()
        if (title.isBlank()) throw RecognitionException("未能识别出歌曲，请再试一次")
        val album = result.optString("album", "").takeIf { it.isNotBlank() }
        val songLink = result.optString("song_link", "").takeIf { it.isNotBlank() }

        // 各平台搜索链接（MultiRecognizer 会统一升级为真实直链）
        val query = URLEncoder.encode("$title $artist".trim(), "UTF-8")
        val platforms = mutableListOf<PlatformLink>()
        if (songLink != null) platforms += PlatformLink("AudD", songLink, 0xFF7C3AED)
        platforms += PlatformLink("Spotify", "https://open.spotify.com/search/$query", 0xFF1DB954)
        platforms += PlatformLink("Apple Music", "https://music.apple.com/search?term=$query", 0xFFFA243C)
        platforms += PlatformLink("Deezer", "https://www.deezer.com/search/$query", 0xFFA238FF)
        platforms += PlatformLink("YouTube", "https://www.youtube.com/results?search_query=$query", 0xFFFF0000)
        platforms += PlatformLink("YouTube Music", "https://music.youtube.com/search?q=$query", 0xFFFF0000)
        platforms += PlatformLink("网易云音乐", "https://music.163.com/#/search/m/?s=$query&type=1", 0xFFC20C0C)
        platforms += PlatformLink("QQ音乐", "https://y.qq.com/n/ryqq/search?w=$query&t=song", 0xFF31C27C)
        platforms += PlatformLink("酷狗音乐", "https://www.kugou.com/yy/html/search.html#searchType=song&searchKeyWord=$query", 0xFF2B67C8)
        platforms += PlatformLink("哔哩哔哩", "https://search.bilibili.com/all?keyword=$query", 0xFFFB7299)

        return RecognitionResult(title, artist, album, songLink, platforms)
    }
}
