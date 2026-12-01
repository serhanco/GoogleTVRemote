package com.serhandemirel.googletvremote.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color

enum class AppThemePalette(
    val id: String,
    val displayName: String,
    val primary: Color,
    val primaryContainer: Color,
    val onPrimary: Color,
    val secondary: Color
) {
    OCEAN_BLUE(
        id = "OCEAN_BLUE",
        displayName = "Okyanus",
        primary = Color(0xFF8AB4F8),
        primaryContainer = Color(0xFF1A3D7C),
        onPrimary = Color(0xFF062E6F),
        secondary = Color(0xFF78D9EC)
    ),
    EMERALD(
        id = "EMERALD",
        displayName = "Zümrüt",
        primary = Color(0xFF34D399),
        primaryContainer = Color(0xFF064E3B),
        onPrimary = Color(0xFF022C22),
        secondary = Color(0xFF6EE7B7)
    ),
    SUNSET(
        id = "SUNSET",
        displayName = "Gün Batımı",
        primary = Color(0xFFFB923C),
        primaryContainer = Color(0xFF7C2D12),
        onPrimary = Color(0xFF431407),
        secondary = Color(0xFFFDBA74)
    ),
    AMETHYST(
        id = "AMETHYST",
        displayName = "Ametist",
        primary = Color(0xFFC084FC),
        primaryContainer = Color(0xFF4C1D95),
        onPrimary = Color(0xFF2E1065),
        secondary = Color(0xFFE879F9)
    ),
    CRIMSON(
        id = "CRIMSON",
        displayName = "Yakut",
        primary = Color(0xFFF87171),
        primaryContainer = Color(0xFF7F1D1D),
        onPrimary = Color(0xFF450A0A),
        secondary = Color(0xFFFCA5A5)
    ),
    MONO_SILVER(
        id = "MONO_SILVER",
        displayName = "Gümüş",
        primary = Color(0xFFE5E7EB),
        primaryContainer = Color(0xFF374151),
        onPrimary = Color(0xFF111827),
        secondary = Color(0xFF9CA3AF)
    );

    companion object {
        fun fromId(id: String?): AppThemePalette {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: OCEAN_BLUE
        }
    }
}

@Composable
fun GoogleTvRemoteTheme(
    palette: AppThemePalette = AppThemePalette.OCEAN_BLUE,
    content: @Composable () -> Unit
) {
    val colorScheme = remember(palette) {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = TextPrimary,
            secondary = palette.secondary,
            onSecondary = palette.onPrimary,
            secondaryContainer = palette.primaryContainer.copy(alpha = 0.7f),
            onSecondaryContainer = TextPrimary,
            tertiary = ConnectedGreen,
            error = PowerRed,
            onError = OnPowerRed,
            errorContainer = PowerRedContainer,
            onErrorContainer = TextPrimary,
            background = OledBlack,
            onBackground = TextPrimary,
            surface = OledBlack,
            onSurface = TextPrimary,
            surfaceVariant = SurfaceContainerDark,
            onSurfaceVariant = TextSecondary,
            surfaceContainerLowest = OledBlack,
            surfaceContainerLow = SurfaceDark,
            surfaceContainer = SurfaceContainerDark,
            surfaceContainerHigh = SurfaceContainerHighDark,
            surfaceContainerHighest = SurfaceContainerHighestDark,
            outline = OutlineDark,
            outlineVariant = OutlineVariantDark
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = RemoteTypography,
        content = content
    )
}
