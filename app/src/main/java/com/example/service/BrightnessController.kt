package com.example.service

import android.content.Context
import android.provider.Settings
import com.example.data.OledRuntimeBridge

/**
 * Manages hardware and system brightness reduction to the absolute minimum (0/255)
 * during OLED Blackout mode and guarantees restoration of the exact user brightness
 * and automatic/manual mode upon wake-up or service termination.
 */
class BrightnessController(private val context: Context) {

    private val backupPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun readCurrentSystemBrightness(): Int {
        return try {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                DEFAULT_BRIGHTNESS
            ).coerceIn(0, 255)
        } catch (_: Exception) {
            DEFAULT_BRIGHTNESS
        }
    }

    fun readCurrentBrightnessMode(): Int {
        return try {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
        } catch (_: Exception) {
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        }
    }

    fun canWriteSystemSettings(): Boolean {
        return Settings.System.canWrite(context)
    }

    /**
     * Snapshots current system brightness + mode and drops system brightness to 0/255
     * when WRITE_SETTINGS permission is granted.
     * Note: The WindowManager overlay also sets LayoutParams.screenBrightness = 0.0f
     * independently, ensuring 0% display brightness even if WRITE_SETTINGS is not granted.
     */
    fun engageMinimumBrightness(forceSystemMinimum: Boolean) {
        val currentBrightness = readCurrentSystemBrightness()
        val currentMode = readCurrentBrightnessMode()

        val alreadyDimmed = backupPrefs.getBoolean(KEY_IS_DIMMED, false)
        val savedBrightness = if (alreadyDimmed) {
            backupPrefs.getInt(KEY_SAVED_BRIGHTNESS, currentBrightness)
        } else {
            currentBrightness
        }
        val savedMode = if (alreadyDimmed) {
            backupPrefs.getInt(KEY_SAVED_MODE, currentMode)
        } else {
            currentMode
        }

        backupPrefs.edit()
            .putBoolean(KEY_IS_DIMMED, true)
            .putInt(KEY_SAVED_BRIGHTNESS, savedBrightness)
            .putInt(KEY_SAVED_MODE, savedMode)
            .apply()

        if (forceSystemMinimum && canWriteSystemSettings()) {
            try {
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    0
                )
            } catch (_: Exception) {
                // Ignored if restricted by OEM
            }
        }

        OledRuntimeBridge.updateBrightnessTelemetry(
            savedOriginal = savedBrightness,
            currentActive = 0
        )
    }

    /**
     * Immediately restores the exact system brightness and auto/manual mode saved
     * prior to entering OLED Blackout.
     */
    fun restoreOriginalBrightness() {
        val wasDimmed = backupPrefs.getBoolean(KEY_IS_DIMMED, false)
        if (!wasDimmed) {
            val current = readCurrentSystemBrightness()
            OledRuntimeBridge.updateBrightnessTelemetry(savedOriginal = null, currentActive = current)
            return
        }

        val savedBrightness = backupPrefs.getInt(KEY_SAVED_BRIGHTNESS, DEFAULT_BRIGHTNESS)
        val savedMode = backupPrefs.getInt(
            KEY_SAVED_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )

        if (canWriteSystemSettings()) {
            try {
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    savedBrightness.coerceIn(1, 255)
                )
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    savedMode
                )
            } catch (_: Exception) {
                // Ignored if restricted by OEM
            }
        }

        backupPrefs.edit()
            .putBoolean(KEY_IS_DIMMED, false)
            .apply()

        OledRuntimeBridge.updateBrightnessTelemetry(
            savedOriginal = null,
            currentActive = savedBrightness
        )
    }

    /**
     * Safety check called on app startup to ensure brightness is never stuck at 0
     * if the service was previously killed by the OS during a blackout session.
     */
    fun restoreIfLeftDimmedWhenServiceInactive(isServiceRunning: Boolean) {
        if (!isServiceRunning && backupPrefs.getBoolean(KEY_IS_DIMMED, false)) {
            restoreOriginalBrightness()
        } else if (!isServiceRunning) {
            OledRuntimeBridge.updateBrightnessTelemetry(
                savedOriginal = null,
                currentActive = readCurrentSystemBrightness()
            )
        }
    }

    companion object {
        private const val PREFS_NAME = "oled_brightness_backup"
        private const val KEY_IS_DIMMED = "is_dimmed"
        private const val KEY_SAVED_BRIGHTNESS = "saved_brightness"
        private const val KEY_SAVED_MODE = "saved_mode"
        private const val DEFAULT_BRIGHTNESS = 128
    }
}
