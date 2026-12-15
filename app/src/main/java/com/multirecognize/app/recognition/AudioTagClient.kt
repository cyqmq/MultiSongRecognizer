package com.multirecognize.app.recognition

import com.multirecognize.app.data.PlatformLink
import com.multirecognize.app.data.RecognitionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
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
 * AudioTag.info 听歌识曲客户端。
 *
 * 免费额度：每月 3 小时音频（约 1000 首识别），无需信用卡，超出才付费。
 * 接口：https://audiotag.info/api
 * 流程：上传音频(action=identify) → 返回识别任务 token → 轮询(action=get_result)
 *       → 返回歌名 / 歌手 / 专辑 / 年份，再据此生成各平台搜索链接。
 */
object AudioTagClient {

    private const val ENDPOINT = "https://audiotag.info/api"
    private const val MAX_POLLS = 20

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    /**
     * 识别一段录音，返回多平台结果。
     */
    suspend fun recognize(apiKey: String, audioFile: File): RecognitionResult =
        withContext(Dispatchers.IO) {
            // 1. 上传音频，拿到识别任务 token
            val identifyBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("action", "identify")
                .addFormDataPart("apikey", apiKey)
                .addFormDataPart(
                    "file",
                    audioFile.name,
                    audioFile.asRequestBody("audio/mp4".toMediaType())
                )
                .build()

            val identifyReq = Request.Builder()
                .url(ENDPOINT)
                .post(identifyBody)
                .build()

            val identifyJson = client.newCall(identifyReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw RecognitionException("服务器返回错误 (${resp.code})")
                }
                JSONObject(resp.body?.string() ?: throw RecognitionException("服务器无响应"))
            }
            if (!identifyJson.optBoolean("success", false)) {
                throw RecognitionException(identifyJson.optString("error", "识别请求失败"))
            }
            val token = identifyJson.optString("token")
            if (token.isBlank()) throw RecognitionException("未返回识别任务 token")

            // 2. 轮询识别结果（AudioTag 是异步任务）
            var found: JSONObject? = null
            for (i in 0 until MAX_POLLS) {
                delay(1000)
                val pollBody = FormBody.Builder()
                    .add("action", "get_result")
                    .add("apikey", apiKey)
                    .add("token", token)
                    .build()
                val pollReq = Request.Builder()
                    .url(ENDPOINT)
                    .post(pollBody)
                    .build()
                val pollJson = client.newCall(pollReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw RecognitionException("服务器返回错误 (${resp.code})")
                    }
                    JSONObject(resp.body?.string() ?: throw RecognitionException("服务器无响应"))
                }
                if (!pollJson.optBoolean("success", false)) {
                    throw RecognitionException(pollJson.optString("error", "获取结果失败"))
                }
                when (pollJson.optString("result")) {
                    "found" -> { found = pollJson; break }
                    "not found" -> throw RecognitionException("未能识别出歌曲，请再试一次")
                    else -> { /* 仍在识别中，继续轮询 */ }
                }
            }
            found ?: throw RecognitionException("识别超时，请重试")
            parse(found)
        }

    private fun parse(json: JSONObject): RecognitionResult {
        // data[0].tracks[0] = [track_name, artist_name, album_name, album_year]
        val data = json.optJSONArray("data")
        val first = data?.optJSONObject(0)
            ?: throw RecognitionException("未能识别出歌曲，请再试一次")
        val tracks = first.optJSONArray("tracks")
        val track = tracks?.optJSONArray(0)
            ?: throw RecognitionException("未能识别出歌曲，请再试一次")
        val title = track.optString(0)
        if (title.isBlank()) throw RecognitionException("未能识别出歌曲，请再试一次")
        val artist = track.optString(1)
        val album = track.optString(2).takeIf { it.isNotBlank() }

        // AudioTag 不返回平台直链，统一用各平台搜索链接，保证"全网一键跳转"
        val query = URLEncoder.encode("$title $artist".trim(), "UTF-8")
        val platforms = listOf(
            PlatformLink("Spotify", "https://open.spotify.com/search/$query", 0xFF1DB954),
            PlatformLink("Apple Music", "https://music.apple.com/search?term=$query", 0xFFFA243C),
            PlatformLink("Deezer", "https://www.deezer.com/search/$query", 0xFFA238FF),
            PlatformLink("YouTube", "https://www.youtube.com/results?search_query=$query", 0xFFFF0000),
            PlatformLink("YouTube Music", "https://music.youtube.com/search?q=$query", 0xFFFF0000),
            PlatformLink("网易云音乐", "https://music.163.com/#/search/m/?s=$query&type=1", 0xFFC20C0C),
            PlatformLink("QQ音乐", "https://y.qq.com/n/ryqq/search?w=$query&t=song", 0xFF31C27C),
            PlatformLink("酷狗音乐", "https://www.kugou.com/yy/html/search.html#searchType=song&searchKeyWord=$query", 0xFF2B67C8),
            PlatformLink("哔哩哔哩", "https://search.bilibili.com/all?keyword=$query", 0xFFFB7299),
        )
        return RecognitionResult(title, artist, album, null, platforms)
    }
}

class RecognitionException(message: String) : Exception(message)
