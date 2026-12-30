package com.example.mikasa.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.mikasa.MainActivity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlin.math.abs

enum class LiveCallControlEvent {
    TOGGLE_MUTE,
    END_CALL,
}

object LiveCallEventBus {
    private val _events = MutableSharedFlow<LiveCallControlEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<LiveCallControlEvent> = _events.asSharedFlow()

    fun emit(event: LiveCallControlEvent) {
        _events.tryEmit(event)
    }
}

class LiveCallForegroundService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayRoot: LinearLayout? = null
    private var overlayPhaseText: TextView? = null
    private var overlaySubtitleText: TextView? = null
    private var overlayDotView: View? = null
    private var overlayMuteBtn: TextView? = null
    private var overlayParams: WindowManager.LayoutParams? = null

    private var currentPhase: String = "Listening"
    private var currentSubtitle: String = "Live call active"
    private var currentMuted: Boolean = false
    private var showOverlay: Boolean = true

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                currentPhase = intent.getStringExtra(EXTRA_PHASE) ?: "Listening"
                currentSubtitle = intent.getStringExtra(EXTRA_SUBTITLE) ?: "Listening…"
                currentMuted = intent.getBooleanExtra(EXTRA_MUTED, false)
                showOverlay = intent.getBooleanExtra(EXTRA_SHOW_OVERLAY, true)
                startInForeground()
                syncOverlay()
            }
            ACTION_UPDATE -> {
                intent.getStringExtra(EXTRA_PHASE)?.let { currentPhase = it }
                intent.getStringExtra(EXTRA_SUBTITLE)?.let { currentSubtitle = it }
                if (intent.hasExtra(EXTRA_MUTED)) {
                    currentMuted = intent.getBooleanExtra(EXTRA_MUTED, false)
                }
                if (intent.hasExtra(EXTRA_SHOW_OVERLAY)) {
                    showOverlay = intent.getBooleanExtra(EXTRA_SHOW_OVERLAY, true)
                }
                updateNotification()
                syncOverlay()
            }
            ACTION_TOGGLE_MUTE -> {
                LiveCallEventBus.emit(LiveCallControlEvent.TOGGLE_MUTE)
            }
            ACTION_END -> {
                LiveCallEventBus.emit(LiveCallControlEvent.END_CALL)
                removeOverlay()
                stopSelfSafe()
            }
            ACTION_STOP_ONLY -> {
                removeOverlay()
                stopSelfSafe()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        removeOverlay()
        super.onDestroy()
    }

    private fun startInForeground() {
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to enter microphone foreground mode; showing regular notification", e)
            runCatching {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun updateNotification() {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(NOTIFICATION_ID, buildNotification())
        }
    }

    private fun stopSelfSafe() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        stopSelf()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val existing = nm.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Live Voice Call",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Persistent status and controls while a Mikasa live voice call is active."
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val contentPending = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val muteIntent = Intent(this, LiveCallForegroundService::class.java).apply {
            action = ACTION_TOGGLE_MUTE
        }
        val mutePending = PendingIntent.getService(
            this,
            101,
            muteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val endIntent = Intent(this, LiveCallForegroundService::class.java).apply {
            action = ACTION_END
        }
        val endPending = PendingIntent.getService(
            this,
            102,
            endIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = "Mikasa Live Call · $currentPhase"
        val body = currentSubtitle.ifBlank { "Voice call active" }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPending)
            .addAction(0, if (currentMuted) "Unmute" else "Mute", mutePending)
            .addAction(0, "End", endPending)
            .build()
    }

    private fun syncOverlay() {
        if (!showOverlay || !canDrawOverlay(this)) {
            removeOverlay()
            return
        }
        if (overlayRoot == null) {
            createOverlay()
        }
        overlayPhaseText?.text = currentPhase
        overlaySubtitleText?.text = currentSubtitle.ifBlank { "Listening…" }
        overlayMuteBtn?.text = if (currentMuted) "Unmute" else "Mute"
        overlayDotView?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(
                when {
                    currentMuted -> Color.parseColor("#A39E94")
                    currentPhase.equals("Speaking", ignoreCase = true) -> Color.parseColor("#8EAE86")
                    currentPhase.equals("Thinking", ignoreCase = true) -> Color.parseColor("#C4A574")
                    else -> Color.parseColor("#C5363A")
                }
            )
        }
    }

    private fun createOverlay() {
        val wm = windowManager ?: return
        try {
            val dp = resources.displayMetrics.density
            val root = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (10 * dp).toInt())
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#EA141416"))
                    cornerRadius = 18 * dp
                    setStroke((1 * dp).toInt().coerceAtLeast(1), Color.parseColor("#383632"))
                }
                elevation = 10 * dp
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val dot = View(this).apply {
                val size = (8 * dp).toInt()
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginEnd = (8 * dp).toInt()
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#C5363A"))
                }
            }

            val phaseText = TextView(this).apply {
                text = currentPhase
                setTextColor(Color.parseColor("#A39E94"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val muteBtn = TextView(this).apply {
                text = if (currentMuted) "Unmute" else "Mute"
                setTextColor(Color.parseColor("#F4F1EA"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding((10 * dp).toInt(), (4 * dp).toInt(), (10 * dp).toInt(), (4 * dp).toInt())
                setOnClickListener { LiveCallEventBus.emit(LiveCallControlEvent.TOGGLE_MUTE) }
            }

            val endBtn = TextView(this).apply {
                text = "End"
                setTextColor(Color.parseColor("#C5363A"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding((10 * dp).toInt(), (4 * dp).toInt(), (2 * dp).toInt(), (4 * dp).toInt())
                setOnClickListener { LiveCallEventBus.emit(LiveCallControlEvent.END_CALL) }
            }

            topRow.addView(dot)
            topRow.addView(phaseText)
            topRow.addView(muteBtn)
            topRow.addView(endBtn)

            val subtitleText = TextView(this).apply {
                text = currentSubtitle
                setTextColor(Color.parseColor("#F4F1EA"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, (4 * dp).toInt(), 0, 0)
            }

            root.addView(topRow)
            root.addView(subtitleText)

            val widthPx = (resources.displayMetrics.widthPixels * 0.86f).toInt().coerceAtMost((360 * dp).toInt())
            val params = WindowManager.LayoutParams(
                widthPx,
                WindowManager.LayoutParams.WRAP_CONTENT,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                },
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = 0
                y = (72 * dp).toInt()
            }

            // Allow dragging the floating subtitle bar anywhere vertically/horizontally
            var startX = 0
            var startY = 0
            var touchX = 0f
            var touchY = 0f
            var moved = false
            root.setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = params.x
                        startY = params.y
                        touchX = event.rawX
                        touchY = event.rawY
                        moved = false
                        false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - touchX).toInt()
                        val dy = (event.rawY - touchY).toInt()
                        if (abs(dx) > 8 || abs(dy) > 8) moved = true
                        params.x = startX + dx
                        params.y = (startY + dy).coerceAtLeast(24)
                        runCatching { wm.updateViewLayout(root, params) }
                        moved
                    }
                    MotionEvent.ACTION_UP -> moved
                    else -> false
                }
            }

            wm.addView(root, params)
            overlayRoot = root
            overlayPhaseText = phaseText
            overlaySubtitleText = subtitleText
            overlayDotView = dot
            overlayMuteBtn = muteBtn
            overlayParams = params
        } catch (e: Exception) {
            Log.w(TAG, "Unable to attach floating subtitles overlay", e)
            overlayRoot = null
        }
    }

    private fun removeOverlay() {
        val view = overlayRoot ?: return
        runCatching { windowManager?.removeView(view) }
        overlayRoot = null
        overlayPhaseText = null
        overlaySubtitleText = null
        overlayDotView = null
        overlayMuteBtn = null
        overlayParams = null
    }

    companion object {
        private const val TAG = "LiveCallService"
        private const val CHANNEL_ID = "mikasa_live_call"
        private const val NOTIFICATION_ID = 2001

        private const val ACTION_START = "com.example.mikasa.action.LIVE_CALL_START"
        private const val ACTION_UPDATE = "com.example.mikasa.action.LIVE_CALL_UPDATE"
        private const val ACTION_TOGGLE_MUTE = "com.example.mikasa.action.LIVE_CALL_TOGGLE_MUTE"
        private const val ACTION_END = "com.example.mikasa.action.LIVE_CALL_END"
        private const val ACTION_STOP_ONLY = "com.example.mikasa.action.LIVE_CALL_STOP_ONLY"

        private const val EXTRA_PHASE = "extra_phase"
        private const val EXTRA_SUBTITLE = "extra_subtitle"
        private const val EXTRA_MUTED = "extra_muted"
        private const val EXTRA_SHOW_OVERLAY = "extra_show_overlay"

        fun canDrawOverlay(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
            } else {
                true
            }
        }

        fun openOverlayPermissionSettings(context: Context): Boolean {
            return try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (e: Exception) {
                Log.w(TAG, "Failed opening overlay permission screen", e)
                false
            }
        }

        fun start(
            context: Context,
            phase: String,
            subtitle: String,
            muted: Boolean,
            showOverlay: Boolean,
        ) {
            val intent = Intent(context, LiveCallForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PHASE, phase)
                putExtra(EXTRA_SUBTITLE, subtitle)
                putExtra(EXTRA_MUTED, muted)
                putExtra(EXTRA_SHOW_OVERLAY, showOverlay)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure { e ->
                Log.w(TAG, "startForegroundService failed", e)
            }
        }

        fun update(
            context: Context,
            phase: String,
            subtitle: String,
            muted: Boolean,
            showOverlay: Boolean,
        ) {
            val intent = Intent(context, LiveCallForegroundService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_PHASE, phase)
                putExtra(EXTRA_SUBTITLE, subtitle)
                putExtra(EXTRA_MUTED, muted)
                putExtra(EXTRA_SHOW_OVERLAY, showOverlay)
            }
            runCatching {
                context.startService(intent)
            }.onFailure { e ->
                Log.w(TAG, "Unable to update LiveCallForegroundService", e)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, LiveCallForegroundService::class.java).apply {
                action = ACTION_STOP_ONLY
            }
            runCatching {
                context.startService(intent)
            }
        }
    }
}
