package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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

            // Apply hardware window brightness override (0.0f) & immersive bars during In-App Blackout Test
            LaunchedEffect(uiState.isInAppBlackoutPreview, uiState.settings.forceMinimumHardwareBrightness) {
                val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
                val lp = window.attributes
                if (uiState.isInAppBlackoutPreview) {
                    lp.screenBrightness = if (uiState.settings.forceMinimumHardwareBrightness) {
                        0.0f
                    } else {
                        WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    }
                    window.attributes = lp
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    windowInsetsController.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    window.attributes = lp
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    windowInsetsController.show(WindowInsetsCompat.Type.systemBars())
                }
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
                        viewModel.exitInAppBlackoutPreview()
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
}
