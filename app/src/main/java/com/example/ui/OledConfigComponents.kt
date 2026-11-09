package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessLow
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.OledShieldSettings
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
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun OledTelemetryStrip(
    uiState: OledShieldUiState,
    modifier: Modifier = Modifier
) {
    val brightnessPercent = ((uiState.activeBrightnessLevel / 255f) * 100f).roundToInt()
    val formattedProtectedTime = formatDurationCompact(
        uiState.settings.totalProtectedSeconds + uiState.blackoutElapsedSeconds
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("telemetry_strip_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = DeepCarbon),
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.section_telemetry),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Surface(
                    color = if (uiState.isBlackoutActive) NightVisionRedDim else ElevatedSlate,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = if (uiState.isBlackoutActive) "0.0% SUBPIXELS" else "MODO ESCUDO",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (uiState.isBlackoutActive) NightVisionRed else TacticalAmber,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TelemetryMetricBox(
                    label = stringResource(R.string.telemetry_apl_label),
                    value = stringResource(R.string.telemetry_apl_value),
                    accentColor = StatusGreen,
                    modifier = Modifier.weight(1f)
                )
                TelemetryMetricBox(
                    label = stringResource(R.string.telemetry_brightness_label),
                    value = stringResource(R.string.telemetry_brightness_value),
                    accentColor = NightVisionRed,
                    modifier = Modifier.weight(1f)
                )
                TelemetryMetricBox(
                    label = stringResource(R.string.telemetry_saved_brightness_label),
                    value = "$brightnessPercent%",
                    accentColor = TacticalAmber,
                    modifier = Modifier.weight(1f)
                )
                TelemetryMetricBox(
                    label = stringResource(R.string.telemetry_protected_time_label),
                    value = formattedProtectedTime,
                    accentColor = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun TelemetryMetricBox(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(PitchBlack)
            .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = accentColor
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = TextMuted,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
fun PermissionsReadinessSection(
    hasOverlayPermission: Boolean,
    hasWriteSettingsPermission: Boolean,
    onRequestOverlayPermission: () -> Unit,
    onRequestWriteSettingsPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("permissions_section_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = DeepCarbon),
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.section_permissions),
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(12.dp))

            PermissionItemRow(
                icon = Icons.Default.Layers,
                title = stringResource(R.string.perm_overlay_title),
                subtitle = if (hasOverlayPermission) {
                    stringResource(R.string.perm_overlay_granted)
                } else {
                    stringResource(R.string.perm_overlay_missing)
                },
                isGranted = hasOverlayPermission,
                onActionClick = onRequestOverlayPermission,
                testTag = "perm_overlay_button"
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = BorderSubtle
            )

            PermissionItemRow(
                icon = Icons.Default.BrightnessLow,
                title = stringResource(R.string.perm_brightness_title),
                subtitle = if (hasWriteSettingsPermission) {
                    stringResource(R.string.perm_brightness_granted)
                } else {
                    stringResource(R.string.perm_brightness_missing)
                },
                isGranted = hasWriteSettingsPermission,
                onActionClick = onRequestWriteSettingsPermission,
                testTag = "perm_brightness_button"
            )
        }
    }
}

@Composable
private fun PermissionItemRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    isGranted: Boolean,
    onActionClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (isGranted) StatusGreenDim else TacticalAmberDim),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (isGranted) StatusGreen else TacticalAmber,
                modifier = Modifier.size(22.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isGranted) StatusGreen else TextSecondary
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        if (isGranted) {
            Surface(
                color = StatusGreenDim,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .clickable(onClick = onActionClick)
                    .testTag(testTag)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = stringResource(R.string.perm_action_ok),
                        tint = StatusGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.perm_action_ok),
                        style = MaterialTheme.typography.labelLarge,
                        color = StatusGreen
                    )
                }
            }
        } else {
            FilledTonalButton(
                onClick = onActionClick,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = NightVisionRed,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag(testTag)
            ) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.perm_action_grant),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
