package com.multirecognize.app.ui

import android.Manifest
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import android.app.StatusBarManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.multirecognize.app.R
import com.multirecognize.app.audio.AudioRecorder
import com.multirecognize.app.data.HistoryEntry
import com.multirecognize.app.data.PlatformLink
import com.multirecognize.app.data.RecognitionHistory
import com.multirecognize.app.data.RecognitionResult
import com.multirecognize.app.recognition.MultiRecognizer
import com.multirecognize.app.recognition.RecognitionConfig
import com.multirecognize.app.service.FloatingRecognizeService
import com.multirecognize.app.service.RecognizeTileService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 界面状态 */
sealed interface UiState {
    data object Idle : UiState
    data object Recording : UiState
    data object Recognizing : UiState
    data class Success(val result: RecognitionResult) : UiState
    data class Error(val message: String) : UiState
}

/** 仪表盘平台入口 */
private data class PlatformInfo(val name: String, val url: String, val color: Long)

private val dashboardPlatforms = listOf(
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

private const val PREFS = "multi_song_prefs"
private const val KEY_TOKEN = "audiotag_api_key"
private const val KEY_AUDD = "audd_api_token"
private const val KEY_ACR_HOST = "acrcloud_host"
private const val KEY_ACR_KEY = "acrcloud_access_key"
private const val KEY_ACR_SECRET = "acrcloud_access_secret"
private const val KEY_EN_AUDIOTAG = "enable_audiotag"
private const val KEY_EN_NETEASE = "enable_netease"
private const val KEY_EN_KUGOU = "enable_kugou"
private const val KEY_EN_SHAZAM = "enable_shazam"
private const val KEY_EN_AUDD = "enable_audd"
private const val KEY_EN_ACRCLOUD = "enable_acrcloud"
private const val KEY_PARALLEL = "parallel_mode"
private const val KEY_FLOAT = "float_enabled"
private const val RECORD_SECONDS = 8

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecognizerApp() {
    val context = LocalContext.current
    var recogConfig by remember { mutableStateOf(loadConfig(context)) }
    var state by remember { mutableStateOf<UiState>(UiState.Idle) }
    var showSettings by remember { mutableStateOf(false) }
    var recordSeconds by remember { mutableIntStateOf(RECORD_SECONDS) }
    val recorder = remember { AudioRecorder(context) }
    val scope = rememberCoroutineScope()

    // 识别历史 & 悬浮窗运行状态
    var history by remember { mutableStateOf(RecognitionHistory.getAll(context)) }
    val floatRunning by FloatingRecognizeService.running.collectAsState()

    // 录音倒计时
    LaunchedEffect(state) {
        if (state == UiState.Recording) {
            recordSeconds = RECORD_SECONDS
            while (recordSeconds > 0) {
                delay(1000)
                recordSeconds--
            }
        }
    }

    // 识别成功后刷新历史
    LaunchedEffect(state) {
        if (state is UiState.Success) {
            history = RecognitionHistory.getAll(context)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            scope.launch { runRecognition(context, recorder, recogConfig) { state = it } }
        } else {
            state = UiState.Error("需要麦克风权限才能识别")
        }
    }

    val onRecognizeClick: () -> Unit = {
        when {
            state == UiState.Recording || state == UiState.Recognizing -> Unit
            else -> {
                val granted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    scope.launch { runRecognition(context, recorder, recogConfig) { state = it } }
                } else {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    /* ---------------- 悬浮识曲 ---------------- */
    var floatEnabled by remember { mutableStateOf(loadFloatEnabled(context)) }

    val floatMicLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) floatEnabled = false
    }
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    val overlayLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Settings.canDrawOverlays(context)) {
            FloatingRecognizeService.start(context)
            floatEnabled = true
            saveFloatEnabled(context, true)
        } else {
            floatEnabled = false
        }
    }

    fun enableFloat() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            floatMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Settings.canDrawOverlays(context)) {
            FloatingRecognizeService.start(context)
            floatEnabled = true
            saveFloatEnabled(context, true)
        } else {
            overlayLauncher.launch(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
            )
        }
    }

    val onToggleFloat: (Boolean) -> Unit = { checked ->
        if (checked) {
            enableFloat()
        } else {
            FloatingRecognizeService.stop(context)
            floatEnabled = false
            saveFloatEnabled(context, false)
        }
    }

    // App 启动时若之前开启过悬浮窗且有权限，则自动恢复
    LaunchedEffect(Unit) {
        if (floatEnabled && Settings.canDrawOverlays(context)) {
            FloatingRecognizeService.start(context)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("多平台听歌识曲", fontWeight = FontWeight.Bold)
                        Text(
                            "识别一次 · 全网跳转",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "设置")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(Modifier.height(4.dp))

            // Hero 识别卡
            HeroCard(
                state = state,
                recordSeconds = recordSeconds,
                hasToken = recogConfig.audioTagKey.isNotBlank(),
                onRecognize = onRecognizeClick,
                onOpenSettings = { showSettings = true }
            )

            // 悬浮识曲开关
            FloatingSection(
                enabled = floatRunning,
                onToggle = onToggleFloat
            )

            // 识别结果 / 错误（带过渡动画）
            AnimatedContent(
                targetState = state,
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 3 })
                        .togetherWith(fadeOut(tween(140)) + slideOutVertically(tween(140)) { it / 3 })
                },
                label = "resultArea"
            ) { s ->
                when (s) {
                    is UiState.Success -> ResultCard(result = s.result, onRetry = onRecognizeClick)
                    is UiState.Error -> ErrorCard(message = s.message, onRetry = onRecognizeClick)
                    else -> Unit
                }
            }

            // 识别历史
            if (history.isNotEmpty()) {
                SectionTitle("识别历史")
                HistorySection(
                    entries = history,
                    onOpen = { entry -> state = UiState.Success(entry.result) },
                    onDelete = { id -> history = RecognitionHistory.remove(context, id) },
                    onClear = {
                        RecognitionHistory.clear(context)
                        history = emptyList()
                    }
                )
            }

            // 平台仪表盘
            SectionTitle("音乐平台")
            PlatformDashboard(dashboardPlatforms)

            Spacer(Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "识别链：AudioTag → 网易云 → 酷狗 → Shazam → AudD → ACRCloud",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (showSettings) {
        SettingsDialog(
            config = recogConfig,
            onSave = { newConfig ->
                recogConfig = newConfig
                saveConfig(context, newConfig)
                showSettings = false
            },
            onDismiss = { showSettings = false }
        )
    }
}

