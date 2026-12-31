package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val JarvisColorScheme = darkColorScheme(
    primary = ArcCyan,
    onPrimary = Color(0xFF002026),
    primaryContainer = ArcCyanContainer,
    onPrimaryContainer = ArcCyan,
    secondary = SignalAmber,
    onSecondary = Color(0xFF2B1800),
    secondaryContainer = SignalAmberContainer,
    onSecondaryContainer = SignalAmber,
    tertiary = PulseEmerald,
    onTertiary = Color(0xFF002418),
    tertiaryContainer = PulseEmeraldContainer,
    onTertiaryContainer = PulseEmerald,
    background = ObsidianVoid,
    onBackground = HudTextPrimary,
    surface = ObsidianSurface,
    onSurface = HudTextPrimary,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = HudTextSecondary,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianCard,
    surfaceContainerHigh = ObsidianCardElevated,
    surfaceContainerHighest = Color(0xFF1D2940),
    outline = ObsidianBorder,
    outlineVariant = ObsidianBorderActive,
    error = ShieldCrimson,
    onError = Color(0xFF330007),
    errorContainer = ShieldCrimsonContainer,
    onErrorContainer = ShieldCrimson,
)

private val JarvisShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JarvisColorScheme,
        typography = JarvisTypography,
        shapes = JarvisShapes,
        content = content
    )
}
