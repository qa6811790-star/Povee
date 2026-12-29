package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val PowerEngineColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = NavyVoid,
    primaryContainer = CyanContainer,
    onPrimaryContainer = ElectricCyan,
    secondary = BluePurple,
    onSecondary = TextPrimary,
    secondaryContainer = BluePurpleContainer,
    onSecondaryContainer = BluePurpleSoft,
    tertiary = NeonMint,
    onTertiary = NavyVoid,
    tertiaryContainer = MintContainer,
    onTertiaryContainer = NeonMint,
    background = NavyVoid,
    onBackground = TextPrimary,
    surface = NavySurface,
    onSurface = TextPrimary,
    surfaceVariant = NavyElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = NavyVoid,
    surfaceContainerLow = NavySurface,
    surfaceContainer = NavyElevated,
    surfaceContainerHigh = NavyCardHigh,
    surfaceContainerHighest = NavyCardHigh,
    outline = NavyOutline,
    outlineVariant = NavyOutlineSubtle,
    error = AlertCoral,
    onError = NavyVoid,
    errorContainer = CoralContainer,
    onErrorContainer = AlertCoral
)

private val PowerEngineShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PowerEngineTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = PowerEngineColorScheme,
        typography = PowerEngineTypography,
        shapes = PowerEngineShapes,
        content = content
    )
}
