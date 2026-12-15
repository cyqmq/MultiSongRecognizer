package com.multirecognize.app.recognition

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.multirecognize.app.data.PlatformLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * 平台直链解析器。
 *
 * 识别出歌曲后，用各平台的公开搜索接口把「搜索链接」升级为「真实直链」：
 * 网易云 / QQ音乐 / 酷狗 / Deezer / Apple Music 有公开免鉴权接口，拿到真实
 * 歌曲 ID 后生成直达链接；Spotify / YouTube / YouTube Music / 哔哩哔哩 没有
 * 公开免鉴权搜索接口，保留搜索链接作为兜底。
 *
 * 每个平台独立请求、独立容错 —— 某一个失败不影响其它平台结果。
 */
object PlatformLinkResolver {

    // 平台顺序（与展示一致）
    private const val NET_EASE = 0
    private const val QQ = 1
    private const val KUGOU = 2
    private const val DEEZER = 3
    private const val APPLE = 4
    private const val YOUTUBE = 5
    private const val YT_MUSIC = 6
    private const val SPOTIFY = 7
    private const val BILIBILI = 8
    private const val MIGU = 9
    private const val KUWO = 10
    private const val SOUNDCLOUD = 11
    private const val TIDAL = 12
    private const val AMAZON = 13
    private const val LASTFM = 14

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    /** 解析歌曲标题/歌手，返回按固定顺序排列的平台链接（含升级后的直链）。 */
    suspend fun resolve(title: String, artist: String, context: Context): List<PlatformLink> =
        withContext(Dispatchers.IO) {
        val query = "$title $artist".trim()
        val q = URLEncoder.encode(query, "UTF-8")

        // 1. 各平台搜索兜底
        val search = mapOf(
            NET_EASE to PlatformLink("网易云音乐", "https://music.163.com/#/search/m/?s=$q&type=1", 0xFFC20C0C),
            QQ to PlatformLink("QQ音乐", "https://y.qq.com/n/ryqq/search?w=$q&t=song", 0xFF31C27C),
            KUGOU to PlatformLink("酷狗音乐", "https://www.kugou.com/yy/html/search.html#searchType=song&searchKeyWord=$q", 0xFF2B67C8),
            DEEZER to PlatformLink("Deezer", "https://www.deezer.com/search/$q", 0xFFA238FF),
            APPLE to PlatformLink("Apple Music", "https://music.apple.com/search?term=$q", 0xFFFA243C),
            YOUTUBE to PlatformLink("YouTube", "https://www.youtube.com/results?search_query=$q", 0xFFFF0000),
            YT_MUSIC to PlatformLink("YouTube Music", "https://music.youtube.com/search?q=$q", 0xFFFF0000),
            SPOTIFY to PlatformLink("Spotify", "https://open.spotify.com/search/$q", 0xFF1DB954),
            BILIBILI to PlatformLink("哔哩哔哩", "https://search.bilibili.com/all?keyword=$q", 0xFFFB7299),
            MIGU to PlatformLink("咪咕音乐", "https://music.migu.cn/v3/search?keyword=$q", 0xFFFF6A00),
            KUWO to PlatformLink("酷我音乐", "https://www.kuwo.cn/search/list?key=$q", 0xFF1BA2F0),
            SOUNDCLOUD to PlatformLink("SoundCloud", "https://soundcloud.com/search?q=$q", 0xFFFF5500),
            TIDAL to PlatformLink("Tidal", "https://tidal.com/search?q=$q", 0xFF00B5E0),
            AMAZON to PlatformLink("Amazon Music", "https://music.amazon.com/search/$q", 0xFF25D1DA),
            LASTFM to PlatformLink("Last.fm", "https://www.last.fm/search/tracks?q=$q", 0xFFD51007),
        )

        // 2. 并行升级真实直链（各平台独立容错）
        val direct = coroutineScope {
            listOf(
                async { resolveNetease(q, context) to NET_EASE },
                async { resolveQq(q) to QQ },
                async { resolveKugou(q) to KUGOU },
                async { resolveDeezer(q) to DEEZER },
                async { resolveApple(q) to APPLE },
            ).awaitAll()
        }

        val merged = search.toMutableMap()
        for ((url, key) in direct) {
            if (url != null) merged[key] = merged.getValue(key).copy(url = url)
        }

        // 3. 固定顺序返回
        listOf(NET_EASE, QQ, KUGOU, DEEZER, APPLE, YOUTUBE, YT_MUSIC, SPOTIFY, BILIBILI, MIGU, KUWO, SOUNDCLOUD, TIDAL, AMAZON, LASTFM)
            .map { merged.getValue(it) }
        }

