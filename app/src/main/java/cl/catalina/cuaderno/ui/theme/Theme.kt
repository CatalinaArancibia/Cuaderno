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
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(Radii.small),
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
