package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorSurfaceHighest = androidx.compose.ui.graphics.Color(0xFF23344F)
private val ColorOutlineSubtle = androidx.compose.ui.graphics.Color(0xFF1A283D)

private val SkyDeckDarkColorScheme = darkColorScheme(
    primary = AvionicsCyan,
    onPrimary = ObsidianCanvas,
    primaryContainer = AvionicsCyanContainer,
    onPrimaryContainer = AvionicsCyan,
    secondary = CockpitAmber,
    onSecondary = ObsidianCanvas,
    secondaryContainer = CockpitAmberContainer,
    onSecondaryContainer = CockpitAmber,
    tertiary = MvfrSkyBlue,
    onTertiary = ObsidianCanvas,
    tertiaryContainer = MvfrContainer,
    onTertiaryContainer = MvfrSkyBlue,
    background = ObsidianCanvas,
    onBackground = IceWhite,
    surface = MidnightGlass,
    onSurface = IceWhite,
    surfaceVariant = CockpitPanel,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = ObsidianCanvas,
    surfaceContainerLow = MidnightGlass,
    surfaceContainer = CockpitPanel,
    surfaceContainerHigh = CockpitPanelRaised,
    surfaceContainerHighest = ColorSurfaceHighest,
    outline = GlassBorder,
    outlineVariant = ColorOutlineSubtle,
    error = IfrCrimson,
    onError = ObsidianCanvas,
    errorContainer = IfrContainer,
    onErrorContainer = IfrCrimson,
)

val SkyDeckShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun SkyDeckTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SkyDeckDarkColorScheme,
        typography = SkyDeckTypography,
        shapes = SkyDeckShapes,
        content = content,
    )
}
