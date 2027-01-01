package com.multirecognize.app.data

/**
 * 单个音乐平台的跳转链接。
 */
data class PlatformLink(
    val name: String,
    val url: String,
    val color: Long
)

/**
 * 识别结果。
 */
data class RecognitionResult(
    val title: String,
    val artist: String,
    val album: String? = null,
    val songLink: String? = null,
    val platforms: List<PlatformLink>
)

/** 一条识别历史 */
data class HistoryEntry(
    val id: String,
    val result: RecognitionResult,
    val timestamp: Long
)
