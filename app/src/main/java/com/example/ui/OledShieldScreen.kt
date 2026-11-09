package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.OverlayCorner
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DeepCarbon
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.NightVisionRed
import com.example.ui.theme.NightVisionRedDim
import com.example.ui.theme.PitchBlack
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusGreenDim
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalAmberDim
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun OledShieldScreen(
    uiState: OledShieldUiState,
    onToggleShield: () -> Unit,
    onLaunchCameraWithShield: () -> Unit,
    onTestBlackoutNow: () -> Unit,
    onExitInAppBlackout: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestWriteSettingsPermission: () -> Unit,
    onWakeModeChange: (Boolean) -> Unit,
    onPureBlackChange: (Boolean) -> Unit,
    onForceMinBrightnessChange: (Boolean) -> Unit,
    onHapticChange: (Boolean) -> Unit,
    onIdleOpacityChange: (Float) -> Unit,
    onBubbleSizeChange: (Int) -> Unit,
    onCornerChange: (OverlayCorner) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PitchBlack)
    ) {
        if (uiState.isInAppBlackoutPreview || uiState.isBlackoutActive) {
            InAppBlackoutCurtainOverlay(
                wakeOnSingleTap = uiState.settings.wakeOnSingleTap,
                pureBlackZeroPixels = uiState.settings.pureBlackZeroPixels,
                elapsedSeconds = uiState.blackoutElapsedSeconds,
                onWakeUp = onExitInAppBlackout
            )
        } else {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = PitchBlack,
                contentWindowInsets = WindowInsets.safeDrawing
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 620.dp)
                            .testTag("main_oled_list"),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = 32.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            TopDarkroomHeader(
                                isServiceRunning = uiState.isServiceRunning,
                                isBlackoutActive = uiState.isBlackoutActive
                            )
                        }

                        item {
                            HeroShieldCommandDeck(
                                uiState = uiState,
                                onToggleShield = onToggleShield,
                                onLaunchCameraWithShield = onLaunchCameraWithShield,
                                onTestBlackoutNow = onTestBlackoutNow
                            )
                        }

                        item {
                            OledTelemetryStrip(uiState = uiState)
                        }

                        item {
                            PermissionsReadinessSection(
                                hasOverlayPermission = uiState.hasOverlayPermission,
                                hasWriteSettingsPermission = uiState.hasWriteSettingsPermission,
                                onRequestOverlayPermission = onRequestOverlayPermission,
                                onRequestWriteSettingsPermission = onRequestWriteSettingsPermission
                            )
                        }

                        item {
                            OledCalibrationSection(
                                settings = uiState.settings,
                                onWakeModeChange = onWakeModeChange,
                                onPureBlackChange = onPureBlackChange,
                                onForceMinBrightnessChange = onForceMinBrightnessChange,
                                onHapticChange = onHapticChange,
                                onIdleOpacityChange = onIdleOpacityChange,
                                onBubbleSizeChange = onBubbleSizeChange,
                                onCornerChange = onCornerChange
                            )
                        }

                        item {
                            OpenCameraWorkflowCard()
                        }

                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "OLED SHIELD v${com.example.BuildConfig.VERSION_NAME} (${com.example.BuildConfig.VERSION_CODE}) • GITHUB ACTIONS CI/CD",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopDarkroomHeader(
    isServiceRunning: Boolean,
    isBlackoutActive: Boolean
) {
    val badgeBg by animateColorAsState(
        targetValue = when {
            isBlackoutActive -> NightVisionRedDim
            isServiceRunning -> StatusGreenDim
            else -> ElevatedSlate
        },
        label = "badgeBg"
    )
    val badgeColor by animateColorAsState(
        targetValue = when {
            isBlackoutActive -> NightVisionRed
            isServiceRunning -> StatusGreen
            else -> TextSecondary
        },
        label = "badgeColor"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = NightVisionRed,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.header_subtitle),
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
        }

        Surface(
            color = badgeBg,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(badgeColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = when {
                        isBlackoutActive -> stringResource(R.string.status_blackout)
                        isServiceRunning -> stringResource(R.string.status_active)
                        else -> stringResource(R.string.status_standby)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = badgeColor
                )
            }
        }
    }
}

@Composable
private fun HeroShieldCommandDeck(
    uiState: OledShieldUiState,
    onToggleShield: () -> Unit,
    onLaunchCameraWithShield: () -> Unit,
    onTestBlackoutNow: () -> Unit
) {
    val borderStrokeColor by animateColorAsState(
        targetValue = if (uiState.isServiceRunning) StatusGreen.copy(alpha = 0.65f) else BorderSubtle,
        label = "heroBorder"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hero_command_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = DeepCarbon),
        border = BorderStroke(1.5.dp, borderStrokeColor)
    ) {
        Column {
            // Hero Banner with darkroom radial/linear gradient overlay
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_oled_shield_banner),
                    contentDescription = stringResource(R.string.app_name),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    PitchBlack.copy(alpha = 0.25f),
                                    DeepCarbon.copy(alpha = 0.95f)
                                )
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = when {
                            uiState.isBlackoutActive -> stringResource(R.string.hero_title_blackout)
                            uiState.isServiceRunning -> stringResource(R.string.hero_title_active)
                            else -> stringResource(R.string.hero_title_inactive)
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = if (uiState.isServiceRunning) {
                        stringResource(R.string.hero_desc_active)
                    } else {
                        stringResource(R.string.hero_desc_inactive)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Primary Action: Activate / Stop Floating Shield
                Button(
                    onClick = onToggleShield,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("toggle_shield_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (uiState.isServiceRunning) ElevatedSlate else NightVisionRed,
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.PowerSettingsNew,
                        contentDescription = null,
                        tint = if (uiState.isServiceRunning) TacticalAmber else Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (uiState.isServiceRunning) {
                            stringResource(R.string.btn_deactivate_shield)
                        } else {
                            stringResource(R.string.btn_activate_shield)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Secondary Actions Row: OpenCamera + Shield AND Instant Blackout Test
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onLaunchCameraWithShield,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("open_camera_with_shield_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, TacticalAmber.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = TacticalAmberDim.copy(alpha = 0.45f),
                            contentColor = TacticalAmber
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (uiState.isOpenCameraInstalled) {
                                stringResource(R.string.btn_open_camera)
                            } else {
                                stringResource(R.string.btn_open_system_camera)
                            },
                            style = MaterialTheme.typography.labelMedium
                        )
                    }

                    OutlinedButton(
                        onClick = onTestBlackoutNow,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("test_blackout_now_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NightVisionRed.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = PitchBlack,
                            contentColor = TextPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.DarkMode,
                            contentDescription = null,
                            tint = NightVisionRed,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.btn_test_in_app_blackout),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}
