package com.kilowhat.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = SparkTeal,
    onPrimary = Color.White,
    primaryContainer = SparkCyanFixed,
    onPrimaryContainer = SparkOnCyanFixed,
    secondary = SparkTeal,
    onSecondary = Color.White,
    secondaryContainer = SparkCyanFixed,
    onSecondaryContainer = SparkOnCyanFixedVariant,
    tertiary = SparkCyan,
    onTertiary = SparkOnCyanFixed,
    background = SparkBackgroundLight,
    onBackground = SparkOnSurfaceLight,
    surface = SparkSurfaceLowestLight,
    onSurface = SparkOnSurfaceLight,
    surfaceVariant = SparkSurfaceContainerLight,
    onSurfaceVariant = SparkOnSurfaceVariantLight,
    surfaceContainerLowest = SparkSurfaceLowestLight,
    surfaceContainerLow = SparkSurfaceLowLight,
    surfaceContainer = SparkSurfaceContainerLight,
    surfaceContainerHigh = SparkSurfaceHighLight,
    surfaceContainerHighest = SparkSurfaceHighestLight,
    outline = SparkOutline,
    outlineVariant = SparkOutlineVariant,
    error = SparkError,
    onError = Color.White,
    errorContainer = SparkErrorContainer,
    onErrorContainer = SparkOnErrorContainer
)

private val DarkColors = darkColorScheme(
    primary = SparkCyan,
    onPrimary = SparkOnCyanFixed,
    primaryContainer = SparkOnCyanFixedVariant,
    onPrimaryContainer = SparkCyanFixed,
    secondary = SparkCyanFixedDim,
    onSecondary = SparkOnCyanFixed,
    secondaryContainer = SparkOnCyanFixedVariant,
    onSecondaryContainer = SparkCyanFixed,
    tertiary = SparkCyan,
    onTertiary = SparkOnCyanFixed,
    background = SparkBackgroundDark,
    onBackground = SparkOnSurfaceDark,
    surface = SparkSurfaceDark,
    onSurface = SparkOnSurfaceDark,
    surfaceVariant = SparkSurfaceContainerDark,
    onSurfaceVariant = SparkOnSurfaceVariantDark,
    surfaceContainerLowest = SparkSurfaceDark,
    surfaceContainerLow = SparkSurfaceLowDark,
    surfaceContainer = SparkSurfaceContainerDark,
    surfaceContainerHigh = SparkSurfaceHighDark,
    surfaceContainerHighest = SparkSurfaceHighestDark,
    outline = Color(0xFF8B93A7),
    outlineVariant = Color(0xFF2B3F5C),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = SparkErrorContainer
)

@Composable
fun SparkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SparkTypography,
        content = content
    )
}
