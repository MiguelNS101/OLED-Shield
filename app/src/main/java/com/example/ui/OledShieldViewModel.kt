package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.OledRuntimeBridge
import com.example.data.OledShieldRepository
import com.example.data.OledShieldSettings
import com.example.data.OverlayCorner
import com.example.service.BrightnessController
import com.example.service.OledOverlayService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class OledShieldUiState(
    val settings: OledShieldSettings = OledShieldSettings(),
    val hasOverlayPermission: Boolean = false,
    val hasWriteSettingsPermission: Boolean = false,
    val isOpenCameraInstalled: Boolean = false,
    val isServiceRunning: Boolean = false,
    val isBlackoutActive: Boolean = false,
    val isInAppBlackoutPreview: Boolean = false,
    val blackoutElapsedSeconds: Long = 0L,
    val savedOriginalBrightness: Int? = null,
    val activeBrightnessLevel: Int = 128
)

class OledShieldViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = OledShieldRepository(application.applicationContext)
    private val brightnessController = BrightnessController(application.applicationContext)

    private val _hasOverlayPermission = MutableStateFlow(false)
    private val _hasWriteSettingsPermission = MutableStateFlow(false)
    private val _isOpenCameraInstalled = MutableStateFlow(false)
    private val _isInAppBlackoutPreview = MutableStateFlow(false)
    private var inAppTimerJob: Job? = null

    val uiState: StateFlow<OledShieldUiState> = combine(
        repository.settingsFlow,
        _hasOverlayPermission,
        _hasWriteSettingsPermission,
        _isOpenCameraInstalled,
        _isInAppBlackoutPreview,
        OledRuntimeBridge.isServiceRunning,
        OledRuntimeBridge.isBlackoutActive,
        OledRuntimeBridge.currentBlackoutElapsedSeconds,
        OledRuntimeBridge.savedOriginalBrightness,
        OledRuntimeBridge.activeBrightnessLevel
    ) { values ->
        val settings = values[0] as OledShieldSettings
        val hasOverlay = values[1] as Boolean
        val hasWrite = values[2] as Boolean
        val openCamInstalled = values[3] as Boolean
        val inAppPreview = values[4] as Boolean
        val serviceRunning = values[5] as Boolean
        val serviceBlackout = values[6] as Boolean
        val elapsed = values[7] as Long
        val savedBright = values[8] as Int?
        val activeBright = values[9] as Int

        OledShieldUiState(
            settings = settings,
            hasOverlayPermission = hasOverlay,
            hasWriteSettingsPermission = hasWrite,
            isOpenCameraInstalled = openCamInstalled,
            isServiceRunning = serviceRunning,
            isBlackoutActive = serviceBlackout || inAppPreview,
            isInAppBlackoutPreview = inAppPreview,
            blackoutElapsedSeconds = elapsed,
            savedOriginalBrightness = savedBright,
            activeBrightnessLevel = activeBright
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = OledShieldUiState()
    )

    init {
        refreshSystemStatus(application.applicationContext)
        brightnessController.restoreIfLeftDimmedWhenServiceInactive(
            OledRuntimeBridge.isServiceRunning.value
        )
    }

    fun refreshSystemStatus(context: Context) {
        val overlayGranted = Settings.canDrawOverlays(context)
        val writeSettingsGranted = Settings.System.canWrite(context)
        _hasOverlayPermission.value = overlayGranted
        _hasWriteSettingsPermission.value = writeSettingsGranted
        _isOpenCameraInstalled.value = checkPackageInstalled(context, OPEN_CAMERA_PACKAGE)

        if (!OledRuntimeBridge.isBlackoutActive.value && !_isInAppBlackoutPreview.value) {
            OledRuntimeBridge.updateBrightnessTelemetry(
                savedOriginal = null,
                currentActive = brightnessController.readCurrentSystemBrightness()
            )
        }
    }

    private fun checkPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun toggleShieldService(context: Context) {
        refreshSystemStatus(context)
        if (OledRuntimeBridge.isServiceRunning.value) {
            OledOverlayService.stopShield(context)
        } else {
            if (_hasOverlayPermission.value) {
                OledOverlayService.startShield(context, immediateBlackout = false)
            } else {
                openOverlayPermissionSettings(context)
            }
        }
    }

    fun triggerBlackoutNow(context: Context) {
        refreshSystemStatus(context)
        if (_hasOverlayPermission.value) {
            OledOverlayService.engageBlackout(context)
        } else {
            engageInAppBlackoutPreview()
        }
    }

    fun engageInAppBlackoutPreview() {
        if (_isInAppBlackoutPreview.value) return
        _isInAppBlackoutPreview.value = true
        val forceMin = uiState.value.settings.forceMinimumHardwareBrightness
        brightnessController.engageMinimumBrightness(forceMin)
        viewModelScope.launch {
            repository.recordBlackoutSessionIncrement()
        }

        inAppTimerJob?.cancel()
        inAppTimerJob = viewModelScope.launch {
            var elapsed = 0L
            while (isActive && _isInAppBlackoutPreview.value) {
                delay(1000L)
                elapsed += 1L
                OledRuntimeBridge.updateBlackoutElapsed(elapsed)
                if (elapsed % 5L == 0L) {
                    repository.addProtectedDurationSeconds(5L)
                }
            }
        }
    }

    fun exitInAppBlackoutPreview(context: Context? = null) {
        if (OledRuntimeBridge.isServiceRunning.value && OledRuntimeBridge.isBlackoutActive.value && context != null) {
            val restoreIntent = Intent(context, OledOverlayService::class.java).apply {
                action = OledOverlayService.ACTION_RESTORE_SCREEN
            }
            context.startService(restoreIntent)
        }
        if (!_isInAppBlackoutPreview.value) return
        val remainder = OledRuntimeBridge.currentBlackoutElapsedSeconds.value % 5L
        _isInAppBlackoutPreview.value = false
        inAppTimerJob?.cancel()
        inAppTimerJob = null
        OledRuntimeBridge.updateBlackoutElapsed(0L)
        brightnessController.restoreOriginalBrightness()
        if (remainder > 0L) {
            viewModelScope.launch {
                repository.addProtectedDurationSeconds(remainder)
            }
        }
    }

    fun launchCameraWithShield(context: Context) {
        refreshSystemStatus(context)
        if (!_hasOverlayPermission.value) {
            openOverlayPermissionSettings(context)
            return
        }

        if (!OledRuntimeBridge.isServiceRunning.value) {
            OledOverlayService.startShield(context, immediateBlackout = false)
        }

        val pm = context.packageManager
        val openCameraIntent = pm.getLaunchIntentForPackage(OPEN_CAMERA_PACKAGE)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        if (openCameraIntent != null) {
            try {
                context.startActivity(openCameraIntent)
                return
            } catch (_: Exception) {
            }
        }

        // Fallback to standard camera intent if OpenCamera is not installed on this device
        val fallbackCameraIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(fallbackCameraIntent)
        } catch (_: Exception) {
            try {
                val captureIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(captureIntent)
            } catch (_: Exception) {
            }
        }
    }

    fun openOverlayPermissionSettings(context: Context) {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                val fallback = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            } catch (_: Exception) {
            }
        }
    }

    fun openWriteSettingsPermission(context: Context) {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                val fallback = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            } catch (_: Exception) {
            }
        }
    }

    fun setWakeOnSingleTap(singleTap: Boolean) {
        viewModelScope.launch { repository.setWakeOnSingleTap(singleTap) }
    }

    fun setPureBlackZeroPixels(pureBlack: Boolean) {
        viewModelScope.launch { repository.setPureBlackZeroPixels(pureBlack) }
    }

    fun setBubbleIdleOpacity(opacity: Float) {
        viewModelScope.launch { repository.setBubbleIdleOpacity(opacity) }
    }

    fun setBubbleSizeDp(sizeDp: Int) {
        viewModelScope.launch { repository.setBubbleSizeDp(sizeDp) }
    }

    fun setInitialCorner(corner: OverlayCorner) {
        viewModelScope.launch { repository.setInitialCorner(corner) }
    }

    fun setForceMinimumHardwareBrightness(enabled: Boolean) {
        viewModelScope.launch { repository.setForceMinimumHardwareBrightness(enabled) }
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setHapticFeedbackEnabled(enabled) }
    }

    fun setPixelOrbitBubbleEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setPixelOrbitBubbleEnabled(enabled) }
    }

    companion object {
        const val OPEN_CAMERA_PACKAGE = "net.sourceforge.opencamera"
    }
}
