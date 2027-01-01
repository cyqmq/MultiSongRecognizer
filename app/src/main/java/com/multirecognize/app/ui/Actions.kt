package com.multirecognize.app.ui

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.multirecognize.app.R
import com.multirecognize.app.audio.AudioRecorder
import com.multirecognize.app.data.RecognitionHistory
import com.multirecognize.app.data.RecognitionResult
import com.multirecognize.app.recognition.MultiRecognizer
import com.multirecognize.app.recognition.RecognitionConfig
import com.multirecognize.app.service.RecognizeTileService
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 主界面录音时长（秒） */
const val RECORD_SECONDS = 8

/** 用系统浏览器/对应 App 打开链接。 */
fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: Exception) {
        // 没有可用的浏览器
    }
}

/** 系统分享识别结果。 */
fun shareResult(context: Context, result: RecognitionResult) {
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

/** 请求把「听歌识曲」磁贴添加到快捷设置面板。 */
fun addQuickTile(context: Context) {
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

/** 历史时间格式化。 */
fun formatTime(timestamp: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))

/** 主界面「录音 + 识别」流程。 */
suspend fun runRecognition(
    context: Context,
    recorder: AudioRecorder,
    config: RecognitionConfig,
    onState: (UiState) -> Unit
) {
    onState(UiState.Recording)
    try {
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
