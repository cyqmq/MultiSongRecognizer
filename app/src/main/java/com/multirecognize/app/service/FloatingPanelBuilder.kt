package com.multirecognize.app.service

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.multirecognize.app.data.PlatformLink
import com.multirecognize.app.data.RecognitionResult

/**
 * 悬浮窗结果面板构建器（纯视图构建，不含业务逻辑）。
 *
 * 负责把「识别结果 / 状态文案 / 平台按钮」渲染成 XML 视图，
 * 窗口管理、拖拽与显隐动画由 [FloatingRecognizeService] 负责。
 */
class FloatingPanelBuilder(private val context: Context) {

    fun build(
        result: RecognitionResult?,
        status: String?,
        platforms: List<PlatformLink>,
        onCollapse: () -> Unit,
        onClose: () -> Unit,
        onOpenLink: (PlatformLink) -> Unit
    ): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(16))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(0xF2292A36.toInt())
            }
        }

        // 顶部：标题 + 收起(—) + 关闭(✕)
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(context).apply {
            text = result?.title ?: "悬浮识曲"
            textSize = 18f
            setTextColor(0xFFF5F3FF.toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(panelButton("—", onCollapse))
        header.addView(panelButton("✕", onClose))
        root.addView(header)

        // 歌手
        root.addView(TextView(context).apply {
            text = result?.artist ?: ""
            textSize = 14f
            setTextColor(0xFF80CBC4.toInt())
            setPadding(0, dp(4), 0, 0)
        })

        // 状态文本
        root.addView(TextView(context).apply {
            text = status ?: "识别结果"
            textSize = 13f
            setTextColor(0xFF9996A8.toInt())
            setPadding(0, dp(6), 0, dp(6))
        })

        // 平台按钮（2 列网格，避免 15 个竖排太长）
        val platformsBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, 0)
        }
        platforms.chunked(2).forEach { rowLinks ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                lp.topMargin = dp(6)
                layoutParams = lp
            }
            rowLinks.forEach { link ->
                val btn = platformButton(link, onOpenLink)
                if (row.childCount > 0) {
                    (btn.layoutParams as LinearLayout.LayoutParams).marginStart = dp(8)
                }
                row.addView(btn)
            }
            if (rowLinks.size == 1) {
                row.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
            }
            platformsBox.addView(row)
        }
        root.addView(platformsBox)

        // 提示
        root.addView(TextView(context).apply {
            text = "点气泡收起 · 长按气泡退出悬浮窗"
            textSize = 11f
            setTextColor(0xFF777486.toInt())
            setPadding(0, dp(10), 0, 0)
        })

        return root
    }

    /** 面板顶部小按钮 */
    private fun panelButton(text: String, onClick: () -> Unit): TextView =
        TextView(context).apply {
            this.text = text
            textSize = 16f
            setTextColor(0xFF9996A8.toInt())
            setPadding(dp(10), dp(2), dp(10), dp(2))
            setOnClickListener { onClick() }
        }

    private fun platformButton(link: PlatformLink, onOpenLink: (PlatformLink) -> Unit): TextView =
        TextView(context).apply {
            text = "● ${link.name}"
            textSize = 13f
            setTextColor(0xFFE9E1FF.toInt())
            setPadding(dp(10), dp(9), dp(10), dp(9))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(0xFF3A3157.toInt())
            }
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
            setOnClickListener { onOpenLink(link) }
        }

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
