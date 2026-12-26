package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val GateLockDarkColorScheme = darkColorScheme(
    primary = ElectricMint,
    onPrimary = DeepCharcoal,
    primaryContainer = ElectricMintDim,
    onPrimaryContainer = ElectricMint,
    secondary = WarningAmber,
    onSecondary = DeepCharcoal,
    secondaryContainer = WarningAmberDim,
    onSecondaryContainer = WarningAmber,
    tertiary = LockedCrimson,
    onTertiary = TextPrimary,
    tertiaryContainer = LockedCrimsonDim,
    onTertiaryContainer = LockedCrimson,
    error = LockedCrimson,
    onError = TextPrimary,
    errorContainer = LockedCrimsonDim,
    onErrorContainer = LockedCrimson,
    background = DeepCharcoal,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateElevated,
    onSurfaceVariant = TextSecondary,
    outline = SubtleBorder,
    outlineVariant = SubtleBorder
)

val GateLockShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun GateLockTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GateLockDarkColorScheme,
        typography = GateLockTypography,
        shapes = GateLockShapes,
        content = content
    )
}
