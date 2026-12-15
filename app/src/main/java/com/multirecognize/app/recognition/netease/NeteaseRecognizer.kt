package com.multirecognize.app.recognition.netease

import com.multirecognize.app.data.PlatformLink
import com.multirecognize.app.data.RecognitionResult
import com.multirecognize.app.recognition.AudioUtil
import com.multirecognize.app.recognition.RecognitionException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * 网易云听歌识曲客户端（逆向接口，免注册）。
 *
 * 接口：POST https://interface.music.163.com/api/music/audio/match（明文 form）
 * 参数：sessionId / algorithmCode=shazam_v2 / duration / rawdata(指纹) / times=2 / decrypt=1
 *
 * 流程：m4a 录音 → MediaCodec 解码成单声道 PCM → NeteaseFingerprint 生成指纹
 * → 请求接口 → 返回网易云真实歌曲 id / 名称 / 歌手 / 专辑。
 *
 * 说明：网易云曲库覆盖大量华语 / 平台独占 / 改版内容，可兜底 AudioTag 识别不到的歌。
 */
object NeteaseRecognizer {

    private const val MATCH_URL = "https://interface.music.163.com/api/music/audio/match"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    /** 识别一段录音（m4a），返回网易云命中的多平台结果。 */
    suspend fun recognize(audioFile: File): RecognitionResult =
        withContext(Dispatchers.IO) {
            val (pcm, sampleRate) = AudioUtil.decodeM4a(audioFile)
            val fp = NeteaseFingerprint.fingerprintAdaptive(pcm, sampleRate, 0.0, 0.0)

            val body = FormBody.Builder()
                .add("sessionId", UUID.randomUUID().toString())
                .add("algorithmCode", "shazam_v2")
                .add("duration", fp.duration.toString())
                .add("rawdata", fp.rawdata)
                .add("times", "2")
                .add("decrypt", "1")
                .build()

            val request = Request.Builder()
                .url(MATCH_URL)
                .header("accept", "*/*")
                .header("accept-language", "zh-CN,zh-TW;q=0.9,zh;q=0.8")
                .header("referer", "https://music.163.com/")
                .header("user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                .post(body)
                .build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw RecognitionException("网易云服务器返回错误 (${resp.code})")
                }
                val text = resp.body?.string()
                    ?: throw RecognitionException("网易云服务器无响应")
                parse(text)
            }
        }

    /* ---------------- 响应解析 ---------------- */

    private fun parse(jsonText: String): RecognitionResult {
        val root = JSONObject(jsonText)
        val code = root.optInt("code", -1)
        if (code != 200) throw RecognitionException("网易云识别失败 (code=$code)")

        val data = root.optJSONObject("data")
            ?: throw RecognitionException("未能识别出歌曲，请再试一次")
        val result = data.optJSONArray("result")
        if (result == null || result.length() == 0) {
            throw RecognitionException("未能识别出歌曲，请再试一次")
        }
        val song = result.optJSONObject(0)?.optJSONObject("song")
            ?: throw RecognitionException("未能识别出歌曲，请再试一次")

        val title = song.optString("name")
        if (title.isBlank()) throw RecognitionException("未能识别出歌曲，请再试一次")

        // 歌手：兼容 artists / ar 两种字段
        val artists = song.optJSONArray("artists") ?: song.optJSONArray("ar")
        val artist = if (artists != null) {
            (0 until artists.length()).joinToString("/") { i ->
                artists.optJSONObject(i)?.optString("name") ?: ""
            }
        } else ""

        // 专辑：兼容 album / al
        val albumObj = song.optJSONObject("album") ?: song.optJSONObject("al")
        val album = albumObj?.optString("name")?.takeIf { it.isNotBlank() }

        val songId = song.optLong("id", -1L)
        val neteaseLink = if (songId > 0) "https://music.163.com/#/song?id=$songId" else null

        // 各平台链接：网易云用真实直链（若有），其余用搜索兜底
        val query = java.net.URLEncoder.encode("$title $artist".trim(), "UTF-8")
        val platforms = mutableListOf<PlatformLink>()
        if (neteaseLink != null) {
            platforms += PlatformLink("网易云音乐", neteaseLink, 0xFFC20C0C)
        } else {
            platforms += PlatformLink("网易云音乐", "https://music.163.com/#/search/m/?s=$query&type=1", 0xFFC20C0C)
        }
        platforms += PlatformLink("Spotify", "https://open.spotify.com/search/$query", 0xFF1DB954)
        platforms += PlatformLink("Apple Music", "https://music.apple.com/search?term=$query", 0xFFFA243C)
        platforms += PlatformLink("Deezer", "https://www.deezer.com/search/$query", 0xFFA238FF)
        platforms += PlatformLink("YouTube", "https://www.youtube.com/results?search_query=$query", 0xFFFF0000)
        platforms += PlatformLink("YouTube Music", "https://music.youtube.com/search?q=$query", 0xFFFF0000)
        platforms += PlatformLink("QQ音乐", "https://y.qq.com/n/ryqq/search?w=$query&t=song", 0xFF31C27C)
        platforms += PlatformLink("酷狗音乐", "https://www.kugou.com/yy/html/search.html#searchType=song&searchKeyWord=$query", 0xFF2B67C8)
        platforms += PlatformLink("哔哩哔哩", "https://search.bilibili.com/all?keyword=$query", 0xFFFB7299)

        return RecognitionResult(title, artist, album, neteaseLink, platforms)
    }
}
