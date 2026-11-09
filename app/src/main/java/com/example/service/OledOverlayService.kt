package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.OledRuntimeBridge
import com.example.data.OledShieldRepository
import com.example.data.OledShieldSettings
import com.example.data.OverlayCorner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max

class OledOverlayService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var windowManager: WindowManager
    private lateinit var repository: OledShieldRepository
    private lateinit var brightnessController: BrightnessController

    private var bubbleView: FloatingTriggerBubbleView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null

    private var curtainView: BlackoutCurtainView? = null
    private var curtainParams: WindowManager.LayoutParams? = null

    private var currentSettings = OledShieldSettings()
    private var isBlackoutEngaged = false
    private var lastAppliedCorner: OverlayCorner? = null
    private var lastAppliedSizeDp: Int = -1
    private var timerJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        repository = OledShieldRepository(applicationContext)
        brightnessController = BrightnessController(applicationContext)
        createNotificationChannel()

        OledRuntimeBridge.updateServiceRunning(true)
        OledRuntimeBridge.updateBrightnessTelemetry(
            savedOriginal = null,
            currentActive = brightnessController.readCurrentSystemBrightness()
        )

        observeSettings()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundWithNotification(isBlackoutEngaged)
        ensureOverlayViewsCreated()

        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                exitBlackoutMode(updateNotification = false)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_ENGAGE_BLACKOUT -> {
                engageBlackoutMode()
            }
            ACTION_RESTORE_SCREEN -> {
                exitBlackoutMode(updateNotification = true)
            }
            ACTION_START_WITH_BLACKOUT -> {
                engageBlackoutMode()
            }
        }

        return START_STICKY
    }

    private fun observeSettings() {
        serviceScope.launch {
            repository.settingsFlow.collectLatest { settings ->
                val cornerChanged = lastAppliedCorner != null && lastAppliedCorner != settings.initialCorner
                val sizeChanged = lastAppliedSizeDp != -1 && lastAppliedSizeDp != settings.bubbleSizeDp
                currentSettings = settings
                lastAppliedCorner = settings.initialCorner
                lastAppliedSizeDp = settings.bubbleSizeDp

                bubbleView?.updateConfiguration(
                    newIdleOpacity = settings.bubbleIdleOpacity,
                    newPixelOrbitEnabled = settings.pixelOrbitBubbleEnabled
                )
                curtainView?.configureCurtain(
                    singleTapToWake = settings.wakeOnSingleTap,
                    pureBlack = settings.pureBlackZeroPixels
                )

                if (sizeChanged || cornerChanged) {
                    updateBubbleGeometry(resetToCorner = cornerChanged)
                }
            }
        }
    }

    private fun getOverlayWindowType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    /**
     * Keeps FLAG_NOT_FOCUSABLE active so OpenCamera retains window focus and
     * receives 100% of Bluetooth shutter / Volume key events (KEYCODE_VOLUME_DOWN,
     * KEYCODE_VOLUME_UP, KEYCODE_CAMERA, KEYCODE_ENTER) while the screen is blacked out.
     * Uses FLAG_LAYOUT_NO_LIMITS + overscan physical dimensions so the black curtain
     * extends over the entire physical display including status bar and navigation bar.
     */
    @Suppress("DEPRECATION")
    private fun getCurtainFullBleedFlags(): Int {
        return WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR or
            WindowManager.LayoutParams.FLAG_FULLSCREEN or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
    }

    /**
     * Computes physical screen dimensions with overscan margins so that even with
     * FLAG_NOT_FOCUSABLE, the window is never clamped to the inset frame between
     * the status bar and bottom navigation bar.
     */
    private fun resolveFullBleedCurtainBounds(): IntArray {
        val rawW: Int
        val rawH: Int
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            rawW = bounds.width()
            rawH = bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            rawW = metrics.widthPixels
            rawH = metrics.heightPixels
        }

        val maxDim = max(rawW, rawH)
        val overscan = 320
        // Returns [x, y, width, height] covering the entire physical panel in any orientation
        return intArrayOf(
            -overscan,
            -overscan,
            maxDim + (overscan * 2),
            maxDim + (overscan * 2)
        )
    }

    private fun ensureOverlayViewsCreated() {
        if (bubbleView == null) {
            val density = resources.displayMetrics.density
            // Extra 8dp margin inside the view canvas for Pixel Orbit micro-shifting
            val sizePx = ((currentSettings.bubbleSizeDp + 8) * density).toInt()
            val (initX, initY) = resolveBubbleCoordinates(sizePx, forceCorner = false)

            val params = WindowManager.LayoutParams(
                sizePx,
                sizePx,
                getOverlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = initX
                y = initY
            }

            val view = FloatingTriggerBubbleView(
                context = this,
                onTriggerBlackout = {
                    engageBlackoutMode()
                },
                onLongPressAction = {
                    triggerSubtleHaptic()
                    val openAppIntent = Intent(this, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                    startActivity(openAppIntent)
                },
                onDragPositionChanged = { newX, newY ->
                    bubbleParams?.let { lp ->
                        lp.x = newX
                        lp.y = newY
                        try {
                            windowManager.updateViewLayout(bubbleView, lp)
                        } catch (_: Exception) {
                        }
                        serviceScope.launch {
                            repository.setCustomBubblePosition(newX, newY)
                        }
                    }
                },
                getCurrentWindowXY = {
                    Pair(bubbleParams?.x ?: 0, bubbleParams?.y ?: 0)
                }
            ).apply {
                updateConfiguration(
                    newIdleOpacity = currentSettings.bubbleIdleOpacity,
                    newPixelOrbitEnabled = currentSettings.pixelOrbitBubbleEnabled
                )
            }

            try {
                windowManager.addView(view, params)
                bubbleView = view
                bubbleParams = params
            } catch (_: Exception) {
            }
        }

        if (curtainView == null) {
            val bounds = resolveFullBleedCurtainBounds()
            val cParams = WindowManager.LayoutParams(
                bounds[2],
                bounds[3],
                getOverlayWindowType(),
                getCurtainFullBleedFlags(),
                PixelFormat.OPAQUE
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = bounds[0]
                y = bounds[1]
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }

            val cView = BlackoutCurtainView(
                context = this,
                onWakeRequested = {
                    exitBlackoutMode(updateNotification = true)
                }
            ).apply {
                visibility = View.GONE
                configureCurtain(
                    singleTapToWake = currentSettings.wakeOnSingleTap,
                    pureBlack = currentSettings.pureBlackZeroPixels
                )
            }

            try {
                windowManager.addView(cView, cParams)
                curtainView = cView
                curtainParams = cParams
            } catch (_: Exception) {
            }
        }
    }

    private fun updateBubbleGeometry(resetToCorner: Boolean) {
        val view = bubbleView ?: return
        val params = bubbleParams ?: return
        val density = resources.displayMetrics.density
        val sizePx = ((currentSettings.bubbleSizeDp + 8) * density).toInt()
        params.width = sizePx
        params.height = sizePx

        if (resetToCorner) {
            val (newX, newY) = resolveBubbleCoordinates(sizePx, forceCorner = true)
            params.x = newX
            params.y = newY
        }

        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }

    private fun resolveBubbleCoordinates(sizePx: Int, forceCorner: Boolean): Pair<Int, Int> {
        if (!forceCorner && currentSettings.customBubbleX >= 0 && currentSettings.customBubbleY >= 0) {
            return Pair(currentSettings.customBubbleX, currentSettings.customBubbleY)
        }

        val metrics: DisplayMetrics = resources.displayMetrics
        val screenW = metrics.widthPixels
        val screenH = metrics.heightPixels
        val density = metrics.density
        val edgeMargin = (16 * density).toInt()
        val topMargin = (76 * density).toInt()
        val bottomMargin = (110 * density).toInt()

        return when (currentSettings.initialCorner) {
            OverlayCorner.TOP_RIGHT -> Pair(
                (screenW - sizePx - edgeMargin).coerceAtLeast(edgeMargin),
                topMargin
            )
            OverlayCorner.TOP_LEFT -> Pair(
                edgeMargin,
                topMargin
            )
            OverlayCorner.BOTTOM_RIGHT -> Pair(
                (screenW - sizePx - edgeMargin).coerceAtLeast(edgeMargin),
                (screenH - sizePx - bottomMargin).coerceAtLeast(topMargin)
            )
            OverlayCorner.BOTTOM_LEFT -> Pair(
                edgeMargin,
                (screenH - sizePx - bottomMargin).coerceAtLeast(topMargin)
            )
        }
    }

    private fun engageBlackoutMode() {
        ensureOverlayViewsCreated()
        if (isBlackoutEngaged) return
        isBlackoutEngaged = true

        triggerSubtleHaptic()

        // 1. Reduce hardware & system brightness to absolute minimum (0%)
        brightnessController.engageMinimumBrightness(
            forceSystemMinimum = currentSettings.forceMinimumHardwareBrightness
        )

        // 2. Activate full-screen #000000 curtain with overscan bounds + FLAG_NOT_FOCUSABLE
        // so OpenCamera keeps focus for Bluetooth shutter remotes while the entire screen is black
        val bounds = resolveFullBleedCurtainBounds()
        curtainParams?.let { params ->
            params.flags = getCurtainFullBleedFlags()
            params.x = bounds[0]
            params.y = bounds[1]
            params.width = bounds[2]
            params.height = bounds[3]
            params.screenBrightness = if (currentSettings.forceMinimumHardwareBrightness) {
                0.0f // Forces minimum hardware backlight/PWM level on the window
            } else {
                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
            curtainView?.let { view ->
                view.visibility = View.VISIBLE
                view.onBlackoutEngaged()
                try {
                    windowManager.updateViewLayout(view, params)
                } catch (_: Exception) {
                }
            }
        }

        // 3. Hide floating trigger bubble so 0 pixels from the bubble are visible
        bubbleView?.visibility = View.GONE

        OledRuntimeBridge.updateBlackoutState(true)
        startForegroundWithNotification(isBlackout = true)

        serviceScope.launch {
            repository.recordBlackoutSessionIncrement()
        }

        // 4. Start elapsed time & telemetry counter
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            var elapsed = 0L
            while (isActive && isBlackoutEngaged) {
                delay(1000L)
                elapsed += 1L
                OledRuntimeBridge.updateBlackoutElapsed(elapsed)
                curtainView?.updateTelemetrySeconds(elapsed)
                if (elapsed % 5L == 0L) {
                    repository.addProtectedDurationSeconds(5L)
                }
            }
        }
    }

    private fun exitBlackoutMode(updateNotification: Boolean) {
        if (!isBlackoutEngaged) return
        val remainderSeconds = OledRuntimeBridge.currentBlackoutElapsedSeconds.value % 5L
        isBlackoutEngaged = false
        timerJob?.cancel()
        timerJob = null

        triggerSubtleHaptic()

        // 1. Hide blackout curtain and clear window brightness override
        curtainParams?.let { params ->
            params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            curtainView?.let { view ->
                view.visibility = View.GONE
                try {
                    windowManager.updateViewLayout(view, params)
                } catch (_: Exception) {
                }
            }
        }

        // 2. Restore floating trigger bubble
        bubbleView?.visibility = View.VISIBLE

        // 3. Immediately restore original system brightness & mode
        brightnessController.restoreOriginalBrightness()

        OledRuntimeBridge.updateBlackoutState(false)

        if (remainderSeconds > 0L) {
            serviceScope.launch {
                repository.addProtectedDurationSeconds(remainderSeconds)
            }
        }

        if (updateNotification) {
            startForegroundWithNotification(isBlackout = false)
        }
    }

    private fun triggerSubtleHaptic() {
        if (!currentSettings.hapticFeedbackEnabled) return
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(18L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(18L)
            }
        } catch (_: Exception) {
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun startForegroundWithNotification(isBlackout: Boolean) {
        val notification = buildNotification(isBlackout)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
        }
    }

    private fun buildNotification(isBlackout: Boolean): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleActionIntent = Intent(this, OledOverlayService::class.java).apply {
            action = if (isBlackout) ACTION_RESTORE_SCREEN else ACTION_ENGAGE_BLACKOUT
        }
        val togglePendingIntent = PendingIntent.getService(
            this,
            101,
            toggleActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, OledOverlayService::class.java).apply {
            action = ACTION_STOP_SERVICE
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (isBlackout) {
            getString(R.string.notif_title_blackout)
        } else {
            getString(R.string.notif_title_standby)
        }

        val text = if (isBlackout) {
            getString(R.string.notif_text_blackout)
        } else {
            getString(R.string.notif_text_standby)
        }

        val toggleLabel = if (isBlackout) {
            getString(R.string.notif_action_restore)
        } else {
            getString(R.string.notif_action_blackout)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_power_off)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, toggleLabel, togglePendingIntent)
            .addAction(0, getString(R.string.notif_action_stop), stopPendingIntent)
            .build()
    }

    override fun onDestroy() {
        exitBlackoutMode(updateNotification = false)
        brightnessController.restoreOriginalBrightness()
        bubbleView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        curtainView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        bubbleView = null
        curtainView = null
        OledRuntimeBridge.updateServiceRunning(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "oled_shield_overlay_channel"
        private const val NOTIFICATION_ID = 4096

        const val ACTION_START_SERVICE = "com.example.action.START_SERVICE"
        const val ACTION_START_WITH_BLACKOUT = "com.example.action.START_WITH_BLACKOUT"
        const val ACTION_ENGAGE_BLACKOUT = "com.example.action.ENGAGE_BLACKOUT"
        const val ACTION_RESTORE_SCREEN = "com.example.action.RESTORE_SCREEN"
        const val ACTION_STOP_SERVICE = "com.example.action.STOP_SERVICE"

        fun startShield(context: Context, immediateBlackout: Boolean = false) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, OledOverlayService::class.java).apply {
                action = if (immediateBlackout) ACTION_START_WITH_BLACKOUT else ACTION_START_SERVICE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun engageBlackout(context: Context) {
            startShield(context, immediateBlackout = true)
        }

        fun stopShield(context: Context) {
            val intent = Intent(context, OledOverlayService::class.java)
            context.stopService(intent)
        }
    }
}