fun OledCalibrationSection(
    settings: OledShieldSettings,
    onWakeModeChange: (Boolean) -> Unit,
    onPureBlackChange: (Boolean) -> Unit,
    onForceMinBrightnessChange: (Boolean) -> Unit,
    onHapticChange: (Boolean) -> Unit,
    onIdleOpacityChange: (Float) -> Unit,
    onBubbleSizeChange: (Int) -> Unit,
    onCornerChange: (OverlayCorner) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("oled_calibration_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = DeepCarbon),
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.section_oled_settings),
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 1. Instant Wake-Up Mode Selector (1 Tap vs Double Tap)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.TouchApp,
                    contentDescription = null,
                    tint = NightVisionRed,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.setting_wake_mode_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.setting_wake_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModeOptionPill(
                    label = stringResource(R.string.setting_wake_single_tap),
                    selected = settings.wakeOnSingleTap,
                    onClick = { onWakeModeChange(true) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("wake_single_tap_option")
                )
                ModeOptionPill(
                    label = stringResource(R.string.setting_wake_double_tap),
                    selected = !settings.wakeOnSingleTap,
                    onClick = { onWakeModeChange(false) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("wake_double_tap_option")
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 16.dp),
                color = BorderSubtle
            )

            // 2. Pure Black (#000000) vs Orbital Dot
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.DarkMode,
                    contentDescription = null,
                    tint = TacticalAmber,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.setting_pixel_orbit_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.setting_pixel_orbit_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModeOptionPill(
                    label = stringResource(R.string.setting_pure_black_mode),
                    selected = settings.pureBlackZeroPixels,
                    onClick = { onPureBlackChange(true) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pure_black_mode_option")
                )
                ModeOptionPill(
                    label = stringResource(R.string.setting_orbit_dot_mode),
                    selected = !settings.pureBlackZeroPixels,
                    onClick = { onPureBlackChange(false) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("orbit_dot_mode_option")
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 16.dp),
                color = BorderSubtle
            )

            // 3. Initial Corner Selector + Bubble Preview
            Text(
                text = stringResource(R.string.setting_corner_title),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CornerChip(
                        label = stringResource(R.string.corner_top_left),
                        selected = settings.initialCorner == OverlayCorner.TOP_LEFT,
                        onClick = { onCornerChange(OverlayCorner.TOP_LEFT) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("corner_top_left_chip")
                    )
                    CornerChip(
                        label = stringResource(R.string.corner_top_right),
                        selected = settings.initialCorner == OverlayCorner.TOP_RIGHT,
                        onClick = { onCornerChange(OverlayCorner.TOP_RIGHT) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("corner_top_right_chip")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CornerChip(
                        label = stringResource(R.string.corner_bottom_left),
                        selected = settings.initialCorner == OverlayCorner.BOTTOM_LEFT,
                        onClick = { onCornerChange(OverlayCorner.BOTTOM_LEFT) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("corner_bottom_left_chip")
                    )
                    CornerChip(
                        label = stringResource(R.string.corner_bottom_right),
                        selected = settings.initialCorner == OverlayCorner.BOTTOM_RIGHT,
                        onClick = { onCornerChange(OverlayCorner.BOTTOM_RIGHT) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("corner_bottom_right_chip")
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 4. Idle Opacity & Size Sliders with Live Trigger Bubble Preview
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(PitchBlack)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Live preview of the floating trigger icon at chosen opacity
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(DeepCarbon),
                    contentAlignment = Alignment.Center
                ) {
                    TriggerBubblePreviewCanvas(
                        sizeDp = settings.bubbleSizeDp,
                        opacity = settings.bubbleIdleOpacity
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.setting_bubble_opacity_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "${(settings.bubbleIdleOpacity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = NightVisionRed
                        )
                    }
                    Slider(
                        value = settings.bubbleIdleOpacity,
                        onValueChange = onIdleOpacityChange,
                        valueRange = 0.10f..0.85f,
                        colors = SliderDefaults.colors(
                            thumbColor = NightVisionRed,
                            activeTrackColor = NightVisionRed,
                            inactiveTrackColor = ElevatedSlate
                        ),
                        modifier = Modifier.testTag("bubble_opacity_slider")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.setting_bubble_size_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "${settings.bubbleSizeDp} dp",
                            style = MaterialTheme.typography.labelLarge,
                            color = TacticalAmber
                        )
                    }
                    Slider(
                        value = settings.bubbleSizeDp.toFloat(),
                        onValueChange = { onBubbleSizeChange(it.roundToInt()) },
                        valueRange = 44f..68f,
                        colors = SliderDefaults.colors(
                            thumbColor = TacticalAmber,
                            activeTrackColor = TacticalAmber,
                            inactiveTrackColor = ElevatedSlate
                        ),
                        modifier = Modifier.testTag("bubble_size_slider")
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 16.dp),
                color = BorderSubtle
            )

            // 5. Minimum Hardware Brightness Switch
            ToggleSettingRow(
                icon = Icons.Default.BrightnessLow,
                title = stringResource(R.string.setting_auto_dim_hardware_title),
                description = stringResource(R.string.setting_auto_dim_hardware_desc),
                checked = settings.forceMinimumHardwareBrightness,
                onCheckedChange = onForceMinBrightnessChange,
                testTag = "force_min_brightness_switch"
            )

            Spacer(modifier = Modifier.height(12.dp))

            // 6. Haptic Confirmation Switch
            ToggleSettingRow(
                icon = Icons.Default.Vibration,
                title = stringResource(R.string.setting_haptic_title),
                description = stringResource(R.string.setting_haptic_desc),
                checked = settings.hapticFeedbackEnabled,
                onCheckedChange = onHapticChange,
                testTag = "haptic_feedback_switch"
            )
        }
    }
}

@Composable
private fun TriggerBubblePreviewCanvas(
    sizeDp: Int,
    opacity: Float
) {
    val previewScale = (sizeDp / 68f).coerceIn(0.60f, 1.0f)
    Canvas(
        modifier = Modifier
            .size(48.dp)
            .alpha(opacity)
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val radius = (size.minDimension / 2f) * previewScale

        drawCircle(color = Color(0xFF0D0D0F), radius = radius, center = Offset(cx, cy))
        drawCircle(
            color = Color(0xFFFF3B30),
            radius = radius - 2.dp.toPx(),
            center = Offset(cx, cy),
            style = Stroke(width = 2.dp.toPx())
        )
        val innerR = radius * 0.72f
        drawArc(
            color = Color(0xFFFF9F0A),
            startAngle = -35f,
            sweepAngle = 70f,
            useCenter = false,
            topLeft = Offset(cx - innerR, cy - innerR),
            size = Size(innerR * 2f, innerR * 2f),
            style = Stroke(width = 1.4.dp.toPx())
        )
        drawArc(
            color = Color(0xFFFF9F0A),
            startAngle = 145f,
            sweepAngle = 70f,
            useCenter = false,
            topLeft = Offset(cx - innerR, cy - innerR),
            size = Size(innerR * 2f, innerR * 2f),
            style = Stroke(width = 1.4.dp.toPx())
        )
        val moonR = radius * 0.42f
        drawCircle(color = Color(0xFFFF3B30), radius = moonR, center = Offset(cx, cy))
        drawCircle(
            color = Color(0xFF0D0D0F),
            radius = moonR * 0.82f,
            center = Offset(cx + moonR * 0.42f, cy - moonR * 0.22f)
        )
    }
}

@Composable
private fun ModeOptionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) NightVisionRedDim else PitchBlack,
        label = "pillBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) NightVisionRed else BorderSubtle,
        label = "pillBorder"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) TextPrimary else TextSecondary,
        label = "pillText"
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun CornerChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (selected) TacticalAmber else BorderSubtle
    val bgColor = if (selected) TacticalAmberDim else PitchBlack

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) TacticalAmber else TextSecondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ToggleSettingRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (checked) NightVisionRed else TextMuted,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = NightVisionRed,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = PitchBlack,
                uncheckedBorderColor = BorderSubtle
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
fun OpenCameraWorkflowCard(
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("workflow_guide_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = DeepCarbon),
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = null,
                    tint = TacticalAmber,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.section_workflow_guide),
                    style = MaterialTheme.typography.labelMedium,
                    color = TacticalAmber
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            WorkflowStepItem(
                title = stringResource(R.string.step_1_title),
                description = stringResource(R.string.step_1_desc)
            )
            Spacer(modifier = Modifier.height(10.dp))
            WorkflowStepItem(
                title = stringResource(R.string.step_2_title),
                description = stringResource(R.string.step_2_desc)
            )
            Spacer(modifier = Modifier.height(10.dp))
            WorkflowStepItem(
                title = stringResource(R.string.step_3_title),
                description = stringResource(R.string.step_3_desc)
            )
        }
    }
}

