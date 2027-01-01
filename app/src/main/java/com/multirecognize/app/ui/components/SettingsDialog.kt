package com.multirecognize.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.multirecognize.app.recognition.RecognitionConfig
import com.multirecognize.app.ui.openUrl

/** 设置弹窗：识别方式 + 引擎开关 + 三个需凭据引擎的配置项 */
@Composable
fun SettingsDialog(
    config: RecognitionConfig,
    onSave: (RecognitionConfig) -> Unit,
    onDismiss: () -> Unit
) {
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
