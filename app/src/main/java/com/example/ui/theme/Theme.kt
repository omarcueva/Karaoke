package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SplitStageDarkColors = darkColorScheme(
    primary = KaraokeCyan,
    onPrimary = StudioObsidian,
    primaryContainer = KaraokeCyanDim,
    onPrimaryContainer = TextPrimary,
    secondary = OriginalCoral,
    onSecondary = StudioObsidian,
    secondaryContainer = OriginalCoralDim,
    onSecondaryContainer = TextPrimary,
    tertiary = LyricGold,
    onTertiary = StudioObsidian,
    background = StudioObsidian,
    onBackground = TextPrimary,
    surface = StudioSurface,
    onSurface = TextPrimary,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerHigh = StudioSurfaceBright,
    outline = StudioOutline,
    error = ErrorCrimson,
    onError = StudioObsidian
)

private val SplitStageShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun SplitStageTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SplitStageDarkColors,
        typography = SplitStageTypography,
        shapes = SplitStageShapes,
        content = content
    )
}
