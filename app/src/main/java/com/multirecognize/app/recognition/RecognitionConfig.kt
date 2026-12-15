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
)
