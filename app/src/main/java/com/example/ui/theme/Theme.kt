package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val RelayBotDarkColors = darkColorScheme(
    primary = SignalEmerald,
    onPrimary = SignalEmeraldDark,
    primaryContainer = SignalEmeraldContainer,
    onPrimaryContainer = SignalEmeraldSoft,
    secondary = RelayCyan,
    onSecondary = RelayCyanDark,
    secondaryContainer = RelayCyanContainer,
    onSecondaryContainer = RelayCyanSoft,
    tertiary = HardwareAmber,
    onTertiary = HardwareAmberDark,
    tertiaryContainer = HardwareAmberContainer,
    onTertiaryContainer = HardwareAmberSoft,
    error = AlertCoral,
    onError = AlertCoralDark,
    errorContainer = AlertCoralContainer,
    onErrorContainer = InkPrimaryDark,
    background = ObsidianBg,
    onBackground = InkPrimaryDark,
    surface = ObsidianSurface,
    onSurface = InkPrimaryDark,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = InkSecondaryDark,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianCard,
    surfaceContainerHigh = ObsidianElevated,
    surfaceContainerHighest = ObsidianElevated,
    outline = ObsidianBorder,
    outlineVariant = ObsidianBorder.copy(alpha = 0.6f)
)

private val RelayBotLightColors = lightColorScheme(
    primary = EmeraldLightPrimary,
    onPrimary = MineralSurface,
    primaryContainer = EmeraldLightContainer,
    onPrimaryContainer = EmeraldLightOnContainer,
    secondary = CyanLightSecondary,
    onSecondary = MineralSurface,
    secondaryContainer = CyanLightContainer,
    onSecondaryContainer = CyanLightOnContainer,
    tertiary = AmberLightTertiary,
    onTertiary = MineralSurface,
    tertiaryContainer = AmberLightContainer,
    onTertiaryContainer = AmberLightOnContainer,
    error = AlertCoral,
    onError = MineralSurface,
    background = MineralBg,
    onBackground = InkPrimaryLight,
    surface = MineralSurface,
    onSurface = InkPrimaryLight,
    surfaceVariant = MineralSurfaceVariant,
    onSurfaceVariant = InkSecondaryLight,
    surfaceContainerLowest = MineralSurface,
    surfaceContainerLow = MineralBg,
    surfaceContainer = MineralSurface,
    surfaceContainerHigh = MineralSurfaceVariant,
    outline = MineralBorder,
    outlineVariant = MineralBorder.copy(alpha = 0.6f)
)

private val RelayBotShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RelayBotTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) RelayBotDarkColors else RelayBotLightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = RelayBotTypography,
        shapes = RelayBotShapes,
        content = content
    )
}
