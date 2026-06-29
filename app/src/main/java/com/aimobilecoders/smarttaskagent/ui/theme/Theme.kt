package com.aimobilecoders.smarttaskagent.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    primaryContainer = VioletLightContainer,
    onPrimaryContainer = OnVioletContainer,
    secondary = VioletDark,
    onSecondary = Color.White,
    secondaryContainer = VioletLightContainer,
    onSecondaryContainer = OnVioletContainer,
    tertiary = Teal,
    onTertiary = Color.White,
    tertiaryContainer = TealContainer,
    onTertiaryContainer = OnTealContainer,
    background = Mist,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = CloudVariant,
    onSurfaceVariant = OnVariant,
    outline = Outline,
    outlineVariant = Outline,
    error = Danger,
    onError = Color.White,
    errorContainer = DangerContainer,
    onErrorContainer = OnDangerContainer
)

private val DarkColors = darkColorScheme(
    primary = VioletLight,
    onPrimary = Color(0xFF24135E),
    primaryContainer = VioletDark,
    onPrimaryContainer = VioletLightContainer,
    secondary = VioletLight,
    onSecondary = Color(0xFF24135E),
    secondaryContainer = Color(0xFF362B6B),
    onSecondaryContainer = VioletLightContainer,
    tertiary = Color(0xFF6FE0CF),
    onTertiary = Color(0xFF003730),
    tertiaryContainer = Color(0xFF0B5249),
    onTertiaryContainer = TealContainer,
    background = Color(0xFF0F0F15),
    onBackground = Color(0xFFE8E8F0),
    surface = SurfaceDark,
    onSurface = Color(0xFFE8E8F0),
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnVariantDark,
    outline = Color(0xFF4A4A5C),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

@Composable
fun SmartTaskAgentTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Brand colors stay consistent; dynamic (wallpaper) color is intentionally off.
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
