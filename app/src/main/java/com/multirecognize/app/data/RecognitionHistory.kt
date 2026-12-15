package com.multirecognize.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 一条识别历史 */
data class HistoryEntry(
    val id: String,
    val result: RecognitionResult,
    val timestamp: Long
)

/**
 * 识别历史存储（SharedPreferences + JSON，轻量无依赖）。
 */
object RecognitionHistory {

    private const val PREFS = "multi_song_prefs"
    private const val KEY = "history"
    private const val MAX_ENTRIES = 50

    fun add(context: Context, result: RecognitionResult) {
        val entries = getAll(context).toMutableList()
        entries.add(0, HistoryEntry(UUID.randomUUID().toString(), result, System.currentTimeMillis()))
        val trimmed = entries.take(MAX_ENTRIES)
        val arr = JSONArray()
        trimmed.forEach { arr.put(it.toJson()) }
        prefs(context).edit().putString(KEY, arr.toString()).apply()
    }

    fun getAll(context: Context): List<HistoryEntry> {
        val raw = prefs(context).getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.toEntry()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun remove(context: Context, id: String): List<HistoryEntry> {
        val rest = getAll(context).filterNot { it.id == id }
        saveAll(context, rest)
        return rest
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY).apply()
    }

    private fun saveAll(context: Context, entries: List<HistoryEntry>) {
        val arr = JSONArray()
        entries.forEach { arr.put(it.toJson()) }
        prefs(context).edit().putString(KEY, arr.toString()).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /* ---- 序列化 ---- */

    private fun HistoryEntry.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("time", timestamp)
        put("title", result.title)
        put("artist", result.artist)
        put("album", result.album ?: JSONObject.NULL)
        put("songLink", result.songLink ?: JSONObject.NULL)
        val platformsArr = JSONArray()
        result.platforms.forEach { p ->
            platformsArr.put(
                JSONObject().apply {
                    put("name", p.name)
                    put("url", p.url)
                    put("color", p.color)
                }
            )
        }
        put("platforms", platformsArr)
    }

    private fun JSONObject.toEntry(): HistoryEntry? {
        val title = optString("title")
        if (title.isBlank()) return null
        val platforms = mutableListOf<PlatformLink>()
        val platformsArr = optJSONArray("platforms")
        if (platformsArr != null) {
            for (i in 0 until platformsArr.length()) {
                val p = platformsArr.optJSONObject(i) ?: continue
                platforms += PlatformLink(
                    name = p.optString("name"),
                    url = p.optString("url"),
                    color = p.optLong("color", 0xFF6C5CE7)
                )
            }
        }
        return HistoryEntry(
            id = optString("id"),
            timestamp = optLong("time"),
            result = RecognitionResult(
                title = title,
                artist = optString("artist"),
                album = optString("album").takeIf { it.isNotBlank() },
                songLink = optString("songLink").takeIf { it.isNotBlank() },
                platforms = platforms
            )
        )
    }
}
