package com.multirecognize.app.recognition

import android.content.Context
import com.multirecognize.app.data.RecognitionResult
import com.multirecognize.app.recognition.kugou.KugouRecognizer
import com.multirecognize.app.recognition.netease.NeteaseRecognizer
import java.io.File

/**
 * 多引擎识别编排器。
 *
 * 策略（按序尝试，命中即返回）：
 *  1. AudioTag（全球，需 API Key）
 *  2. 网易云（华语/独占/改版，免注册）
 *  3. 酷狗（华语/独占/改版，免注册）
 *  4. Shazam（全球，免注册）
 *  5. AudD（全球，需 API Token）
 *  6. ACRCloud（全球，需 Access Key/Secret）
 * 未配置对应凭据的引擎自动跳过；全部失败时抛出第一个配置过的引擎的错误。
 *
 * 识别成功后统一用各平台公开接口把「搜索链接」升级为「真实直链」
 * （网易云/QQ/酷狗/Deezer/Apple 直达歌曲，其余平台保留搜索链接）。
 */
object MultiRecognizer {

    suspend fun recognize(audioFile: File, config: RecognitionConfig, context: Context): RecognitionResult {
        var firstError: Exception? = null

        suspend fun run(engine: suspend () -> RecognitionResult): RecognitionResult? =
            try {
                engine()
            } catch (e: Exception) {
                if (firstError == null) firstError = e
                null
            }

        // 1. AudioTag（需配置 API Key）
        if (config.audioTagKey.isNotBlank()) {
            run { AudioTagClient.recognize(config.audioTagKey, audioFile) }?.let {
                return it.resolveLinks(context)
            }
        }
        // 2. 网易云兜底（免注册）
        run { NeteaseRecognizer.recognize(audioFile) }?.let { return it.resolveLinks(context) }
        // 3. 酷狗兜底（免注册）
        run { KugouRecognizer.recognize(audioFile) }?.let { return it.resolveLinks(context) }
        // 4. Shazam（免注册、全球）
        run { ShazamClient.recognize(audioFile) }?.let { return it.resolveLinks(context) }
        // 5. AudD（需 API Token）
        if (config.auddToken.isNotBlank()) {
            run { AuddClient.recognize(config.auddToken, audioFile) }?.let {
                return it.resolveLinks(context)
            }
        }
        // 6. ACRCloud（需 Access Key/Secret）
        if (config.acrCloudAccessKey.isNotBlank()) {
            run { AcrCloudClient.recognize(config.acrCloudHost, config.acrCloudAccessKey, config.acrCloudAccessSecret, audioFile) }
                ?.let { return it.resolveLinks(context) }
        }

        throw firstError ?: RecognitionException("未能识别出歌曲，请再试一次")
    }

    /** 升级平台直链（各平台独立失败则保留搜索链）。 */
    private suspend fun RecognitionResult.resolveLinks(context: Context): RecognitionResult =
        copy(platforms = PlatformLinkResolver.resolve(title, artist, context))
}
