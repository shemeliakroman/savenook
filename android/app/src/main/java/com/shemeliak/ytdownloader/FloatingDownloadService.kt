package com.shemeliak.ytdownloader

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlin.math.abs

/**
 * Floating 1-Click SaveNook overlay button displayed cleanly over YouTube / TikTok / Instagram / Chrome.
 * - Draggable with smooth edge-snapping and saved vertical position
 * - Auto-hides cleanly in landscape fullscreen video (configurable)
 * - Long-press to turn off quickly; tapping runs 1-Click URL capture -> QuickShare or instant download!
 */
class FloatingDownloadService : Service() {

    companion object {
        const val ACTION_START = "com.shemeliak.ytdownloader.FLOATING_START"
        const val ACTION_STOP = "com.shemeliak.ytdownloader.FLOATING_STOP"
        const val ACTION_REFRESH = "com.shemeliak.ytdownloader.FLOATING_REFRESH"
        private const val CHANNEL_ID = "savenook_floating"
        private const val NOTIF_ID = 4401

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val i = Intent(context.applicationContext, FloatingDownloadService::class.java).apply {
                action = ACTION_START
            }
            runCatching { ContextCompat.startForegroundService(context.applicationContext, i) }
        }

        fun stop(context: Context) {
            val i = Intent(context.applicationContext, FloatingDownloadService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.applicationContext.stopService(i) }
        }
    }

    private var wm: WindowManager? = null
    private var bubbleView: FrameLayout? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var busyCapturing = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        ensureChannel()
        startForeground(NOTIF_ID, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
                    .edit().putBoolean("floating_btn_enabled", false).apply()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REFRESH -> {
                removeBubble()
                if (Settings.canDrawOverlays(this)) showBubble() else stopSelf()
            }
            else -> {
                if (!Settings.canDrawOverlays(this)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (bubbleView == null) showBubble()
                updateVisibilityForOrientation(resources.configuration.orientation)
            }
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateVisibilityForOrientation(newConfig.orientation)
    }

    private fun updateVisibilityForOrientation(orientation: Int) {
        val prefs = getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
        val autoHide = prefs.getBoolean("floating_btn_autohide", true)
        val isLand = orientation == Configuration.ORIENTATION_LANDSCAPE
        bubbleView?.visibility = if (autoHide && isLand) View.GONE else View.VISIBLE
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "SaveNook 1-Click Button", NotificationManager.IMPORTANCE_MIN).apply {
                        setShowBadge(false)
                    }
                )
            }
        }
    }

    private fun buildNotification(): Notification {
        val prefs = getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
        val langPref = prefs.getString("lang", I18n.LANG_AUTO) ?: I18n.LANG_AUTO
        val lang = if (langPref == I18n.LANG_AUTO) I18n.detectLang() else langPref
        val openPi = PendingIntent.getActivity(
            this,
            4402,
            Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopPi = PendingIntent.getService(
            this,
            4403,
            Intent(this, FloatingDownloadService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_preview_classic)
            .setContentTitle(I18n.tr(lang, "float_btn_title"))
            .setContentText(I18n.tr(lang, "float_btn_sub"))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openPi)
            .addAction(0, I18n.tr(lang, "float_btn_hide"), stopPi)
            .build()
    }

    private fun showBubble() {
        val density = resources.displayMetrics.density
        val sizePx = (52 * density).toInt()
        val padPx = (6 * density).toInt()
        val prefs = getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
        val iconId = prefs.getString("icon", "classic") ?: "classic"
        val uiShape = prefs.getString("ui_shape", "rounded") ?: "rounded"
        val themeId = prefs.getString("theme", "dark") ?: "dark"
        val pal = ThemeSystem.resolvePalette(this, themeId)
        val accentArgb = Color.argb(
            235,
            (pal.accent.red * 255).toInt(),
            (pal.accent.green * 255).toInt(),
            (pal.accent.blue * 255).toInt(),
        )
        val bgArgb = Color.argb(215, 18, 18, 24)

        val container = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = if (uiShape == "square") 6f * density else 18f * density
                setColor(bgArgb)
                setStroke((2f * density).toInt(), accentArgb)
            }
            alpha = 0.86f
            elevation = 10f * density
            setPadding(padPx, padPx, padPx, padPx)
        }

        val iconRes = when (iconId) {
            "amoled" -> R.drawable.ic_preview_amoled
            "violet" -> R.drawable.ic_preview_violet
            "emerald" -> R.drawable.ic_preview_emerald
            "ocean" -> R.drawable.ic_preview_ocean
            "sunset" -> R.drawable.ic_preview_sunset
            "light" -> R.drawable.ic_preview_light
            else -> R.drawable.ic_preview_classic
        }
        val iv = ImageView(this).apply {
            setImageResource(iconRes)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        container.addView(iv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val savedX = prefs.getInt("float_btn_x", screenW - sizePx - (10 * density).toInt())
        val savedY = prefs.getInt("float_btn_y", (screenH * 0.42f).toInt())

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = savedX.coerceIn(0, (screenW - sizePx).coerceAtLeast(0))
            y = savedY.coerceIn((48 * density).toInt(), (screenH - sizePx - (64 * density).toInt()).coerceAtLeast(48))
        }

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        var downTime = 0L

        container.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    downTime = System.currentTimeMillis()
                    v.animate().scaleX(1.08f).scaleY(1.08f).alpha(1f).setDuration(90).start()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (abs(dx) > 10 * density || abs(dy) > 10 * density) moved = true
                    if (moved) {
                        val curW = resources.displayMetrics.widthPixels
                        val curH = resources.displayMetrics.heightPixels
                        params.x = (startX + dx).toInt().coerceIn(0, (curW - sizePx).coerceAtLeast(0))
                        params.y = (startY + dy).toInt().coerceIn((36 * density).toInt(), (curH - sizePx - (40 * density).toInt()).coerceAtLeast(36))
                        runCatching { wm?.updateViewLayout(v, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).alpha(0.86f).setDuration(120).start()
                    val elapsed = System.currentTimeMillis() - downTime
                    if (!moved && ev.actionMasked == MotionEvent.ACTION_UP) {
                        if (elapsed >= 650L) {
                            // Long press hides the floating button cleanly
                            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            val langPref = prefs.getString("lang", I18n.LANG_AUTO) ?: I18n.LANG_AUTO
                            val lang = if (langPref == I18n.LANG_AUTO) I18n.detectLang() else langPref
                            Toast.makeText(applicationContext, I18n.tr(lang, "float_btn_hidden"), Toast.LENGTH_SHORT).show()
                            prefs.edit().putBoolean("floating_btn_enabled", false).apply()
                            stopSelf()
                        } else {
                            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            onBubbleTapped()
                        }
                    } else {
                        // Snap cleanly to left or right edge
                        val curW = resources.displayMetrics.widthPixels
                        val margin = (8 * density).toInt()
                        val targetX = if (params.x + sizePx / 2 < curW / 2) margin else (curW - sizePx - margin).coerceAtLeast(0)
                        val fromX = params.x
                        ValueAnimator.ofInt(fromX, targetX).apply {
                            duration = 200L
                            interpolator = DecelerateInterpolator()
                            addUpdateListener { anim ->
                                params.x = anim.animatedValue as Int
                                runCatching { wm?.updateViewLayout(v, params) }
                            }
                            start()
                        }
                        prefs.edit().putInt("float_btn_x", targetX).putInt("float_btn_y", params.y).apply()
                    }
                    true
                }
                else -> false
            }
        }

        bubbleView = container
        bubbleParams = params
        runCatching { wm?.addView(container, params) }
    }

    private fun onBubbleTapped() {
        if (busyCapturing) return
        busyCapturing = true
        bubbleView?.animate()?.scaleX(0.86f)?.scaleY(0.86f)?.setDuration(80)?.withEndAction {
            bubbleView?.animate()?.scaleX(1f)?.scaleY(1f)?.setDuration(110)?.start()
        }?.start()

        val prefs = getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
        val actionMode = prefs.getString("floating_btn_action", "sheet") ?: "sheet" // sheet | audio | video
        val a11y = OneClickAccessibilityService.instance

        if (a11y != null) {
            a11y.triggerOneClickCapture { directUrl, _ ->
                busyCapturing = false
                launchQuickCapture(directUrl, actionMode)
            }
        } else {
            busyCapturing = false
            launchQuickCapture(null, actionMode)
        }
    }

    private fun launchQuickCapture(directUrl: String?, actionMode: String) {
        val intent = Intent(applicationContext, QuickShareActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!directUrl.isNullOrBlank()) {
                putExtra(Intent.EXTRA_TEXT, directUrl)
            } else {
                putExtra(QuickShareActivity.EXTRA_READ_CLIPBOARD, true)
            }
            if (actionMode == "audio" || actionMode == "video") {
                putExtra(QuickShareActivity.EXTRA_INSTANT_MODE, actionMode)
            }
        }
        runCatching { startActivity(intent) }
    }

    private fun removeBubble() {
        bubbleView?.let { v ->
            runCatching { wm?.removeView(v) }
        }
        bubbleView = null
        bubbleParams = null
    }

    override fun onDestroy() {
        isRunning = false
        removeBubble()
        super.onDestroy()
    }
}
