package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val OledDarkroomColorScheme = darkColorScheme(
    primary = NightVisionRed,
    onPrimary = Color.White,
    primaryContainer = NightVisionRedDim,
    onPrimaryContainer = TextPrimary,
    secondary = TacticalAmber,
    onSecondary = PitchBlack,
    secondaryContainer = TacticalAmberDim,
    onSecondaryContainer = TextPrimary,
    tertiary = StatusGreen,
    onTertiary = PitchBlack,
    background = PitchBlack,
    onBackground = TextPrimary,
    surface = DeepCarbon,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedSlate,
    onSurfaceVariant = TextSecondary,
    outline = BorderSubtle,
    error = WarningCrimson
)

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit,
) {
    // Strictly enforce True-Black OLED Darkroom theme to minimize subpixel wear
    MaterialTheme(
        colorScheme = OledDarkroomColorScheme,
        typography = Typography,
        content = content
    )
}
