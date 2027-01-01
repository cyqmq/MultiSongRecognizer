package com.multirecognize.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.multirecognize.app.audio.AudioRecorder
import com.multirecognize.app.data.PlatformCatalog
import com.multirecognize.app.data.RecognitionHistory
import com.multirecognize.app.data.SettingsStore
import com.multirecognize.app.service.FloatingRecognizeService
import com.multirecognize.app.ui.components.EmptyState
import com.multirecognize.app.ui.components.ErrorCard
import com.multirecognize.app.ui.components.HistorySection
import com.multirecognize.app.ui.components.NowListeningCard
import com.multirecognize.app.ui.components.PlatformDashboard
import com.multirecognize.app.ui.components.QuickFloatCard
import com.multirecognize.app.ui.components.ResultCard
import com.multirecognize.app.ui.components.SectionTitle
import com.multirecognize.app.ui.components.ServiceInfoCard
import com.multirecognize.app.ui.components.SettingsDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 主界面组合根：只负责状态与流程编排，
 * 各区块 UI 拆分在 [com.multirecognize.app.ui.components] 下。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecognizerApp() {
    val context = LocalContext.current
    var config by remember { mutableStateOf(SettingsStore.loadConfig(context)) }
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
            scope.launch { runRecognition(context, recorder, config) { state = it } }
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
                    scope.launch { runRecognition(context, recorder, config) { state = it } }
                } else {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    /* ---------------- 悬浮识曲 ---------------- */
    var floatEnabled by remember { mutableStateOf(SettingsStore.loadFloatEnabled(context)) }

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
            SettingsStore.saveFloatEnabled(context, true)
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
            SettingsStore.saveFloatEnabled(context, true)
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
            SettingsStore.saveFloatEnabled(context, false)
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
            // 顶部品牌栏：左品牌名 + 副标题，右圆形设置按钮
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "多平台听歌识曲",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "识别每一段旋律",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // 设置按钮（圆形容器，满足触控目标）
                Surface(
                    onClick = { showSettings = true },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Settings, contentDescription = "设置",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            // 1. 核心识曲卡（视觉中心）
            NowListeningCard(
                state = state,
                recordSeconds = recordSeconds,
                hasToken = config.audioTagKey.isNotBlank(),
                onRecognize = onRecognizeClick,
                onOpenSettings = { showSettings = true }
            )

            // 2. 快捷识别卡（悬浮识曲）
            QuickFloatCard(
                enabled = floatRunning,
                onToggle = onToggleFloat
            )

            // 3. 识别结果 / 错误（带过渡动画）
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

            // 4. 最近识别（空状态 / 列表）
            SectionTitle("最近识别")
            if (history.isEmpty()) {
                EmptyState(onRecognize = onRecognizeClick)
            } else {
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

            // 5. 音乐平台（双列 Tonal Grid）
            SectionTitle("音乐平台", "${PlatformCatalog.platforms.size} 个平台")
            PlatformDashboard()

            // 6. 底部辅助信息
            Spacer(Modifier.height(2.dp))
            ServiceInfoCard()
            Spacer(Modifier.height(6.dp))
        }
    }

    if (showSettings) {
        SettingsDialog(
            config = config,
            onSave = { newConfig ->
                config = newConfig
                SettingsStore.saveConfig(context, newConfig)
                showSettings = false
            },
            onDismiss = { showSettings = false }
        )
    }
}
