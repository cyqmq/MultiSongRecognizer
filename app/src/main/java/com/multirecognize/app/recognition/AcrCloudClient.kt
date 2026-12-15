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
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * ACRCloud 听歌识曲客户端（需 Access Key + Access Secret + Host，免费注册试用）。
 *
 * 接口：POST https://<host>/v1/identify（multipart/form-data）
 * 字段：sample(音频文件) / access_key / sample_bytes / timestamp / signature /
 *       data_type=audio / signature_version=1
 * 签名：base64(HMAC-SHA1("POST\n/v1/identify\n<access_key>\naudio\n1\n<timestamp>", access_secret))
 * 响应：{status:{code:0,msg}, metadata:{music:[{title, artists:[{name}], album:{name}}]}}
 *       code=1001 表示未命中。
 */
object AcrCloudClient {

    private const val PATH = "/v1/identify"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    /** 识别一段录音（m4a），返回多平台结果。 */
    suspend fun recognize(
        host: String,
        accessKey: String,
        accessSecret: String,
        audioFile: File,
    ): RecognitionResult = withContext(Dispatchers.IO) {
        if (accessKey.isBlank() || accessSecret.isBlank()) {
            throw RecognitionException("请先配置 ACRCloud Access Key / Secret")
        }
        val cleanHost = host.trim().removePrefix("https://").removePrefix("http://").removeSuffix("/")
        if (cleanHost.isBlank()) throw RecognitionException("请先配置 ACRCloud Host")

        val timestamp = (System.currentTimeMillis() / 1000).toString()
        val toSign = "POST\n$PATH\n$accessKey\naudio\n1\n$timestamp"
        val signature = sign(toSign, accessSecret)

        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("access_key", accessKey)
            .addFormDataPart("sample_bytes", audioFile.length().toString())
            .addFormDataPart("timestamp", timestamp)
            .addFormDataPart("signature", signature)
            .addFormDataPart("data_type", "audio")
            .addFormDataPart("signature_version", "1")
            .addFormDataPart("sample", audioFile.name, audioFile.asRequestBody("audio/mp4".toMediaType()))
            .build()

        val request = Request.Builder()
            .url("https://$cleanHost$PATH")
            .post(body)
            .build()

        client.newCall(request).execute().use { resp ->
            val text = resp.body?.string() ?: throw RecognitionException("ACRCloud 服务器无响应")
            parse(text)
        }
    }

    private fun sign(stringToSign: String, accessSecret: String): String {
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(accessSecret.toByteArray(Charsets.UTF_8), "HmacSHA1"))
        return Base64.getEncoder().encodeToString(mac.doFinal(stringToSign.toByteArray(Charsets.UTF_8)))
    }

    private fun parse(jsonText: String): RecognitionResult {
        val root = JSONObject(jsonText)
        val status = root.optJSONObject("status")
        val code = status?.optInt("code", -1) ?: -1
        if (code == 1001) throw RecognitionException("未能识别出歌曲，请再试一次")
        if (code != 0) {
            val msg = status?.optString("msg", "")?.takeIf { it.isNotBlank() } ?: "ACRCloud 识别失败 (code=$code)"
            throw RecognitionException(msg)
        }

        val music = root.optJSONObject("metadata")
            ?.optJSONArray("music")
            ?.optJSONObject(0)
            ?: throw RecognitionException("未能识别出歌曲，请再试一次")

        val title = music.optString("title", "").trim()
        if (title.isBlank()) throw RecognitionException("未能识别出歌曲，请再试一次")

        val artists = music.optJSONArray("artists")
        val artist = if (artists != null) {
            (0 until artists.length()).joinToString("/") { i ->
                artists.optJSONObject(i)?.optString("name", "") ?: ""
            }
        } else ""
        val album = music.optJSONObject("album")?.optString("name", "")?.takeIf { it.isNotBlank() }

        // 各平台搜索链接（MultiRecognizer 会统一升级为真实直链）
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
