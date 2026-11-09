package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.OledShieldScreen
import com.example.ui.OledShieldViewModel
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {

    private val viewModel: OledShieldViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK)
        )
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        setContent {
            val context = LocalContext.current
            val lifecycleOwner = LocalLifecycleOwner.current
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
                onResult = { _ ->
                    viewModel.toggleShieldService(context)
                }
            )

            // Refresh overlay & write_settings permission status whenever returning from Settings
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        viewModel.refreshSystemStatus(context)
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            // Apply true full-screen immersive mode (hiding top status bar icons and bottom
            // navigation buttons) and 0.0f hardware window brightness during any active Blackout
            LaunchedEffect(
                uiState.isBlackoutActive,
                uiState.isInAppBlackoutPreview,
                uiState.settings.forceMinimumHardwareBrightness
            ) {
                applyFullScreenBlackoutWindowMode(
                    blackoutActive = uiState.isBlackoutActive,
                    forceMinimumBrightness = uiState.settings.forceMinimumHardwareBrightness
                )
            }

            MyApplicationTheme {
                OledShieldScreen(
                    uiState = uiState,
                    onToggleShield = {
                        if (!uiState.isServiceRunning &&
                            uiState.hasOverlayPermission &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.toggleShieldService(context)
                        }
                    },
                    onLaunchCameraWithShield = {
                        viewModel.launchCameraWithShield(context)
                    },
                    onTestBlackoutNow = {
                        viewModel.engageInAppBlackoutPreview()
                    },
                    onExitInAppBlackout = {
                        viewModel.exitInAppBlackoutPreview(context)
                    },
                    onRequestOverlayPermission = {
                        viewModel.openOverlayPermissionSettings(context)
                    },
                    onRequestWriteSettingsPermission = {
                        viewModel.openWriteSettingsPermission(context)
                    },
                    onWakeModeChange = { singleTap ->
                        viewModel.setWakeOnSingleTap(singleTap)
                    },
                    onPureBlackChange = { pureBlack ->
                        viewModel.setPureBlackZeroPixels(pureBlack)
                    },
                    onForceMinBrightnessChange = { forceMin ->
                        viewModel.setForceMinimumHardwareBrightness(forceMin)
                    },
                    onHapticChange = { haptic ->
                        viewModel.setHapticFeedbackEnabled(haptic)
                    },
                    onIdleOpacityChange = { opacity ->
                        viewModel.setBubbleIdleOpacity(opacity)
                    },
                    onBubbleSizeChange = { sizeDp ->
                        viewModel.setBubbleSizeDp(sizeDp)
                    },
                    onCornerChange = { corner ->
                        viewModel.setInitialCorner(corner)
                    }
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            val state = viewModel.uiState.value
            if (state.isBlackoutActive) {
                applyFullScreenBlackoutWindowMode(
                    blackoutActive = true,
                    forceMinimumBrightness = state.settings.forceMinimumHardwareBrightness
                )
            }
        }
    }

    private fun applyFullScreenBlackoutWindowMode(
        blackoutActive: Boolean,
        forceMinimumBrightness: Boolean
    ) {
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        val lp = window.attributes

        if (blackoutActive) {
            lp.screenBrightness = if (forceMinimumBrightness) {
                0.0f
            } else {
                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
            window.attributes = lp
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_FULLSCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            )

            windowInsetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            windowInsetsController.hide(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.statusBars() or
                    WindowInsetsCompat.Type.navigationBars() or
                    WindowInsetsCompat.Type.captionBar()
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.insetsController?.let { controller ->
                    controller.systemBarsBehavior =
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(
                        WindowInsets.Type.statusBars() or
                            WindowInsets.Type.navigationBars() or
                            WindowInsets.Type.systemBars() or
                            WindowInsets.Type.captionBar()
                    )
                }
            }

            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LOW_PROFILE
                )
        } else {
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = lp
            @Suppress("DEPRECATION")
            window.clearFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_FULLSCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            )

            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.insetsController?.show(
                    WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars()
                )
            }
            windowInsetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}
