package com.multirecognize.app.audio

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * 基于 MediaRecorder 的麦克风录音封装，输出 m4a (AAC) 文件。
 */
class AudioRecorder(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null

    /**
     * 开始录音，返回输出文件。
     */
    fun start(): File {
        stopQuietly()
        val file = File(context.cacheDir, "recording_${System.currentTimeMillis()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioSamplingRate(44_100)
        r.setAudioEncodingBitRate(128_000)
        r.setOutputFile(file.absolutePath)
        r.prepare()
        r.start()
        recorder = r
        outputFile = file
        return file
    }

    /**
     * 停止录音，返回输出文件（可能为 null）。
     */
    fun stop(): File? {
        val r = recorder ?: return null
        val file = outputFile
        recorder = null
        outputFile = null
        try {
            r.stop()
        } catch (_: Exception) {
            // 录音过短可能抛出异常，忽略
        }
        try {
            r.release()
        } catch (_: Exception) {
        }
        return file
    }

    private fun stopQuietly() {
        try {
            val r = recorder ?: return
            recorder = null
            try {
                r.stop()
            } catch (_: Exception) {
            }
            try {
                r.release()
            } catch (_: Exception) {
            }
        } catch (_: Exception) {
        }
    }
}