/* ---------------- Hero 识别卡 ---------------- */

@Composable
private fun HeroCard(
    state: UiState,
    recordSeconds: Int,
    hasToken: Boolean,
    onRecognize: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 28.dp, horizontal = 20.dp)
        ) {
            // 顶部渐变强调条（M3 Tonal accent）
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.tertiary
                            )
                        )
                    )
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "听歌识曲",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(20.dp))

            // 麦克风按钮状态切换（带缩放 + 淡入淡出）
            AnimatedContent(
                targetState = state,
                transitionSpec = {
                    (fadeIn(tween(200)) + scaleIn(initialScale = 0.9f, animationSpec = tween(200)))
                        .togetherWith(fadeOut(tween(120)) + scaleOut(targetScale = 0.9f, animationSpec = tween(120)))
                },
                label = "micButtonState"
            ) { s ->
                when (s) {
                    UiState.Recording -> RecordingButton(recordSeconds)
                    UiState.Recognizing -> RecognizingIndicator()
                    else -> BigMicButton(onClick = onRecognize)
                }
            }

            Spacer(Modifier.height(20.dp))
            when (state) {
                UiState.Recording -> Text(
                    "正在聆听… 请靠近声源（$recordSeconds 秒）",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                UiState.Recognizing -> Text(
                    "正在比对全球曲库…",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> Text(
                    "点击识别正在播放的音乐",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!hasToken) {
                Spacer(Modifier.height(16.dp))
                // 柔和色调提示条
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    onClick = onOpenSettings,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            Icons.Default.Cloud, null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "尚未配置 AudioTag API Key，点击去设置",
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

/** 大圆形渐变识别按钮 */
@Composable
private fun BigMicButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(150.dp)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary,
                        MaterialTheme.colorScheme.tertiary
                    )
                )
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.Mic, null, tint = Color.White, modifier = Modifier.size(52.dp))
            Spacer(Modifier.height(6.dp))
            Text("开始识别", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** 录音中脉冲按钮 */
@Composable
private fun RecordingButton(recordSeconds: Int) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val scale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "scale"
    )
    Box(
        modifier = Modifier
            .size(150.dp)
            .scale(scale)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary,
                        MaterialTheme.colorScheme.secondary
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.Mic, null, tint = Color.White, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(4.dp))
            Text("$recordSeconds", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** 识别中指示器 */
@Composable
private fun RecognizingIndicator() {
    Box(
        modifier = Modifier.size(150.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(56.dp),
            strokeWidth = 5.dp,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/* ---------------- 结果卡 ---------------- */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultCard(result: RecognitionResult, onRetry: () -> Unit) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.MusicNote, null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("识别结果", fontWeight = FontWeight.Bold)
                    Text(
                        "选择平台跳转",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(result.title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                result.artist,
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.tertiary
            )
            result.album?.let {
                Spacer(Modifier.height(2.dp))
                Text("专辑：$it", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(Modifier.height(16.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                result.platforms.forEach { link ->
                    PlatformChip(link)
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("再试一次")
                }
                Button(
                    onClick = { shareResult(context, result) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Icon(Icons.Default.Share, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("分享")
                }
            }
        }
    }
}

/** 平台跳转小胶囊 */
@Composable
private fun PlatformChip(link: PlatformLink) {
    val context = LocalContext.current
    Surface(
        onClick = { openUrl(context, link.url) },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color(link.color)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    link.name.take(1),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                link.name,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp
            )
        }
    }
}

/* ---------------- 错误卡 ---------------- */

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.errorContainer
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp)
        ) {
            Icon(
                Icons.Default.ErrorOutline, null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(40.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text("识别失败", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.height(6.dp))
            Text(
                message,
                color = MaterialTheme.colorScheme.onErrorContainer,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onErrorContainer,
                    contentColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("重试")
            }
        }
    }
}

/* ---------------- 平台仪表盘 ---------------- */

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun PlatformDashboard(platforms: List<PlatformInfo>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        platforms.chunked(2).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                rowItems.forEach { info ->
                    PlatformTile(info, Modifier.weight(1f))
                }
                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** 平台入口柔和色调卡片（紧凑网格） */
@Composable
private fun PlatformTile(info: PlatformInfo, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Surface(
        onClick = { openUrl(context, info.url) },
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(info.color)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    info.name.take(1),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                info.name,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                Icons.Default.ChevronRight, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/* ---------------- 识别历史 ---------------- */

@Composable
private fun HistorySection(
    entries: List<HistoryEntry>,
    onOpen: (HistoryEntry) -> Unit,
    onDelete: (String) -> Unit,
    onClear: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                "共 ${entries.size} 条",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onClear) {
                Text("清空", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        entries.forEach { entry ->
            HistoryCard(
                entry = entry,
                onOpen = { onOpen(entry) },
                onDelete = { onDelete(entry.id) }
            )
        }
    }
}

@Composable
private fun HistoryCard(entry: HistoryEntry, onOpen: () -> Unit, onDelete: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.MusicNote, null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    entry.result.title,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${entry.result.artist} · ${formatTime(entry.timestamp)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                Icons.Default.ChevronRight, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete, contentDescription = "删除",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private fun formatTime(timestamp: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))

/* ---------------- 悬浮识曲开关 ---------------- */

@Composable
private fun FloatingSection(enabled: Boolean, onToggle: (Boolean) -> Unit) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Mic, null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("悬浮识曲", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        if (enabled) "悬浮球运行中 · 点开关关闭" else "在其他 App 上方识别音乐",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = enabled, onCheckedChange = onToggle)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { addQuickTile(context) }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Icon(
                    Icons.Default.Settings, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "添加到快捷设置面板",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "一键唤起悬浮小球",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Default.ChevronRight, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/* ---------------- 设置弹窗 ---------------- */

@Composable
private fun SettingsDialog(config: RecognitionConfig, onSave: (RecognitionConfig) -> Unit, onDismiss: () -> Unit) {
    var audioTag by remember { mutableStateOf(config.audioTagKey) }
    var audd by remember { mutableStateOf(config.auddToken) }
    var acrHost by remember { mutableStateOf(config.acrCloudHost) }
    var acrKey by remember { mutableStateOf(config.acrCloudAccessKey) }
    var acrSecret by remember { mutableStateOf(config.acrCloudAccessSecret) }
    var enableAudioTag by remember { mutableStateOf(config.enableAudioTag) }
    var enableNetease by remember { mutableStateOf(config.enableNetease) }
    var enableKugou by remember { mutableStateOf(config.enableKugou) }
    var enableShazam by remember { mutableStateOf(config.enableShazam) }
    var enableAudd by remember { mutableStateOf(config.enableAudd) }
    var enableAcrCloud by remember { mutableStateOf(config.enableAcrCloud) }
    var parallelMode by remember { mutableStateOf(config.parallelMode) }
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("识别引擎设置") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                // 识别方式
                Text(
                    "识别方式",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("并行识别", fontWeight = FontWeight.Medium)
                        Text(
                            "同时运行所有引擎（更快）；关闭 = 顺序命中即返回",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = parallelMode, onCheckedChange = { parallelMode = it })
                }
                Spacer(Modifier.height(8.dp))
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))

                // 识别引擎开关
                Text(
                    "识别引擎",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                EngineToggle("AudioTag（需 Key）", enableAudioTag) { enableAudioTag = it }
                EngineToggle("网易云（免注册）", enableNetease) { enableNetease = it }
                EngineToggle("酷狗（免注册）", enableKugou) { enableKugou = it }
                EngineToggle("Shazam（免注册）", enableShazam) { enableShazam = it }
                EngineToggle("AudD（需 Token）", enableAudd) { enableAudd = it }
                EngineToggle("ACRCloud（需 Key）", enableAcrCloud) { enableAcrCloud = it }
                Spacer(Modifier.height(8.dp))
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))

                // AudioTag
                Text(
                    "AudioTag API Key（免费注册，每月约 1000 首识别，无需信用卡）",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = audioTag,
                    onValueChange = { audioTag = it },
                    label = { Text("AudioTag API Key（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = { openUrl(context, "https://audiotag.info/apisection") }) {
                    Text("前往 audiotag.info 获取")
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider()

                // AudD
                Spacer(Modifier.height(8.dp))
                Text(
                    "AudD API Token（免费注册，前 300 次免费）",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = audd,
                    onValueChange = { audd = it },
                    label = { Text("AudD API Token（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = { openUrl(context, "https://dashboard.audd.io/") }) {
                    Text("前往 audd.io 获取")
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider()

                // ACRCloud
                Spacer(Modifier.height(8.dp))
                Text(
                    "ACRCloud Access Key + Secret（免费注册试用）",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = acrHost,
                    onValueChange = { acrHost = it },
                    label = { Text("Host（如 identify-eu-west-1.acrcloud.com）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = acrKey,
                    onValueChange = { acrKey = it },
                    label = { Text("Access Key（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = acrSecret,
                    onValueChange = { acrSecret = it },
                    label = { Text("Access Secret（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = { openUrl(context, "https://console.acrcloud.com/") }) {
                    Text("前往 ACRCloud 控制台")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    RecognitionConfig(
                        audioTagKey = audioTag.trim(),
                        auddToken = audd.trim(),
                        acrCloudHost = acrHost.trim().ifBlank { "identify-eu-west-1.acrcloud.com" },
                        acrCloudAccessKey = acrKey.trim(),
                        acrCloudAccessSecret = acrSecret.trim(),
                        enableAudioTag = enableAudioTag,
                        enableNetease = enableNetease,
                        enableKugou = enableKugou,
                        enableShazam = enableShazam,
                        enableAudd = enableAudd,
                        enableAcrCloud = enableAcrCloud,
                        parallelMode = parallelMode,
                    )
                )
            }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

/** 单个识别引擎开关行 */
@Composable
private fun EngineToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/* ---------------- 工具函数 ---------------- */

private fun loadConfig(context: Context): RecognitionConfig {
    val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    return RecognitionConfig(
        audioTagKey = p.getString(KEY_TOKEN, "") ?: "",
        auddToken = p.getString(KEY_AUDD, "") ?: "",
        acrCloudHost = p.getString(KEY_ACR_HOST, "") ?: "",
        acrCloudAccessKey = p.getString(KEY_ACR_KEY, "") ?: "",
        acrCloudAccessSecret = p.getString(KEY_ACR_SECRET, "") ?: "",
        enableAudioTag = p.getBoolean(KEY_EN_AUDIOTAG, true),
        enableNetease = p.getBoolean(KEY_EN_NETEASE, true),
        enableKugou = p.getBoolean(KEY_EN_KUGOU, true),
        enableShazam = p.getBoolean(KEY_EN_SHAZAM, true),
        enableAudd = p.getBoolean(KEY_EN_AUDD, true),
        enableAcrCloud = p.getBoolean(KEY_EN_ACRCLOUD, true),
        parallelMode = p.getBoolean(KEY_PARALLEL, false),
    )
}

private fun saveConfig(context: Context, config: RecognitionConfig) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        .putString(KEY_TOKEN, config.audioTagKey)
        .putString(KEY_AUDD, config.auddToken)
        .putString(KEY_ACR_HOST, config.acrCloudHost)
        .putString(KEY_ACR_KEY, config.acrCloudAccessKey)
        .putString(KEY_ACR_SECRET, config.acrCloudAccessSecret)
        .putBoolean(KEY_EN_AUDIOTAG, config.enableAudioTag)
        .putBoolean(KEY_EN_NETEASE, config.enableNetease)
        .putBoolean(KEY_EN_KUGOU, config.enableKugou)
        .putBoolean(KEY_EN_SHAZAM, config.enableShazam)
        .putBoolean(KEY_EN_AUDD, config.enableAudd)
        .putBoolean(KEY_EN_ACRCLOUD, config.enableAcrCloud)
        .putBoolean(KEY_PARALLEL, config.parallelMode)
        .apply()
}

/** 请求把「听歌识曲」磁贴添加到快捷设置面板 */
private fun addQuickTile(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        try {
            val sbm = context.getSystemService(StatusBarManager::class.java)
            sbm.requestAddTileService(
                ComponentName(context, RecognizeTileService::class.java),
                "听歌识曲",
                Icon.createWithResource(context, R.drawable.ic_tile_mic),
                ContextCompat.getMainExecutor(context)
            ) { /* 回调：添加结果 */ }
        } catch (e: Exception) {
            Toast.makeText(context, "添加失败，请在快捷设置面板手动添加", Toast.LENGTH_LONG).show()
        }
    } else {
        Toast.makeText(
            context,
            "请在快捷设置面板点击“编辑”，把「听歌识曲」磁贴拖进来",
            Toast.LENGTH_LONG
        ).show()
    }
}

private fun loadFloatEnabled(context: Context): Boolean =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_FLOAT, false)

private fun saveFloatEnabled(context: Context, enabled: Boolean) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit()
        .putBoolean(KEY_FLOAT, enabled)
        .apply()
}

private fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: Exception) {
        // 没有可用的浏览器
    }
}

private fun shareResult(context: Context, result: RecognitionResult) {
    val text = buildString {
        append("我识别到一首歌：")
        append(result.title)
        if (result.artist.isNotBlank()) append(" - ${result.artist}")
        append("\n\n可用平台：")
        append(result.platforms.joinToString("、") { it.name })
        result.songLink?.let { append("\n$it") }
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "分享识别结果"))
}

/** 录音 + 识别流程 */
private suspend fun runRecognition(
    context: Context,
    recorder: AudioRecorder,
    config: RecognitionConfig,
    onState: (UiState) -> Unit
) {
    onState(UiState.Recording)
    val file = try {
        recorder.start()
    } catch (e: Exception) {
        onState(UiState.Error("无法启动录音：${e.message ?: "未知错误"}"))
        return
    }

    delay(RECORD_SECONDS * 1000L)

    val audio = recorder.stop()
    if (audio == null || audio.length() == 0L) {
        onState(UiState.Error("录音失败，请重试"))
        return
    }

    onState(UiState.Recognizing)
    try {
        val result = MultiRecognizer.recognize(audio, config, context)
        RecognitionHistory.add(context, result)
        onState(UiState.Success(result))
    } catch (e: Exception) {
        onState(UiState.Error(e.message ?: "识别失败，请检查网络或 Token"))
    } finally {
        try {
            audio.delete()
        } catch (_: Exception) {
        }
    }
}
