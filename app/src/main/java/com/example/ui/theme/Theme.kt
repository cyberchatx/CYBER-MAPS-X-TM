package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val CyberDarkColorScheme = darkColorScheme(
    primary = CyberCyan,
    onPrimary = CyberOnCyan,
    primaryContainer = CyberCyanContainer,
    onPrimaryContainer = CyberIceWhite,
    secondary = CyberEmerald,
    onSecondary = CyberMidnight,
    secondaryContainer = CyberEmeraldContainer,
    onSecondaryContainer = CyberIceWhite,
    tertiary = CyberMutedSlate,
    background = CyberMidnight,
    onBackground = CyberIceWhite,
    surface = CyberDeepSurface,
    onSurface = CyberIceWhite,
    surfaceVariant = CyberSurfaceElevated,
    onSurfaceVariant = CyberMutedSlate,
    surfaceContainerLowest = CyberMidnight,
    surfaceContainerLow = CyberDeepSurface,
    surfaceContainer = CyberSurfaceElevated,
    surfaceContainerHigh = CyberSurfaceHighest,
    surfaceContainerHighest = CyberSurfaceHighest,
    outline = CyberOutline,
    error = CyberCoralError,
    errorContainer = CyberErrorContainer,
    onError = CyberMidnight,
    onErrorContainer = CyberIceWhite,
)

private val CyberLightColorScheme = lightColorScheme(
    primary = CyberDayPrimary,
    onPrimary = CyberDaySurface,
    primaryContainer = CyberDayPrimaryContainer,
    onPrimaryContainer = CyberDayOnSurface,
    secondary = CyberDaySecondary,
    onSecondary = CyberDaySurface,
    secondaryContainer = CyberDaySecondaryContainer,
    onSecondaryContainer = CyberDayOnSurface,
    tertiary = CyberDayMuted,
    background = CyberDayBackground,
    onBackground = CyberDayOnSurface,
    surface = CyberDaySurface,
    onSurface = CyberDayOnSurface,
    surfaceVariant = CyberDaySurfaceElevated,
    onSurfaceVariant = CyberDayMuted,
    surfaceContainerLowest = CyberDaySurface,
    surfaceContainerLow = CyberDaySurfaceElevated,
    surfaceContainer = CyberDaySurfaceElevated,
    surfaceContainerHigh = CyberDaySurfaceHighest,
    surfaceContainerHighest = CyberDaySurfaceHighest,
    outline = CyberDayOutline,
    error = CyberCoralError,
    errorContainer = CyberErrorContainer,
    onError = CyberDaySurface,
    onErrorContainer = CyberDayOnSurface,
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) CyberDarkColorScheme else CyberLightColorScheme,
        typography = Typography,
        content = content,
    )
}
