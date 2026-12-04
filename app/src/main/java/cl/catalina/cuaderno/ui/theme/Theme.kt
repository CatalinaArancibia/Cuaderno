package cl.catalina.cuaderno.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/**
 * Tema de la app: los tokens de Tokens.kt se pasan también a Material 3, para que sus componentes
 * (campos de texto, interruptores, sliders, diálogos) usen la misma paleta y radios.
 * Sigue el modo claro/oscuro del sistema; no usa colores dinámicos.
 */
private fun scheme(c: CuadernoColors) = if (c.isDark) darkColorScheme(
    primary = c.primarySolid, onPrimary = c.onPrimarySolid,
    primaryContainer = c.accentSoft, onPrimaryContainer = c.ink,
    secondary = c.accent, onSecondary = c.onPrimarySolid,
    secondaryContainer = c.accentSoft, onSecondaryContainer = c.ink,
    tertiary = c.accent, onTertiary = c.onPrimarySolid,
    background = c.paper, onBackground = c.ink,
    surface = c.paper, onSurface = c.ink,
    surfaceVariant = c.glassStrong, onSurfaceVariant = c.inkMuted,
    outline = c.inkFaint, outlineVariant = c.glassEdgeBottom,
    error = c.danger,
    surfaceContainerLowest = c.paper, surfaceContainerLow = c.glassStrong,
    surfaceContainer = c.glassStrong, surfaceContainerHigh = c.glassStrong, surfaceContainerHighest = c.glassStrong,
) else lightColorScheme(
    // Tema claro: la paleta light-* del diseño de Stitch, tal cual.
    primary = Palette.primary, onPrimary = Palette.onPrimary,
    primaryContainer = Palette.primaryContainer, onPrimaryContainer = Palette.onPrimaryContainer,
    secondary = Palette.secondary, onSecondary = Palette.onSecondary,
    secondaryContainer = Palette.secondaryContainer, onSecondaryContainer = Palette.onSecondaryContainer,
    tertiary = Palette.tertiary, onTertiary = Palette.onTertiary,
    tertiaryContainer = Palette.tertiaryContainer, onTertiaryContainer = Palette.onTertiaryContainer,
    error = Palette.error, onError = Palette.onError,
    errorContainer = Palette.errorContainer, onErrorContainer = Palette.onErrorContainer,
    background = Palette.background, onBackground = Palette.onBackground,
    surface = Palette.surface, onSurface = Palette.onSurface,
    surfaceVariant = Palette.surfaceVariant, onSurfaceVariant = Palette.onSurfaceVariant,
    surfaceDim = Palette.surfaceDim, surfaceBright = Palette.surfaceBright,
    surfaceContainerLowest = Palette.surfaceContainerLowest, surfaceContainerLow = Palette.surfaceContainerLow,
    surfaceContainer = Palette.surfaceContainer, surfaceContainerHigh = Palette.surfaceContainerHigh,
    surfaceContainerHighest = Palette.surfaceContainerHighest,
    outline = Palette.outline, outlineVariant = Palette.outlineVariant,
    inverseSurface = Palette.inverseSurface, inverseOnSurface = Palette.inverseOnSurface,
    inversePrimary = Palette.inversePrimary,
    scrim = Palette.scrim,
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(Radii.sm),
    small = RoundedCornerShape(Radii.small),
    medium = RoundedCornerShape(Radii.card),
    large = RoundedCornerShape(Radii.menu),
    extraLarge = RoundedCornerShape(Radii.dialog),
)

@Composable
fun CuadernoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkCuadernoColors else LightCuadernoColors
    CompositionLocalProvider(LocalCuadernoColors provides colors) {
        MaterialTheme(colorScheme = scheme(colors), typography = Typography, shapes = AppShapes, content = content)
    }
}
