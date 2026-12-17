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
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.animation.doOnEnd
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.multirecognize.app.MainActivity
import com.multirecognize.app.audio.AudioRecorder
import com.multirecognize.app.data.PlatformLink
import com.multirecognize.app.data.RecognitionHistory
import com.multirecognize.app.data.RecognitionResult
import com.multirecognize.app.recognition.MultiRecognizer
import com.multirecognize.app.recognition.RecognitionConfig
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
import kotlin.math.max

/**
 * 悬浮识曲服务：在前台显示一个可拖动的悬浮气泡。
 *
 * 气泡交互：
 *  - 点击：录音中→提前停止并识别；面板展开→收起；空闲→开始录音
 *  - 长按：退出悬浮窗
 *  - 拖动：任意位置（限制在屏幕内）
 */
class FloatingRecognizeService : Service() {

    companion object {
        private const val NOTIF_CHANNEL = "float_channel"
        private const val NOTIF_ID = 1001
        private const val RECORD_SECONDS = 8

        private val _running = MutableStateFlow(false)

        /** 是否正在运行（供 UI 开关/磁贴读取） */
        val running: StateFlow<Boolean> = _running.asStateFlow()

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            val intent = Intent(context, FloatingRecognizeService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingRecognizeService::class.java)
            context.startService(intent)
            context.stopService(intent)
        }
    }

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: android.content.SharedPreferences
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
        prefs = getSharedPreferences("multi_song_prefs", Context.MODE_PRIVATE)
        createChannel()
        startAsForeground()
        showBubble()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        isRunning = false
        _running.value = false
        scope.cancel()
        recordJob?.cancel()
        pulseAnimator?.cancel()
        recorder?.stop()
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
            Intent(this, FloatingRecognizeService::class.java).setAction("stop"),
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
            val savedX = prefs.getInt("float_x", -1)
            val savedY = prefs.getInt("float_y", -1)
            x = if (savedX >= 0) savedX.coerceIn(0, screenWidth() - size) else screenWidth() - size - dp(16)
            y = if (savedY >= 0) savedY.coerceIn(0, screenHeight() - size) else screenHeight() / 3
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
                if (!dragMoved && (kotlin.math.abs(dx) > touchSlop || kotlin.math.abs(dy) > touchSlop)) {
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
        val targetX = if (centerX < screenWidth() / 2) 0 else screenWidth() - vw
        val startX = params.x
        if (startX == targetX) {
            savePosition(startX, params.y)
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
            doOnEnd { savePosition(params.x, params.y) }
            start()
        }
    }

    /** 记录小球位置 */
    private fun savePosition(x: Int, y: Int) {
        prefs.edit()
            .putInt("float_x", x)
            .putInt("float_y", y)
            .apply()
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
            finalizeRecording(buildConfig())
        }
    }

    /** 提前停止并识别（点击气泡时） */
    private fun stopAndRecognize() {
        recordJob?.cancel()
        recordJob = null
        finalizeRecording(buildConfig())
    }

    /** 读取所有识别引擎的配置。 */
    private fun buildConfig(): RecognitionConfig = RecognitionConfig(
        audioTagKey = prefs.getString("audiotag_api_key", "") ?: "",
        auddToken = prefs.getString("audd_api_token", "") ?: "",
        acrCloudHost = prefs.getString("acrcloud_host", "") ?: "",
        acrCloudAccessKey = prefs.getString("acrcloud_access_key", "") ?: "",
        acrCloudAccessSecret = prefs.getString("acrcloud_access_secret", "") ?: "",
        enableAudioTag = prefs.getBoolean("enable_audiotag", true),
        enableNetease = prefs.getBoolean("enable_netease", true),
        enableKugou = prefs.getBoolean("enable_kugou", true),
        enableShazam = prefs.getBoolean("enable_shazam", true),
        enableAudd = prefs.getBoolean("enable_audd", true),
        enableAcrCloud = prefs.getBoolean("enable_acrcloud", true),
        parallelMode = prefs.getBoolean("parallel_mode", false),
    )

    /** 停止录音并上传识别 */
    private fun finalizeRecording(config: RecognitionConfig) {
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

        val width = dp(300)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(16))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(0xF2292A36.toInt())
            }
        }

        // 顶部：标题 + 收起(—) + 关闭(✕)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = result?.title ?: "悬浮识曲"
            textSize = 18f
            setTextColor(0xFFF5F3FF.toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        header.addView(title)
        header.addView(panelButton("—") { hidePanel() })
        header.addView(panelButton("✕") { hidePanel() })
        root.addView(header)

        // 歌手
        val artist = TextView(this).apply {
            text = result?.artist ?: ""
            textSize = 14f
            setTextColor(0xFF80CBC4.toInt())
            setPadding(0, dp(4), 0, 0)
        }
        root.addView(artist)

        // 状态文本
        val statusText = TextView(this).apply {
            text = status ?: "识别结果"
            textSize = 13f
            setTextColor(0xFF9996A8.toInt())
            setPadding(0, dp(6), 0, dp(6))
        }
        root.addView(statusText)

        // 平台按钮（2 列网格，避免 15 个竖排太长）
        val platformsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, 0)
        }
        platforms.chunked(2).forEach { rowLinks ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                lp.topMargin = dp(6)
                layoutParams = lp
            }
            rowLinks.forEach { link ->
                val btn = platformButton(link)
                if (row.childCount > 0) {
                    (btn.layoutParams as LinearLayout.LayoutParams).marginStart = dp(8)
                }
                row.addView(btn)
            }
            if (rowLinks.size == 1) {
                row.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f))
            }
            platformsBox.addView(row)
        }
        root.addView(platformsBox)

        // 提示
        val hint = TextView(this).apply {
            text = "点气泡收起 · 长按气泡退出悬浮窗"
            textSize = 11f
            setTextColor(0xFF777486.toInt())
            setPadding(0, dp(10), 0, 0)
        }
        root.addView(hint)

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

    /** 面板顶部小按钮 */
    private fun panelButton(text: String, onClick: () -> Unit): TextView {
        val tv = TextView(this).apply {
            this.text = text
            textSize = 16f
            setTextColor(0xFF9996A8.toInt())
            setPadding(dp(10), dp(2), dp(10), dp(2))
            setOnClickListener { onClick() }
        }
        return tv
    }

    private fun platformButton(link: PlatformLink): TextView {
        val tv = TextView(this).apply {
            text = "● ${link.name}"
            textSize = 13f
            setTextColor(0xFFE9E1FF.toInt())
            setPadding(dp(10), dp(9), dp(10), dp(9))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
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
            setOnClickListener {
                try {
                    val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link.url))
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(intent)
                } catch (_: Exception) {
                }
            }
        }
        return tv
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
