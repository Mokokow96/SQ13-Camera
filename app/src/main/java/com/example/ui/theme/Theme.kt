package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val Sq11DarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianCanvas,
    primaryContainer = ElectricCyanDim,
    onPrimaryContainer = ElectricCyan,
    secondary = SignalEmerald,
    onSecondary = ObsidianCanvas,
    secondaryContainer = SignalEmeraldDim,
    onSecondaryContainer = SignalEmerald,
    tertiary = AmberWarning,
    onTertiary = ObsidianCanvas,
    tertiaryContainer = AmberWarningDim,
    onTertiaryContainer = AmberWarning,
    error = CinemaRed,
    onError = TextPrimary,
    errorContainer = CinemaRedDim,
    onErrorContainer = CinemaRed,
    background = ObsidianCanvas,
    onBackground = TextPrimary,
    surface = CarbonSurface,
    onSurface = TextPrimary,
    surfaceVariant = GraphiteElevated,
    onSurfaceVariant = TextSecondary,
    outline = SlateBorder,
    outlineVariant = SlateBorderSubtle
)

val Sq11Shapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun Sq11ProTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = Sq11DarkColorScheme,
        typography = Sq11Typography,
        shapes = Sq11Shapes,
        content = content
    )
}
