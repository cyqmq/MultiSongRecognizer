package com.multirecognize.app.recognition

/**
 * 多引擎识别的各项配置（用户按需配置，空值表示跳过该引擎）。
 */
data class RecognitionConfig(
    val audioTagKey: String = "",
    val auddToken: String = "",
    val acrCloudHost: String = "identify-eu-west-1.acrcloud.com",
    val acrCloudAccessKey: String = "",
    val acrCloudAccessSecret: String = "",

    // 引擎开关（默认全开）
    val enableAudioTag: Boolean = true,
    val enableNetease: Boolean = true,
    val enableKugou: Boolean = true,
    val enableShazam: Boolean = true,
    val enableAudd: Boolean = true,
    val enableAcrCloud: Boolean = true,

    // 识别方式：false = 顺序命中即返回（默认），true = 并行同时运行
    val parallelMode: Boolean = false,
)
