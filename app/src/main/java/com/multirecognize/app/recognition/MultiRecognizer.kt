package com.multirecognize.app.recognition

import android.content.Context
import com.multirecognize.app.data.RecognitionResult
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.File

/**
 * 多引擎识别编排器。
 *
 * 引擎列表来自 [Engines.all]（按优先级排序），只保留当前配置下可用的引擎
 * （用户开关开启 + 凭据已配置）。执行方式由 [RecognitionConfig.parallelMode] 决定：
 *  - 顺序（默认）：逐个尝试，命中即返回
 *  - 并行：全部同时发请求，按引擎优先级取第一个成功结果
 *
 * 识别成功后统一用各平台公开接口把「搜索链接」升级为「真实直链」
 * （网易云/QQ/酷狗/Deezer/Apple 直达歌曲，其余平台保留搜索链接）。
 */
object MultiRecognizer {

    /** 全部已注册引擎（顺序即优先级），供设置界面展示。 */
    val engines: List<RecognitionEngine> get() = Engines.all

    suspend fun recognize(
        audioFile: File,
        config: RecognitionConfig,
        context: Context
    ): RecognitionResult {
        var firstError: Exception? = null

        suspend fun run(engine: RecognitionEngine): RecognitionResult? =
            try {
                engine.recognize(audioFile, config)
            } catch (e: Exception) {
                if (firstError == null) firstError = e
                null
            }

        val available = Engines.all.filter { it.isAvailable(config) }
        if (available.isEmpty()) {
            throw RecognitionException("所有引擎均已关闭，请到设置中开启至少一个")
        }

        val result = if (config.parallelMode) {
            // 并行：全部同时发请求，按优先级取第一个成功（总时长 ≈ 最慢引擎）
            coroutineScope {
                available.map { async { run(it) } }.awaitAll().firstNotNullOfOrNull { it }
            }
        } else {
            // 顺序：命中即返回
            var hit: RecognitionResult? = null
            for (engine in available) {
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
