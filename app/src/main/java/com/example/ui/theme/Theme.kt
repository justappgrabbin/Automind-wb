package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val AutoMindDarkScheme = darkColorScheme(
    primary = TealPrimary,
    onPrimary = OnTealPrimary,
    primaryContainer = TealContainer,
    onPrimaryContainer = TealPrimary,
    secondary = VioletMemory,
    onSecondary = ObsidianBg,
    secondaryContainer = VioletContainer,
    onSecondaryContainer = VioletMemory,
    tertiary = EmeraldPass,
    onTertiary = ObsidianBg,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = EmeraldPass,
    error = CrimsonFail,
    onError = IceText,
    errorContainer = CrimsonContainer,
    onErrorContainer = CrimsonFail,
    background = ObsidianBg,
    onBackground = IceText,
    surface = SlateSurface,
    onSurface = IceText,
    surfaceVariant = ConsoleSurface,
    onSurfaceVariant = MutedSteel,
    surfaceContainerHigh = CardSurfaceHigh,
    outline = HairlineBorder,
    outlineVariant = ConsoleSurface
)

@Composable
fun AutoMindTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = AutoMindDarkScheme,
        typography = AutoMindTypography,
        content = content
    )
}
