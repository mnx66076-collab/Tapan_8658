package com.example.mikasa.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MikasaDarkScheme = darkColorScheme(
    primary = MikasaAccent,
    onPrimary = MikasaAccentFg,
    primaryContainer = MikasaSubtle,
    onPrimaryContainer = MikasaFg,
    secondary = MikasaFg,
    onSecondary = MikasaBg,
    secondaryContainer = MikasaSubtle,
    onSecondaryContainer = MikasaFg,
    tertiary = MikasaOk,
    onTertiary = MikasaBg,
    background = MikasaBg,
    onBackground = MikasaFg,
    surface = MikasaBg,
    onSurface = MikasaFg,
    surfaceVariant = MikasaElevated,
    onSurfaceVariant = MikasaMuted,
    surfaceContainerLowest = MikasaBg,
    surfaceContainerLow = MikasaElevated,
    surfaceContainer = MikasaElevated,
    surfaceContainerHigh = MikasaSubtle,
    surfaceContainerHighest = MikasaLine,
    outline = MikasaLine,
    outlineVariant = MikasaLine,
    error = MikasaAccent,
    onError = MikasaAccentFg,
)

private val MikasaShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun MikasaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MikasaDarkScheme,
        typography = MikasaTypography,
        shapes = MikasaShapes,
        content = content,
    )
}
