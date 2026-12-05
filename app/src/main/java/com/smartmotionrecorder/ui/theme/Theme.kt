package com.smartmotionrecorder.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val ObsidianColorScheme = darkColorScheme(
    primary = AppColors.CyanPrimary,
    onPrimary = AppColors.OnCyanPrimary,
    primaryContainer = AppColors.CyanContainer,
    onPrimaryContainer = AppColors.OnCyanContainer,
    secondary = AppColors.IndigoSecondary,
    onSecondary = AppColors.OnIndigoSecondary,
    secondaryContainer = AppColors.IndigoContainer,
    onSecondaryContainer = AppColors.OnIndigoContainer,
    tertiary = AppColors.WarningAmber,
    onTertiary = AppColors.OnWarningAmber,
    tertiaryContainer = AppColors.WarningAmberContainer,
    onTertiaryContainer = AppColors.WarningAmber,
    background = AppColors.ObsidianBg,
    onBackground = AppColors.TextPrimary,
    surface = AppColors.SurfaceCard,
    onSurface = AppColors.TextPrimary,
    surfaceVariant = AppColors.SurfaceCardElevated,
    onSurfaceVariant = AppColors.TextSecondary,
    outline = AppColors.SurfaceBorder,
    outlineVariant = AppColors.SurfaceBorderSubtle,
    error = AppColors.StatusRecording,
    onError = AppColors.OnStatusRecording,
    errorContainer = AppColors.StatusRecordingContainer,
    onErrorContainer = AppColors.TextPrimary
)

@Composable
fun MotionRecorderTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ObsidianColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
