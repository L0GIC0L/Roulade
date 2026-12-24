package io.github.l0gic0l.roulade.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/*
 * Roulade's own palette: warm amber, steel blue and green. It is one of the accents in Settings, for when the wallpaper colors are off.
 */

internal val OwnLightColors = lightColorScheme(
    primary = Color(0xFF805600), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDDB1), onPrimaryContainer = Color(0xFF291800),
    secondary = Color(0xFF3A6383), onSecondary = Color.White,
    secondaryContainer = Color(0xFFCDE5FF), onSecondaryContainer = Color(0xFF001D31),
    tertiary = Color(0xFF55633C), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD8E9B7), onTertiaryContainer = Color(0xFF131F02),
    background = Color(0xFFFFF8F3), surface = Color(0xFFFFF8F3),
    surfaceContainerLow = Color(0xFFFBF2EA), surfaceContainer = Color(0xFFF5ECE4),
    surfaceContainerHigh = Color(0xFFEFE6DE), surfaceContainerHighest = Color(0xFFE9E1D9),
)

internal val OwnDarkColors = darkColorScheme(
    primary = Color(0xFFFFB94C), onPrimary = Color(0xFF442B00),
    primaryContainer = Color(0xFF614000), onPrimaryContainer = Color(0xFFFFDDB1),
    secondary = Color(0xFFA3CBF0), onSecondary = Color(0xFF00344F),
    secondaryContainer = Color(0xFF1F4B6A), onSecondaryContainer = Color(0xFFCDE5FF),
    tertiary = Color(0xFFBCCD9D), onTertiary = Color(0xFF283413),
    tertiaryContainer = Color(0xFF3E4B27), onTertiaryContainer = Color(0xFFD8E9B7),
    background = Color(0xFF17130E), surface = Color(0xFF17130E),
    surfaceContainerLow = Color(0xFF1F1B16), surfaceContainer = Color(0xFF231F1A),
    surfaceContainerHigh = Color(0xFF2E2924), surfaceContainerHighest = Color(0xFF39342E),
)
