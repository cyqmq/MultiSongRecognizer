package com.multirecognize.app.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * 快捷设置磁贴（Quick Settings Tile）——开关式：
 * 点击开启/关闭悬浮识曲小球。
 */
class RecognizeTileService : TileService() {

    companion object {
        /** 通知系统刷新磁贴状态（需 META_DATA_ACTIVE_TILE） */
        fun refresh(context: Context) {
            try {
                requestListeningState(
                    context,
                    ComponentName(context, RecognizeTileService::class.java)
                )
            } catch (_: Exception) {
            }
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        // 已运行 → 关闭小球
        if (FloatingRecognizeService.isRunning) {
            FloatingRecognizeService.stop(this)
            updateTile()
            return
        }
        // 未授予悬浮窗权限 → 引导授权
        if (!Settings.canDrawOverlays(this)) {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
            }
            updateTile()
            return
        }
        // 开启小球
        FloatingRecognizeService.start(this)
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val running = FloatingRecognizeService.isRunning
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = if (running) "点按关闭悬浮小球" else "点按唤起悬浮小球"
        tile.updateTile()
    }
}
