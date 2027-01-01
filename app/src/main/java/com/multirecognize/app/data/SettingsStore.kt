package com.multirecognize.app.data

import android.content.Context
import com.multirecognize.app.recognition.RecognitionConfig

/**
 * 全局设置存储（SharedPreferences 单点收口）。
 * 主界面、悬浮服务、磁贴都通过这里读写，避免键名散落重复。
 */
object SettingsStore {

    const val PREFS = "multi_song_prefs"

    // 识别凭据
    private const val KEY_AUDIOTAG = "audiotag_api_key"
    private const val KEY_AUDD = "audd_api_token"
    private const val KEY_ACR_HOST = "acrcloud_host"
    private const val KEY_ACR_KEY = "acrcloud_access_key"
    private const val KEY_ACR_SECRET = "acrcloud_access_secret"

    // 引擎开关
    private const val KEY_EN_AUDIOTAG = "enable_audiotag"
    private const val KEY_EN_NETEASE = "enable_netease"
    private const val KEY_EN_KUGOU = "enable_kugou"
    private const val KEY_EN_SHAZAM = "enable_shazam"
    private const val KEY_EN_AUDD = "enable_audd"
    private const val KEY_EN_ACRCLOUD = "enable_acrcloud"
    private const val KEY_PARALLEL = "parallel_mode"

    // 悬浮球
    private const val KEY_FLOAT = "float_enabled"
    private const val KEY_FLOAT_X = "float_x"
    private const val KEY_FLOAT_Y = "float_y"

    fun loadConfig(context: Context): RecognitionConfig {
        val p = prefs(context)
        return RecognitionConfig(
            audioTagKey = p.getString(KEY_AUDIOTAG, "") ?: "",
            auddToken = p.getString(KEY_AUDD, "") ?: "",
            acrCloudHost = p.getString(KEY_ACR_HOST, "") ?: "",
            acrCloudAccessKey = p.getString(KEY_ACR_KEY, "") ?: "",
            acrCloudAccessSecret = p.getString(KEY_ACR_SECRET, "") ?: "",
            enableAudioTag = p.getBoolean(KEY_EN_AUDIOTAG, true),
            enableNetease = p.getBoolean(KEY_EN_NETEASE, true),
            enableKugou = p.getBoolean(KEY_EN_KUGOU, true),
            enableShazam = p.getBoolean(KEY_EN_SHAZAM, true),
            enableAudd = p.getBoolean(KEY_EN_AUDD, true),
            enableAcrCloud = p.getBoolean(KEY_EN_ACRCLOUD, true),
            parallelMode = p.getBoolean(KEY_PARALLEL, false),
        )
    }

    fun saveConfig(context: Context, config: RecognitionConfig) {
        prefs(context).edit()
            .putString(KEY_AUDIOTAG, config.audioTagKey)
            .putString(KEY_AUDD, config.auddToken)
            .putString(KEY_ACR_HOST, config.acrCloudHost)
            .putString(KEY_ACR_KEY, config.acrCloudAccessKey)
            .putString(KEY_ACR_SECRET, config.acrCloudAccessSecret)
            .putBoolean(KEY_EN_AUDIOTAG, config.enableAudioTag)
            .putBoolean(KEY_EN_NETEASE, config.enableNetease)
            .putBoolean(KEY_EN_KUGOU, config.enableKugou)
            .putBoolean(KEY_EN_SHAZAM, config.enableShazam)
            .putBoolean(KEY_EN_AUDD, config.enableAudd)
            .putBoolean(KEY_EN_ACRCLOUD, config.enableAcrCloud)
            .putBoolean(KEY_PARALLEL, config.parallelMode)
            .apply()
    }

    fun loadFloatEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_FLOAT, false)

    fun saveFloatEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_FLOAT, enabled).apply()
    }

    /** 读取悬浮球位置，返回 null 表示首次使用（默认位置）。 */
    fun loadBubblePosition(context: Context): Pair<Int, Int>? {
        val p = prefs(context)
        val x = p.getInt(KEY_FLOAT_X, -1)
        val y = p.getInt(KEY_FLOAT_Y, -1)
        return if (x >= 0 && y >= 0) x to y else null
    }

    fun saveBubblePosition(context: Context, x: Int, y: Int) {
        prefs(context).edit()
            .putInt(KEY_FLOAT_X, x)
            .putInt(KEY_FLOAT_Y, y)
            .apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
