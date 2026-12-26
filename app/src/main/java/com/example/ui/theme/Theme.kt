package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ParkWatchDarkColorScheme = darkColorScheme(
    primary = SignalEmerald,
    onPrimary = ObsidianSlate,
    primaryContainer = SignalEmeraldContainer,
    onPrimaryContainer = SignalEmerald,
    secondary = TelemetryAmber,
    onSecondary = ObsidianSlate,
    secondaryContainer = TelemetryAmberContainer,
    onSecondaryContainer = TelemetryAmber,
    tertiary = RadarCyan,
    onTertiary = ObsidianSlate,
    tertiaryContainer = RadarCyanContainer,
    onTertiaryContainer = RadarCyan,
    background = ObsidianSlate,
    onBackground = TextPrimary,
    surface = GunmetalSurface,
    onSurface = TextPrimary,
    surfaceVariant = SteelPanel,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianSlate,
    surfaceContainerLow = GunmetalSurface,
    surfaceContainer = SteelPanel,
    surfaceContainerHigh = ElevatedSteel,
    surfaceContainerHighest = HairlineBezel,
    outline = HairlineBezel,
    outlineVariant = SteelPanel,
    error = RecCrimson,
    onError = ObsidianSlate,
    errorContainer = RecCrimsonContainer,
    onErrorContainer = RecCrimson
)

val ParkWatchShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ParkWatchTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ParkWatchDarkColorScheme,
        typography = ParkWatchTypography,
        shapes = ParkWatchShapes,
        content = content
    )
}
