package com.example.service

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Floating trigger bubble View rendered over OpenCamera or any active app.
 * Features anti-burn-in idle opacity dimming and periodic Pixel Orbit micro-shifting.
 */
@SuppressLint("ViewConstructor")
class FloatingTriggerBubbleView(
    context: Context,
    private val onTriggerBlackout: () -> Unit,
    private val onLongPressAction: () -> Unit,
    private val onDragPositionChanged: (Int, Int) -> Unit,
    private val getCurrentWindowXY: () -> Pair<Int, Int>
) : View(context) {

    private val density = context.resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val mainHandler = Handler(Looper.getMainLooper())

    private var idleOpacity: Float = 0.25f
    private var pixelOrbitEnabled: Boolean = true
    private var orbitStep: Int = 0

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0D0D0F")
        style = Paint.Style.FILL
    }

    private val outerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF3B30")
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
    }

    private val innerAccentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF9F0A")
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
    }

    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF3B30")
        style = Paint.Style.FILL
    }

    private val cutoutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0D0D0F")
        style = Paint.Style.FILL
    }

    private val arcRect = RectF()

    private var downRawX = 0f
    private var downRawY = 0f
    private var initialWindowX = 0
    private var initialWindowY = 0
    private var isDragging = false
    private var longPressTriggered = false

    private var fadeAnimator: ValueAnimator? = null

    private val idleDimRunnable = Runnable {
        animateBubbleAlpha(idleOpacity, 450L)
    }

    private val longPressRunnable = Runnable {
        if (!isDragging) {
            longPressTriggered = true
            onLongPressAction()
        }
    }

    private val pixelOrbitRunnable = object : Runnable {
        override fun run() {
            if (pixelOrbitEnabled) {
                orbitStep = (orbitStep + 1) % 12
                invalidate()
            }
            mainHandler.postDelayed(this, 15_000L)
        }
    }

    init {
        alpha = 0.90f
        scheduleIdleDim()
        mainHandler.postDelayed(pixelOrbitRunnable, 15_000L)
    }

    fun updateConfiguration(newIdleOpacity: Float, newPixelOrbitEnabled: Boolean) {
        idleOpacity = newIdleOpacity.coerceIn(0.10f, 0.85f)
        pixelOrbitEnabled = newPixelOrbitEnabled
        if (!isDragging) {
            alpha = idleOpacity
        }
        invalidate()
    }

    private fun scheduleIdleDim() {
        mainHandler.removeCallbacks(idleDimRunnable)
        mainHandler.postDelayed(idleDimRunnable, 2800L)
    }

    private fun animateBubbleAlpha(target: Float, durationMs: Long) {
        fadeAnimator?.cancel()
        fadeAnimator = ValueAnimator.ofFloat(alpha, target).apply {
            duration = durationMs
            addUpdateListener { anim ->
                alpha = anim.animatedValue as Float
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Pixel Orbit micro-offset inside the view bounds (±2.5dp) to prevent subpixel burn-in
        val maxOrbitPx = 2.5f * density
        val angleRad = Math.toRadians((orbitStep * 30).toDouble())
        val offsetX = if (pixelOrbitEnabled) (cos(angleRad) * maxOrbitPx).toFloat() else 0f
        val offsetY = if (pixelOrbitEnabled) (sin(angleRad) * maxOrbitPx).toFloat() else 0f

        val cx = (w / 2f) + offsetX
        val cy = (h / 2f) + offsetY
        val radius = (min(w, h) / 2f) - (4f * density)

        // Deep carbon circular backdrop
        canvas.drawCircle(cx, cy, radius, bgPaint)

        // Outer Night-Vision Red tactical ring
        canvas.drawCircle(cx, cy, radius - (1.2f * density), outerRingPaint)

        // Inner Amber aperture arcs
        val innerR = radius * 0.72f
        arcRect.set(cx - innerR, cy - innerR, cx + innerR, cy + innerR)
        canvas.drawArc(arcRect, -35f, 70f, false, innerAccentPaint)
        canvas.drawArc(arcRect, 145f, 70f, false, innerAccentPaint)

        // Center Eclipse / Moon-Shutter symbol indicating instant OLED Blackout
        val moonR = radius * 0.42f
        canvas.drawCircle(cx, cy, moonR, iconPaint)
        canvas.drawCircle(cx + (moonR * 0.42f), cy - (moonR * 0.22f), moonR * 0.82f, cutoutPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mainHandler.removeCallbacks(idleDimRunnable)
                animateBubbleAlpha(0.95f, 120L)
                downRawX = event.rawX
                downRawY = event.rawY
                val (winX, winY) = getCurrentWindowXY()
                initialWindowX = winX
                initialWindowY = winY
                isDragging = false
                longPressTriggered = false
                mainHandler.postDelayed(longPressRunnable, 650L)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                    isDragging = true
                    mainHandler.removeCallbacks(longPressRunnable)
                }
                if (isDragging) {
                    val newX = (initialWindowX + dx.toInt()).coerceAtLeast(0)
                    val newY = (initialWindowY + dy.toInt()).coerceAtLeast(0)
                    onDragPositionChanged(newX, newY)
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                mainHandler.removeCallbacks(longPressRunnable)
                scheduleIdleDim()
                if (!isDragging && !longPressTriggered) {
                    onTriggerBlackout()
                }
                isDragging = false
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                mainHandler.removeCallbacks(longPressRunnable)
                scheduleIdleDim()
                isDragging = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        fadeAnimator?.cancel()
        mainHandler.removeCallbacksAndMessages(null)
    }
}

/**
 * Full-screen True-Black (#000000) Curtain View that turns off 100% of OLED pixels
 * while keeping FLAG_NOT_FOCUSABLE active so OpenCamera retains window focus and
 * receives 100% of Bluetooth shutter / volume key events directly.
 */
@SuppressLint("ViewConstructor")
class BlackoutCurtainView(
    context: Context,
    private val onWakeRequested: () -> Unit
) : View(context) {

    private val density = context.resources.displayMetrics.density
    private val mainHandler = Handler(Looper.getMainLooper())

    private var wakeOnSingleTap: Boolean = true
    private var pureBlackZeroPixels: Boolean = true
    private var showBriefInitialHint: Boolean = true
    private var showDoubleTapReminder: Boolean = false
    private var lastTapTimestampMs: Long = 0L
    private var elapsedSeconds: Long = 0L
    private var orbitStep: Int = 0

    // Ultra-dim night-vision red (#38FF3B30) so even during the 1.5s hint or orbital dot,
    // only red subpixels at <4% luminance are used.
    private val hintTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(68, 255, 59, 48)
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            12f,
            context.resources.displayMetrics
        )
        typeface = Typeface.MONOSPACE
    }

    private val orbitDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(46, 255, 59, 48)
        style = Paint.Style.FILL
    }

    private val hideInitialHintRunnable = Runnable {
        showBriefInitialHint = false
        invalidate()
    }

    private val hideDoubleTapReminderRunnable = Runnable {
        showDoubleTapReminder = false
        invalidate()
    }

    init {
        // Must remain non-focusable so hardware & Bluetooth shutter keys (VOLUME_DOWN,
        // VOLUME_UP, CAMERA, ENTER) go directly to OpenCamera underneath!
        isFocusable = false
        isFocusableInTouchMode = false
        setBackgroundColor(Color.BLACK)
    }

    fun configureCurtain(
        singleTapToWake: Boolean,
        pureBlack: Boolean
    ) {
        wakeOnSingleTap = singleTapToWake
        pureBlackZeroPixels = pureBlack
        invalidate()
    }

    fun onBlackoutEngaged() {
        elapsedSeconds = 0L
        orbitStep = (orbitStep + 1) % 24
        showBriefInitialHint = true
        showDoubleTapReminder = false
        mainHandler.removeCallbacks(hideInitialHintRunnable)
        // Fade to 100% pure pitch-black (#000000) after 1.5 seconds
        mainHandler.postDelayed(hideInitialHintRunnable, 1500L)
        invalidate()
    }

    fun updateTelemetrySeconds(seconds: Long) {
        elapsedSeconds = seconds
        if (seconds % 15L == 0L) {
            orbitStep = (orbitStep + 1) % 24
        }
        if (!pureBlackZeroPixels || showBriefInitialHint || showDoubleTapReminder) {
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        // 100% Pure Pitch Black (#000000) — zero OLED subpixel emission
        canvas.drawColor(Color.BLACK)

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Lissajous orbital coordinates within the visible center region of the overscan canvas
        val angleA = Math.toRadians((orbitStep * 15).toDouble())
        val angleB = Math.toRadians((orbitStep * 25 + 45).toDouble())
        val orbitX = (w * 0.5f) + (cos(angleA).toFloat() * (w * 0.18f))
        val orbitY = (h * 0.5f) + (sin(angleB).toFloat() * (h * 0.18f))

        if (showBriefInitialHint) {
            val modeText = if (wakeOnSingleTap) {
                "OLED 0% • BLUETOOTH ATIVO • TOQUE 1X P/ VOLTAR"
            } else {
                "OLED 0% • BLUETOOTH ATIVO • TOQUE 2X P/ VOLTAR"
            }
            canvas.drawText(modeText, orbitX, orbitY, hintTextPaint)
        } else if (showDoubleTapReminder) {
            canvas.drawText("TOQUE 2X RÁPIDO PARA RETOMAR", orbitX, orbitY, hintTextPaint)
        } else if (!pureBlackZeroPixels) {
            // Optional ultra-dim Pixel-Orbit dot + timer that shifts position every 15s
            canvas.drawCircle(orbitX, orbitY - (14f * density), 3f * density, orbitDotPaint)
            val mins = elapsedSeconds / 60
            val secs = elapsedSeconds % 60
            val timeStr = String.format("%02d:%02d", mins, secs)
            canvas.drawText(timeStr, orbitX, orbitY + (6f * density), hintTextPaint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (wakeOnSingleTap) {
                // Instant single-tap wake-up as requested
                onWakeRequested()
                return true
            } else {
                val now = System.currentTimeMillis()
                if (now - lastTapTimestampMs <= 420L) {
                    lastTapTimestampMs = 0L
                    onWakeRequested()
                } else {
                    lastTapTimestampMs = now
                    showDoubleTapReminder = true
                    mainHandler.removeCallbacks(hideDoubleTapReminderRunnable)
                    mainHandler.postDelayed(hideDoubleTapReminderRunnable, 1100L)
                    invalidate()
                }
                return true
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mainHandler.removeCallbacksAndMessages(null)
    }
}
