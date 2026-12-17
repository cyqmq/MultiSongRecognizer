package com.multirecognize.app.ui

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 全局设计 Token —— 深色 Material You / Tonal Soft Card。
 *
 * 颜色体系：
 *  - 背景：主背景 #101116 → 浮层 #292A36（明度分层，无阴影）
 *  - 品牌：Primary #A78BFA（紫，仅用于关键交互/品牌识别）
 *  - 文字：主标题 → 辅助（三级层次）
 *  - 状态：成功/警告/错误/信息
 *
 * 紫色不铺满，卡片靠 Tonal Surface 明度区分层级。
 */
object MusicColors {
    // 背景体系
    val Background = Color(0xFF101116)        // 页面主背景
    val SurfaceAlt = Color(0xFF15161D)       // 次级背景
    val Card = Color(0xFF1C1D27)             // 卡片背景
    val CardAlt = Color(0xFF242532)          // 次级卡片
    val Overlay = Color(0xFF292A36)          // 浮层背景

    // 品牌体系
    val Primary = Color(0xFFA78BFA)
    val PrimaryContainer = Color(0xFF393052)
    val Secondary = Color(0xFFB9A7E8)
    val Tertiary = Color(0xFF80CBC4)

    // 文字体系
    val Title = Color(0xFFF5F3FF)            // 主标题
    val Body = Color(0xFFD5D1E1)             // 正文
    val SecondaryText = Color(0xFF9996A8)    // 次级文字
    val TertiaryText = Color(0xFF777486)     // 辅助文字
    val DisabledText = Color(0xFF555362)     // 禁用文字

    // 状态颜色
    val Success = Color(0xFF81C995)
    val Warning = Color(0xFFF4C77B)
    val Error = Color(0xFFF28B82)
    val Info = Color(0xFF8AB4F8)
}

/** M3 深色 ColorScheme（映射自设计 Token）。 */
private val MusicDarkScheme = darkColorScheme(
    primary = MusicColors.Primary,
    onPrimary = Color(0xFF1A1130),
    primaryContainer = MusicColors.PrimaryContainer,
    onPrimaryContainer = Color(0xFFE9E1FF),
    inversePrimary = Color(0xFF8B74E8),

    secondary = MusicColors.Secondary,
    onSecondary = Color(0xFF241A40),
    secondaryContainer = Color(0xFF3A3157),
    onSecondaryContainer = Color(0xFFE9E1FF),

    tertiary = MusicColors.Tertiary,
    onTertiary = Color(0xFF0B3833),
    tertiaryContainer = Color(0xFF1E4B46),
    onTertiaryContainer = Color(0xFFA7F0E8),

    background = MusicColors.Background,
    onBackground = MusicColors.Title,

    surface = MusicColors.SurfaceAlt,
    onSurface = MusicColors.Body,

    surfaceVariant = MusicColors.CardAlt,
    onSurfaceVariant = MusicColors.SecondaryText,

    // ---- Tonal Surface 容器层级（无阴影，靠明度分层） ----
    surfaceContainerLowest = MusicColors.Background,
    surfaceContainerLow = MusicColors.Card,
    surfaceContainer = MusicColors.CardAlt,
    surfaceContainerHigh = MusicColors.Overlay,
    surfaceContainerHighest = Color(0xFF33343F),
    surfaceTint = MusicColors.Primary,

    outline = Color(0xFF3A3B47),
    outlineVariant = Color(0xFF2A2B36),

    error = MusicColors.Error,
    onError = Color(0xFF4A1010),
    errorContainer = Color(0xFF4A2222),
    onErrorContainer = Color(0xFFF8C0BC),

    inverseSurface = MusicColors.Body,
    inverseOnSurface = Color(0xFF1A1B24),
    scrim = Color(0xFF000000)
)

/**
 * 三级文字层次（用户规范）：
 *  - 一级：页面标题 / 核心操作（22sp Semibold）
 *  - 二级：模块标题 / 歌曲名称（15~18sp Medium/Semibold）
 *  - 三级：辅助说明 / 时间 / 状态（11~13sp Normal）
 */
private val MusicTypography = Typography(
    headlineMedium = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, lineHeight = 28.sp),
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 21.sp),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp),
    bodySmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Normal, lineHeight = 15.sp)
)

/** 统一圆角体系：大主卡 24dp、功能卡 18dp、小按钮 14dp、图标容器 12dp、圆形 50%。 */
private val MusicShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MultiSongTheme(
    useDynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(LocalContext.current)
    } else {
        MusicDarkScheme
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = MusicTypography,
        shapes = MusicShapes,
        content = content
    )
}