    /* ---------------- 各平台公开接口 ---------------- */

    private fun resolveNetease(q: String, context: Context): String? = try {
        val req = Request.Builder()
            .url("https://music.163.com/api/search/get/web?s=$q&type=1&offset=0&limit=5")
            .header("referer", "https://music.163.com/")
            .header("user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val root = JSONObject(resp.body?.string() ?: return@use null)
            val id = root.optJSONObject("result")
                ?.optJSONArray("songs")
                ?.optJSONObject(0)
                ?.optLong("id", -1L) ?: -1L
            if (id <= 0) return@use null
            // 已安装网易云 App → orpheus scheme 直接拉起播放；否则回退移动端网页
            val orpheus = "orpheus://song/$id"
            if (canOpenScheme(context, orpheus)) orpheus
            else "https://y.music.163.com/m/song?id=$id"
        }
    } catch (_: Exception) { null }

    /** 判断是否有 App 能处理指定 scheme（如网易云 orpheus://）。 */
    private fun canOpenScheme(context: Context, uri: String): Boolean =
        context.packageManager.resolveActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(uri)),
            PackageManager.MATCH_DEFAULT_ONLY
        ) != null

    private fun resolveQq(q: String): String? = try {
        val req = Request.Builder()
            .url("https://c.y.qq.com/splcloud/fcgi-bin/smartbox_new.fcg?ct=24&qqmusic_ver=1298&key=$q&format=json")
            .header("referer", "https://y.qq.com/")
            .header("user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val root = JSONObject(resp.body?.string() ?: return@use null)
            val mid = (root.optJSONObject("data")
                ?.optJSONObject("song")
                ?.optJSONArray("itemlist")
                ?.optJSONObject(0)
                ?.optString("mid", "")) ?: ""
            if (mid.isNotBlank()) "https://y.qq.com/n/ryqq/songDetail/$mid" else null
        }
    } catch (_: Exception) { null }

    private fun resolveKugou(q: String): String? = try {
        val req = Request.Builder()
            .url("https://songsearch.kugou.com/song_search_v2?keyword=$q&page=1&pagesize=5&platform=WebFilter")
            .header("referer", "https://www.kugou.com/")
            .header("user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val root = JSONObject(resp.body?.string() ?: return@use null)
            val hash = (root.optJSONObject("data")
                ?.optJSONArray("lists")
                ?.optJSONObject(0)
                ?.optString("FileHash", "")) ?: ""
            if (hash.isNotBlank()) "https://www.kugou.com/song/#hash=$hash" else null
        }
    } catch (_: Exception) { null }

    private fun resolveDeezer(q: String): String? = try {
        val req = Request.Builder()
            .url("https://api.deezer.com/search?q=$q&limit=5")
            .header("user-agent", "Mozilla/5.0")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val root = JSONObject(resp.body?.string() ?: return@use null)
            val link = (root.optJSONArray("data")
                ?.optJSONObject(0)
                ?.optString("link", "")) ?: ""
            if (link.isNotBlank()) link else null
        }
    } catch (_: Exception) { null }

    private fun resolveApple(q: String): String? = try {
        val req = Request.Builder()
            .url("https://itunes.apple.com/search?term=$q&limit=5&media=music")
            .header("user-agent", "Mozilla/5.0")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val root = JSONObject(resp.body?.string() ?: return@use null)
            val url = (root.optJSONArray("results")
                ?.optJSONObject(0)
                ?.optString("trackViewUrl", "")) ?: ""
            if (url.isNotBlank()) url else null
        }
    } catch (_: Exception) { null }
}
