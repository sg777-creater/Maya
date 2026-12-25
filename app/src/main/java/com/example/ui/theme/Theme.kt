package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MayaDarkColorScheme = darkColorScheme(
    primary = NeuralCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = NeuralCyanContainer,
    onPrimaryContainer = NeuralCyan,
    secondary = NeuralViolet,
    onSecondary = InkPrimary,
    secondaryContainer = NeuralVioletContainer,
    onSecondaryContainer = InkPrimary,
    tertiary = NeuralAmber,
    onTertiary = ObsidianVoid,
    tertiaryContainer = NeuralAmberContainer,
    onTertiaryContainer = NeuralAmber,
    background = ObsidianVoid,
    onBackground = InkPrimary,
    surface = ObsidianDeep,
    onSurface = InkPrimary,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianDeep,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianSurfaceElevated,
    surfaceContainerHighest = ObsidianSurfaceHighlight,
    outline = HudHairline,
    outlineVariant = ObsidianSurfaceHighlight,
    error = NeuralCoral,
    onError = ObsidianVoid,
    errorContainer = NeuralCoralContainer,
    onErrorContainer = NeuralCoral
)

val MayaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MayaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MayaDarkColorScheme,
        typography = MayaTypography,
        shapes = MayaShapes,
        content = content
    )
}
