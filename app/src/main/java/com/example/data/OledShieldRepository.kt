package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

val Context.oledShieldDataStore: DataStore<Preferences> by preferencesDataStore(name = "oled_shield_prefs")

enum class OverlayCorner(val id: String) {
    TOP_RIGHT("TOP_RIGHT"),
    TOP_LEFT("TOP_LEFT"),
    BOTTOM_RIGHT("BOTTOM_RIGHT"),
    BOTTOM_LEFT("BOTTOM_LEFT");

    companion object {
        fun fromId(id: String?): OverlayCorner =
            entries.firstOrNull { it.id == id } ?: TOP_RIGHT
    }
}

data class OledShieldSettings(
    val wakeOnSingleTap: Boolean = true,
    val pureBlackZeroPixels: Boolean = true,
    val bubbleIdleOpacity: Float = 0.25f,
    val bubbleSizeDp: Int = 52,
    val initialCorner: OverlayCorner = OverlayCorner.TOP_RIGHT,
    val forceMinimumHardwareBrightness: Boolean = true,
    val hapticFeedbackEnabled: Boolean = true,
    val pixelOrbitBubbleEnabled: Boolean = true,
    val customBubbleX: Int = -1,
    val customBubbleY: Int = -1,
    val totalProtectedSeconds: Long = 0L,
    val totalBlackoutSessions: Int = 0
)

/**
 * Shared real-time telemetry bridge between OledOverlayService and UI ViewModel.
 */
object OledRuntimeBridge {
    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    private val _isBlackoutActive = MutableStateFlow(false)
    val isBlackoutActive: StateFlow<Boolean> = _isBlackoutActive.asStateFlow()

    private val _currentBlackoutElapsedSeconds = MutableStateFlow(0L)
    val currentBlackoutElapsedSeconds: StateFlow<Long> = _currentBlackoutElapsedSeconds.asStateFlow()

    private val _savedOriginalBrightness = MutableStateFlow<Int?>(null)
    val savedOriginalBrightness: StateFlow<Int?> = _savedOriginalBrightness.asStateFlow()

    private val _activeBrightnessLevel = MutableStateFlow(128)
    val activeBrightnessLevel: StateFlow<Int> = _activeBrightnessLevel.asStateFlow()

    fun updateServiceRunning(running: Boolean) {
        _isServiceRunning.value = running
        if (!running) {
            _isBlackoutActive.value = false
            _currentBlackoutElapsedSeconds.value = 0L
        }
    }

    fun updateBlackoutState(active: Boolean) {
        _isBlackoutActive.value = active
        if (!active) {
            _currentBlackoutElapsedSeconds.value = 0L
        }
    }

    fun updateBlackoutElapsed(seconds: Long) {
        _currentBlackoutElapsedSeconds.value = seconds
    }

    fun updateBrightnessTelemetry(savedOriginal: Int?, currentActive: Int) {
        _savedOriginalBrightness.value = savedOriginal
        _activeBrightnessLevel.value = currentActive
    }
}

class OledShieldRepository(private val context: Context) {

    private object Keys {
        val WAKE_ON_SINGLE_TAP = booleanPreferencesKey("wake_on_single_tap")
        val PURE_BLACK_ZERO_PIXELS = booleanPreferencesKey("pure_black_zero_pixels")
        val BUBBLE_IDLE_OPACITY = floatPreferencesKey("bubble_idle_opacity")
        val BUBBLE_SIZE_DP = intPreferencesKey("bubble_size_dp")
        val INITIAL_CORNER = stringPreferencesKey("initial_corner")
        val FORCE_MIN_BRIGHTNESS = booleanPreferencesKey("force_min_brightness")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        val PIXEL_ORBIT_BUBBLE = booleanPreferencesKey("pixel_orbit_bubble")
        val CUSTOM_BUBBLE_X = intPreferencesKey("custom_bubble_x")
        val CUSTOM_BUBBLE_Y = intPreferencesKey("custom_bubble_y")
        val TOTAL_PROTECTED_SECONDS = longPreferencesKey("total_protected_seconds")
        val TOTAL_BLACKOUT_SESSIONS = intPreferencesKey("total_blackout_sessions")
    }

