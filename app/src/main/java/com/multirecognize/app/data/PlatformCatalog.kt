package com.multirecognize.app.data

/**
 * 首页「音乐平台」网格的 15 个平台入口。
 * 识别结果的平台直链由 recognition.PlatformLinkResolver 动态生成，
 * 这里只负责首页固定入口的展示数据。
 */
data class PlatformInfo(
    val name: String,
    val url: String,
    val color: Long
)

object PlatformCatalog {
    val platforms: List<PlatformInfo> = listOf(
        PlatformInfo("网易云音乐", "https://music.163.com", 0xFFC20C0C),
        PlatformInfo("QQ音乐", "https://y.qq.com", 0xFF31C27C),
        PlatformInfo("酷狗音乐", "https://www.kugou.com", 0xFF2B67C8),
        PlatformInfo("Deezer", "https://www.deezer.com", 0xFFA238FF),
        PlatformInfo("Apple Music", "https://music.apple.com", 0xFFFA243C),
        PlatformInfo("YouTube", "https://www.youtube.com", 0xFFFF0000),
        PlatformInfo("YouTube Music", "https://music.youtube.com", 0xFFFF0000),
        PlatformInfo("Spotify", "https://open.spotify.com", 0xFF1DB954),
        PlatformInfo("哔哩哔哩", "https://www.bilibili.com", 0xFFFB7299),
        PlatformInfo("咪咕音乐", "https://music.migu.cn", 0xFFFF6A00),
        PlatformInfo("酷我音乐", "https://www.kuwo.cn", 0xFF1BA2F0),
        PlatformInfo("SoundCloud", "https://soundcloud.com", 0xFFFF5500),
        PlatformInfo("Tidal", "https://tidal.com", 0xFF00B5E0),
        PlatformInfo("Amazon Music", "https://music.amazon.com", 0xFF25D1DA),
        PlatformInfo("Last.fm", "https://www.last.fm", 0xFFD51007)
    )
}