@Composable
private fun WorkflowStepItem(
    title: String,
    description: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(PitchBlack)
            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
            .padding(12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )
    }
}

/**
 * Full-screen True-Black (#000000) In-App Blackout Curtain with Pixel Orbit
 * and 1-tap / 2-tap instant wake-up so the user can test or use the blackout curtain immediately.
 */
@Composable
fun InAppBlackoutCurtainOverlay(
    wakeOnSingleTap: Boolean,
    pureBlackZeroPixels: Boolean,
    elapsedSeconds: Long,
    onWakeUp: () -> Unit
) {
    BackHandler(onBack = onWakeUp)

    val view = LocalView.current

    DisposableEffect(view) {
        val applyImmersive = {
            @Suppress("DEPRECATION")
            val flags = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LOW_PROFILE
                )
            @Suppress("DEPRECATION")
            view.systemUiVisibility = flags
            @Suppress("DEPRECATION")
            view.rootView.systemUiVisibility = flags

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                view.windowInsetsController?.let { controller ->
                    controller.systemBarsBehavior =
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(
                        WindowInsets.Type.statusBars()
                            or WindowInsets.Type.navigationBars()
                            or WindowInsets.Type.systemBars()
                            or WindowInsets.Type.captionBar()
                    )
                }
            }
        }

        applyImmersive()
        onDispose { }
    }

    var showInitialHint by remember { mutableStateOf(true) }
    var showDoubleTapHint by remember { mutableStateOf(false) }
    var lastTapTimeMs by remember { mutableLongStateOf(0L) }
    var orbitStep by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        delay(1600L)
        showInitialHint = false
    }

    LaunchedEffect(elapsedSeconds) {
        if (elapsedSeconds > 0 && elapsedSeconds % 15L == 0L) {
            orbitStep = (orbitStep + 1) % 24
        }
    }

    LaunchedEffect(showDoubleTapHint) {
        if (showDoubleTapHint) {
            delay(1100L)
            showDoubleTapHint = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PitchBlack)
            .testTag("in_app_blackout_curtain")
            .pointerInput(wakeOnSingleTap) {
                detectTapGestures(
                    onPress = {
                        if (wakeOnSingleTap) {
                            onWakeUp()
                        } else {
                            val now = System.currentTimeMillis()
                            if (now - lastTapTimeMs <= 420L) {
                                lastTapTimeMs = 0L
                                onWakeUp()
                            } else {
                                lastTapTimeMs = now
                                showDoubleTapHint = true
                            }
                        }
                    }
                )
            }
    ) {
        if (showInitialHint || showDoubleTapHint || !pureBlackZeroPixels) {
            val angleA = Math.toRadians((orbitStep * 15).toDouble())
            val angleB = Math.toRadians((orbitStep * 25 + 45).toDouble())
            val biasX = (cos(angleA) * 0.45).toFloat()
            val biasY = (sin(angleB) * 0.45).toFloat()

            Column(
                modifier = Modifier
                    .align(
                        androidx.compose.ui.BiasAlignment(
                            horizontalBias = biasX,
                            verticalBias = biasY
                        )
                    )
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (showInitialHint) {
                    Text(
                        text = if (wakeOnSingleTap) {
                            stringResource(R.string.in_app_test_hint_single)
                        } else {
                            stringResource(R.string.in_app_test_hint_double)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = NightVisionRed.copy(alpha = 0.32f),
                        textAlign = TextAlign.Center
                    )
                } else if (showDoubleTapHint) {
                    Text(
                        text = "TOQUE 2X RÁPIDO PARA RETOMAR",
                        style = MaterialTheme.typography.labelMedium,
                        color = NightVisionRed.copy(alpha = 0.35f),
                        textAlign = TextAlign.Center
                    )
                } else if (!pureBlackZeroPixels) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(NightVisionRed.copy(alpha = 0.22f))
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val mins = elapsedSeconds / 60
                    val secs = elapsedSeconds % 60
                    Text(
                        text = String.format("%02d:%02d", mins, secs),
                        style = MaterialTheme.typography.labelMedium,
                        color = NightVisionRed.copy(alpha = 0.22f)
                    )
                }
            }
        }
    }
}

fun formatDurationCompact(totalSeconds: Long): String {
    if (totalSeconds <= 0L) return "0s"
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m ${seconds}s"
        else -> "${seconds}s"
    }
}
