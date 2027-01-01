package com.multirecognize.app.recognition

import com.multirecognize.app.data.RecognitionResult
import com.multirecognize.app.recognition.kugou.KugouRecognizer
import com.multirecognize.app.recognition.netease.NeteaseRecognizer
import java.io.File

/**
 * 识别引擎抽象。
 *
 * 每个引擎声明自己的 id、显示名、是否需要凭据，以及「当前配置下是否可用」，
 * 识别编排器（[MultiRecognizer]）只依赖此接口，不再硬编码各引擎分支。
 */
interface RecognitionEngine {
    val id: String
    val displayName: String
    val requiresCredential: Boolean

    /** 用户开启且所需凭据已配置时返回 true。 */
    fun isAvailable(config: RecognitionConfig): Boolean

    suspend fun recognize(audioFile: File, config: RecognitionConfig): RecognitionResult
}

/**
 * 引擎注册表（顺序即默认优先级）：
 * AudioTag → 网易云 → 酷狗 → Shazam → AudD → ACRCloud
 */
object Engines {

    val audioTag: RecognitionEngine = object : RecognitionEngine {
        override val id = "audiotag"
        override val displayName = "AudioTag"
        override val requiresCredential = true
        override fun isAvailable(config: RecognitionConfig) =
            config.enableAudioTag && config.audioTagKey.isNotBlank()
        override suspend fun recognize(audioFile: File, config: RecognitionConfig) =
            AudioTagClient.recognize(config.audioTagKey, audioFile)
    }

    val netease: RecognitionEngine = object : RecognitionEngine {
        override val id = "netease"
        override val displayName = "网易云"
        override val requiresCredential = false
        override fun isAvailable(config: RecognitionConfig) = config.enableNetease
        override suspend fun recognize(audioFile: File, config: RecognitionConfig) =
            NeteaseRecognizer.recognize(audioFile)
    }

    val kugou: RecognitionEngine = object : RecognitionEngine {
        override val id = "kugou"
        override val displayName = "酷狗"
        override val requiresCredential = false
        override fun isAvailable(config: RecognitionConfig) = config.enableKugou
        override suspend fun recognize(audioFile: File, config: RecognitionConfig) =
            KugouRecognizer.recognize(audioFile)
    }

    val shazam: RecognitionEngine = object : RecognitionEngine {
        override val id = "shazam"
        override val displayName = "Shazam"
        override val requiresCredential = false
        override fun isAvailable(config: RecognitionConfig) = config.enableShazam
        override suspend fun recognize(audioFile: File, config: RecognitionConfig) =
            ShazamClient.recognize(audioFile)
    }

    val audd: RecognitionEngine = object : RecognitionEngine {
        override val id = "audd"
        override val displayName = "AudD"
        override val requiresCredential = true
        override fun isAvailable(config: RecognitionConfig) =
            config.enableAudd && config.auddToken.isNotBlank()
        override suspend fun recognize(audioFile: File, config: RecognitionConfig) =
            AuddClient.recognize(config.auddToken, audioFile)
    }

    val acrCloud: RecognitionEngine = object : RecognitionEngine {
        override val id = "acrcloud"
        override val displayName = "ACRCloud"
        override val requiresCredential = true
        override fun isAvailable(config: RecognitionConfig) =
            config.enableAcrCloud && config.acrCloudAccessKey.isNotBlank()
        override suspend fun recognize(audioFile: File, config: RecognitionConfig) =
            AcrCloudClient.recognize(
                config.acrCloudHost,
                config.acrCloudAccessKey,
                config.acrCloudAccessSecret,
                audioFile
            )
    }

    /** 全部引擎（顺序即默认优先级）。 */
    val all: List<RecognitionEngine> = listOf(audioTag, netease, kugou, shazam, audd, acrCloud)
}
