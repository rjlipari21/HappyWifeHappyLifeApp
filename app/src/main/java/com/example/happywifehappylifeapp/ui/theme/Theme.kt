package com.example.happywifehappylifeapp.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary = RosePrimaryDark,
    onPrimary = OnRosePrimaryDark,
    primaryContainer = RosePrimaryContainerDark,
    onPrimaryContainer = OnRosePrimaryContainerDark,
    secondary = WarmPlumSecondaryDark,
    onSecondary = OnWarmPlumSecondaryDark,
    secondaryContainer = WarmPlumSecondaryContainerDark,
    onSecondaryContainer = OnWarmPlumSecondaryContainerDark,
    tertiary = AmberTertiaryDark,
    onTertiary = OnAmberTertiaryDark,
    tertiaryContainer = AmberTertiaryContainerDark,
    onTertiaryContainer = OnAmberTertiaryContainerDark,
    background = DarkBackground,
    onBackground = OnDarkBackground,
    surface = DarkSurface,
    onSurface = OnDarkBackground,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = OnDarkSurfaceVariant,
    outline = DarkOutline
)

private val LightColorScheme = lightColorScheme(
    primary = RosePrimary,
    onPrimary = OnRosePrimary,
    primaryContainer = RosePrimaryContainer,
    onPrimaryContainer = OnRosePrimaryContainer,
    secondary = WarmPlumSecondary,
    onSecondary = OnWarmPlumSecondary,
    secondaryContainer = WarmPlumSecondaryContainer,
    onSecondaryContainer = OnWarmPlumSecondaryContainer,
    tertiary = AmberTertiary,
    onTertiary = OnAmberTertiary,
    tertiaryContainer = AmberTertiaryContainer,
    onTertiaryContainer = OnAmberTertiaryContainer,
    background = BlushBackground,
    onBackground = OnBlushBackground,
    surface = BlushSurface,
    onSurface = OnBlushBackground,
    surfaceVariant = BlushSurfaceVariant,
    onSurfaceVariant = OnBlushSurfaceVariant,
    outline = BlushOutline
)

@Composable
fun HappyWifeHappyLifeAppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
