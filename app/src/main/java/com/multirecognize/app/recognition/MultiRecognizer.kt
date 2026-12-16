package com.multirecognize.app.recognition

import android.content.Context
import com.multirecognize.app.data.RecognitionResult
import com.multirecognize.app.recognition.kugou.KugouRecognizer
import com.multirecognize.app.recognition.netease.NeteaseRecognizer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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

        // 构建启用引擎列表（按优先级顺序：AudioTag → 网易云 → 酷狗 → Shazam → AudD → ACRCloud）
        // 未配置必要凭据的引擎自动跳过。
        val engines = buildList<suspend () -> RecognitionResult> {
            if (config.enableAudioTag && config.audioTagKey.isNotBlank())
                add { AudioTagClient.recognize(config.audioTagKey, audioFile) }
            if (config.enableNetease)
                add { NeteaseRecognizer.recognize(audioFile) }
            if (config.enableKugou)
                add { KugouRecognizer.recognize(audioFile) }
            if (config.enableShazam)
                add { ShazamClient.recognize(audioFile) }
            if (config.enableAudd && config.auddToken.isNotBlank())
                add { AuddClient.recognize(config.auddToken, audioFile) }
            if (config.enableAcrCloud && config.acrCloudAccessKey.isNotBlank())
                add { AcrCloudClient.recognize(config.acrCloudHost, config.acrCloudAccessKey, config.acrCloudAccessSecret, audioFile) }
        }
        if (engines.isEmpty()) {
            throw RecognitionException("所有引擎均已关闭，请到设置中开启至少一个")
        }

        val result = if (config.parallelMode) {
            // 并行：全部同时发请求，按引擎优先级取第一个成功（总时长 ≈ 最慢引擎）
            coroutineScope {
                engines.map { async { run(it) } }.awaitAll().firstNotNullOfOrNull { it }
            }
        } else {
            // 顺序：命中即返回（总时长 = 各引擎之和，但通常第一个就命中）
            var hit: RecognitionResult? = null
            for (engine in engines) {
                hit = run(engine)
                if (hit != null) break
            }
            hit
        }

        result?.let { return it.resolveLinks(context) }

        throw firstError ?: RecognitionException("未能识别出歌曲，请再试一次")
    }

    /** 升级平台直链（各平台独立失败则保留搜索链）。 */
    private suspend fun RecognitionResult.resolveLinks(context: Context): RecognitionResult =
        copy(platforms = PlatformLinkResolver.resolve(title, artist, context))
}