    val settingsFlow: Flow<OledShieldSettings> = context.oledShieldDataStore.data.map { prefs ->
        OledShieldSettings(
            wakeOnSingleTap = prefs[Keys.WAKE_ON_SINGLE_TAP] ?: true,
            pureBlackZeroPixels = prefs[Keys.PURE_BLACK_ZERO_PIXELS] ?: true,
            bubbleIdleOpacity = (prefs[Keys.BUBBLE_IDLE_OPACITY] ?: 0.25f).coerceIn(0.10f, 0.85f),
            bubbleSizeDp = (prefs[Keys.BUBBLE_SIZE_DP] ?: 52).coerceIn(44, 68),
            initialCorner = OverlayCorner.fromId(prefs[Keys.INITIAL_CORNER]),
            forceMinimumHardwareBrightness = prefs[Keys.FORCE_MIN_BRIGHTNESS] ?: true,
            hapticFeedbackEnabled = prefs[Keys.HAPTIC_FEEDBACK] ?: true,
            pixelOrbitBubbleEnabled = prefs[Keys.PIXEL_ORBIT_BUBBLE] ?: true,
            customBubbleX = prefs[Keys.CUSTOM_BUBBLE_X] ?: -1,
            customBubbleY = prefs[Keys.CUSTOM_BUBBLE_Y] ?: -1,
            totalProtectedSeconds = prefs[Keys.TOTAL_PROTECTED_SECONDS] ?: 0L,
            totalBlackoutSessions = prefs[Keys.TOTAL_BLACKOUT_SESSIONS] ?: 0
        )
    }

    suspend fun setWakeOnSingleTap(enabled: Boolean) {
        context.oledShieldDataStore.edit { it[Keys.WAKE_ON_SINGLE_TAP] = enabled }
    }

    suspend fun setPureBlackZeroPixels(enabled: Boolean) {
        context.oledShieldDataStore.edit { it[Keys.PURE_BLACK_ZERO_PIXELS] = enabled }
    }

    suspend fun setBubbleIdleOpacity(opacity: Float) {
        context.oledShieldDataStore.edit {
            it[Keys.BUBBLE_IDLE_OPACITY] = opacity.coerceIn(0.10f, 0.85f)
        }
    }

    suspend fun setBubbleSizeDp(sizeDp: Int) {
        context.oledShieldDataStore.edit {
            it[Keys.BUBBLE_SIZE_DP] = sizeDp.coerceIn(44, 68)
        }
    }

    suspend fun setInitialCorner(corner: OverlayCorner) {
        context.oledShieldDataStore.edit {
            it[Keys.INITIAL_CORNER] = corner.id
            // Reset custom dragged coordinates so snapping to the chosen corner takes effect immediately
            it[Keys.CUSTOM_BUBBLE_X] = -1
            it[Keys.CUSTOM_BUBBLE_Y] = -1
        }
    }

    suspend fun setCustomBubblePosition(x: Int, y: Int) {
        context.oledShieldDataStore.edit {
            it[Keys.CUSTOM_BUBBLE_X] = x
            it[Keys.CUSTOM_BUBBLE_Y] = y
        }
    }

    suspend fun setForceMinimumHardwareBrightness(enabled: Boolean) {
        context.oledShieldDataStore.edit { it[Keys.FORCE_MIN_BRIGHTNESS] = enabled }
    }

    suspend fun setHapticFeedbackEnabled(enabled: Boolean) {
        context.oledShieldDataStore.edit { it[Keys.HAPTIC_FEEDBACK] = enabled }
    }

    suspend fun setPixelOrbitBubbleEnabled(enabled: Boolean) {
        context.oledShieldDataStore.edit { it[Keys.PIXEL_ORBIT_BUBBLE] = enabled }
    }

    suspend fun recordBlackoutSessionIncrement() {
        context.oledShieldDataStore.edit { prefs ->
            val current = prefs[Keys.TOTAL_BLACKOUT_SESSIONS] ?: 0
            prefs[Keys.TOTAL_BLACKOUT_SESSIONS] = current + 1
        }
    }

    suspend fun addProtectedDurationSeconds(deltaSeconds: Long) {
        if (deltaSeconds <= 0L) return
        context.oledShieldDataStore.edit { prefs ->
            val current = prefs[Keys.TOTAL_PROTECTED_SECONDS] ?: 0L
            prefs[Keys.TOTAL_PROTECTED_SECONDS] = current + deltaSeconds
        }
    }
}
