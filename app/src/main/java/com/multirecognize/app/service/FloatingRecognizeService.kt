package com.multirecognize.app.service

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.animation.doOnEnd
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.multirecognize.app.MainActivity
import com.multirecognize.app.audio.AudioRecorder
import com.multirecognize.app.data.PlatformLink
import com.multirecognize.app.data.RecognitionHistory
import com.multirecognize.app.data.RecognitionResult
import com.multirecognize.app.data.SettingsStore
import com.multirecognize.app.recognition.MultiRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

/**
 * 悬浮识曲服务：在前台显示一个可拖动的悬浮气泡。
 *
 * 气泡交互：
 *  - 点击：录音中→提前停止并识别；面板展开→收起；空闲→开始录音
 *  - 长按：退出悬浮窗
 *  - 拖动：任意位置（限制在屏幕内，松手吸附左右边缘）
 *
 * 结果面板由 [FloatingPanelBuilder] 构建，服务只负责窗口管理与业务流程。
 */
class FloatingRecognizeService : Service() {

    companion object {
        private const val NOTIF_CHANNEL = "float_channel"
        private const val NOTIF_ID = 1001
        private const val RECORD_SECONDS = 8
        private const val ACTION_STOP = "com.multirecognize.app.action.STOP_FLOAT"

        private val _running = MutableStateFlow(false)

        /** 是否正在运行（供 UI 开关/磁贴读取） */
        val running: StateFlow<Boolean> = _running.asStateFlow()

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            try {
                val intent = Intent(context, FloatingRecognizeService::class.java)
                context.startForegroundService(intent)
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, FloatingRecognizeService::class.java))
            } catch (_: Exception) {
            }
        }
    }

    private lateinit var windowManager: WindowManager
    private lateinit var panelBuilder: FloatingPanelBuilder
    private var bubble: View? = null
    private var panel: View? = null
    private var bubbleText: TextView? = null
    private var recorder: AudioRecorder? = null
    private var recordJob: Job? = null
    private var pulseAnimator: ObjectAnimator? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    // 拖动手势状态
    private var dragInitialX = 0
    private var dragInitialY = 0
    private var dragTouchX = 0f
    private var dragTouchY = 0f
    private var dragMoved = false

    /** 系统触摸阈值（用于区分点击与拖动）。 */
    private val touchSlop: Int
        get() = ViewConfiguration.get(this).scaledTouchSlop

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        _running.value = true
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        panelBuilder = FloatingPanelBuilder(this)
        createChannel()
        startAsForeground()
        showBubble()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        _running.value = false
        SettingsStore.saveFloatEnabled(this, false)
        scope.cancel()
        recordJob?.cancel()
        pulseAnimator?.cancel()
        try {
            recorder?.stop()
        } catch (_: Exception) {
        }
        recorder = null
        removeView(bubble); bubble = null
        removeView(panel); panel = null
        try {
            RecognizeTileService.refresh(this)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    /* ---------------- 前台通知 ---------------- */

    private fun startAsForeground() {
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun createChannel() {
        val mgr = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            NOTIF_CHANNEL, "悬浮识曲", NotificationManager.IMPORTANCE_LOW
        ).apply { setShowBadge(false) }
        mgr.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, FloatingRecognizeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, NOTIF_CHANNEL)
            .setContentTitle("悬浮识曲运行中")
            .setContentText("点气泡识曲/收起 · 长按气泡退出")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(openApp)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "退出", stopIntent)
            .setOngoing(true)
            .build()
    }

    /* ---------------- 悬浮气泡 ---------------- */

    private fun showBubble() {
        val size = dp(54)
        val bubble = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
        }
        val circle = TextView(this).apply {
            text = "🎵"
            textSize = 22f
            gravity = Gravity.CENTER
            background = bubbleGradient()
        }
        bubble.addView(circle, FrameLayout.LayoutParams(size, size))
        bubbleText = circle

        val params = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // 恢复上次记录的位置（吸附后保存），首次使用默认在右侧中部
            val saved = SettingsStore.loadBubblePosition(this@FloatingRecognizeService)
            x = if (saved != null) saved.first.coerceIn(0, max(0, screenWidth() - size))
            else max(0, screenWidth() - size - dp(16))
            y = if (saved != null) saved.second.coerceIn(0, max(0, screenHeight() - size))
            else screenHeight() / 3
        }

        bubble.setOnTouchListener { _, event -> handleDrag(event, params, bubble) }
        bubble.setOnClickListener {
            when {
                recorder != null -> stopAndRecognize()   // 录音中 → 提前停止并识别
                panel != null -> hidePanel()             // 面板展开 → 收起
                else -> startRecording()                 // 空闲 → 开始录音
            }
        }
        bubble.setOnLongClickListener { stopSelf(); true }

        windowManager.addView(bubble, params)
        this.bubble = bubble
    }

    private fun bubbleGradient() = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColors(intArrayOf(0xFFA78BFA.toInt(), 0xFF8B6FE8.toInt()))
        orientation = GradientDrawable.Orientation.TL_BR
    }

    private fun recordingGradient() = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColors(intArrayOf(0xFFF28B82.toInt(), 0xFFE57373.toInt()))
        orientation = GradientDrawable.Orientation.TL_BR
    }

    /** 录音中：气泡变红 + 脉冲动画 */
    private fun setBubbleRecording() {
        bubbleText?.background = recordingGradient()
        bubble?.let { b ->
            pulseAnimator?.cancel()
            pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(
                b,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.15f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.15f)
            ).apply {
                duration = 500
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                interpolator = LinearInterpolator()
                start()
            }
        }
    }

    /** 恢复气泡到待机态 */
    private fun resetBubble() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        bubble?.scaleX = 1f
        bubble?.scaleY = 1f
        bubbleText?.text = "🎵"
        bubbleText?.background = bubbleGradient()
    }

    /** 统一处理拖动 + 点击（区分 tap 与 drag，并限制在屏幕内）。 */
    private fun handleDrag(event: MotionEvent, params: WindowManager.LayoutParams, view: View): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                dragInitialX = params.x
                dragInitialY = params.y
                dragTouchX = event.rawX
                dragTouchY = event.rawY
                dragMoved = false
                // 按压反馈（仅气泡，面板不缩放）
                if (view === bubble) {
                    view.animate().scaleX(0.88f).scaleY(0.88f).setDuration(80).start()
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = (event.rawX - dragTouchX).toInt()
                val dy = (event.rawY - dragTouchY).toInt()
                // 用系统触摸阈值判定拖动，避免点击误判
                if (!dragMoved && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                    dragMoved = true
                }
                if (dragMoved) {
                    val vw = if (view.width > 0) view.width else params.width
                    val vh = if (view.height > 0) view.height else params.height
                    params.x = (dragInitialX + dx).coerceIn(0, max(0, screenWidth() - vw))
                    params.y = (dragInitialY + dy).coerceIn(0, max(0, screenHeight() - vh))
                    try {
                        windowManager.updateViewLayout(view, params)
                    } catch (_: Exception) {
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                if (view === bubble) {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                }
                if (dragMoved) {
                    // 拖动结束 → 自动吸附屏幕边缘并记录位置；消费事件避免误触点击
                    snapToEdge(params, view)
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (view === bubble) {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                }
            }
        }
        return false
    }

    /** 吸附到最近的屏幕边缘（左/右） */
    private fun snapToEdge(params: WindowManager.LayoutParams, view: View) {
        val vw = if (view.width > 0) view.width else params.width
        val centerX = params.x + vw / 2
        val targetX = if (centerX < screenWidth() / 2) 0 else max(0, screenWidth() - vw)
        val startX = params.x
        if (startX == targetX) {
            SettingsStore.saveBubblePosition(this, startX, params.y)
            return
        }
        ValueAnimator.ofInt(startX, targetX).apply {
            duration = 200
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                try {
                    windowManager.updateViewLayout(view, params)
                } catch (_: Exception) {
                }
            }
            doOnEnd { SettingsStore.saveBubblePosition(this@FloatingRecognizeService, params.x, params.y) }
            start()
        }
    }

    /* ---------------- 录音 & 识别 ---------------- */

    private fun startRecording() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            showPanel(null, "需要麦克风权限，请先打开 App 允许", emptyList())
            return
        }
        if (recorder == null) recorder = AudioRecorder(this)
        val r = recorder ?: return
        try {
            r.start()
        } catch (e: Exception) {
            recorder = null
            showPanel(null, "无法启动录音：${e.message ?: ""}", emptyList())
            return
        }
        showPanel(null, "正在聆听… 点气泡可提前停止", emptyList())
        setBubbleRecording()
        recordJob = scope.launch {
            for (i in RECORD_SECONDS downTo 1) {
                bubbleText?.text = i.toString()
                delay(1000)
            }
            finalizeRecording()
        }
    }

    /** 提前停止并识别（点击气泡时） */
    private fun stopAndRecognize() {
        recordJob?.cancel()
        recordJob = null
        finalizeRecording()
    }

    /** 停止录音并上传识别 */
    private fun finalizeRecording() {
        val r = recorder ?: return
        recorder = null
        resetBubble()
        val audio = try {
            r.stop()
        } catch (_: Exception) {
            null
        }
        if (audio == null || audio.length() == 0L) {
            showPanel(null, "录音失败，请重试", emptyList())
            return
        }
        showPanel(null, "正在识别…", emptyList())
        scope.launch {
            try {
                val config = SettingsStore.loadConfig(this@FloatingRecognizeService)
                val result = MultiRecognizer.recognize(audio, config, this@FloatingRecognizeService)
                RecognitionHistory.add(this@FloatingRecognizeService, result)
                showPanel(result, null, result.platforms)
            } catch (e: Exception) {
                showPanel(null, "识别失败：${e.message ?: ""}", emptyList())
            } finally {
                try {
                    audio.delete()
                } catch (_: Exception) {
                }
            }
        }
    }

    /* ---------------- 结果面板 ---------------- */

    private fun showPanel(
        result: RecognitionResult?,
        status: String?,
        platforms: List<PlatformLink>
    ) {
        hidePanel()

        val root = panelBuilder.build(
            result = result,
            status = status,
            platforms = platforms,
            onCollapse = { hidePanel() },
            onClose = { hidePanel() },
            onOpenLink = { link -> openLink(link) }
        )

        val width = dp(300)
        val params = WindowManager.LayoutParams(
            width,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(20)
            y = dp(120)
        }
        root.setOnTouchListener { _, event -> handleDrag(event, params, root) }
        root.alpha = 0f
        root.scaleX = 0.94f
        root.scaleY = 0.94f
        windowManager.addView(root, params)
        root.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(180)
            .setInterpolator(DecelerateInterpolator())
            .start()
        panel = root
        // 面板在上层，弱化小球，但仍可点它收起
        bubble?.alpha = 0.5f
    }

    private fun hidePanel() {
        removeView(panel)
        panel = null
        bubble?.alpha = 1f
    }

    private fun openLink(link: PlatformLink) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link.url))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } catch (_: Exception) {
        }
    }

    /* ---------------- 工具 ---------------- */

    private fun removeView(v: View?) {
        if (v != null) {
            try {
                windowManager.removeView(v)
            } catch (_: Exception) {
            }
        }
    }

    private fun screenWidth(): Int = windowManager.currentWindowMetrics.bounds.width()

    private fun screenHeight(): Int = windowManager.currentWindowMetrics.bounds.height()

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
