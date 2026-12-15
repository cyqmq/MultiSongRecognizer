package com.multirecognize.app.ui

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/**
 * 深色 Material You 色调体系（Tonal Palette）。
 * 使用音乐主题的紫色基调，配合柔和的 container 层级，
 * 实现 Tonal Soft Card / Dashboard 效果。
 */
private val MusicDarkScheme = darkColorScheme(
    primary = Color(0xFFC8BFFF),
    onPrimary = Color(0xFF2E2580),
    primaryContainer = Color(0xFF463D97),
    onPrimaryContainer = Color(0xFFE5DEFF),
    inversePrimary = Color(0xFF5F51B2),

    secondary = Color(0xFFC9C2F1),
    onSecondary = Color(0xFF322D52),
    secondaryContainer = Color(0xFF49436B),
    onSecondaryContainer = Color(0xFFE5DFFF),

    tertiary = Color(0xFFAFD2FF),
    onTertiary = Color(0xFF00325A),
    tertiaryContainer = Color(0xFF174972),
    onTertiaryContainer = Color(0xFFD6E3FF),

    background = Color(0xFF121318),
    onBackground = Color(0xFFE5E1E9),

    surface = Color(0xFF121318),
    onSurface = Color(0xFFE5E1E9),

    surfaceVariant = Color(0xFF46464F),
    onSurfaceVariant = Color(0xFFC7C5D0),

    outline = Color(0xFF90909A),
    outlineVariant = Color(0xFF46464F),

    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),

    // ---- 容器层级（tonal elevation），实现柔和卡片层 ----
    surfaceContainerLowest = Color(0xFF0D0E12),
    surfaceContainerLow = Color(0xFF1A1B21),
    surfaceContainer = Color(0xFF1F2026),
    surfaceContainerHigh = Color(0xFF292A31),
    surfaceContainerHighest = Color(0xFF34353C),

    inverseSurface = Color(0xFFE5E1E9),
    inverseOnSurface = Color(0xFF2F3136),
    scrim = Color(0xFF000000)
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
        content = content
    )
}
