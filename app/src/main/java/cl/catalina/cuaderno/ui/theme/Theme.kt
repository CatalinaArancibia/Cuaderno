package cl.catalina.cuaderno.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Tema de la app (Fase 13): colores propios inspirados en papel y tinta, en claro y oscuro.
 * Sigue el modo del sistema (Ajustes → Pantalla → Tema oscuro). No usa los colores dinámicos del
 * fondo de pantalla, para que la app siempre se vea como un cuaderno.
 */
private val LightColors = lightColorScheme(
    primary = InkBlue,
    onPrimary = Color.White,
    primaryContainer = InkBlueContainer,
    onPrimaryContainer = Color(0xFF0B2A47),
    secondary = Kraft,
    onSecondary = Color.White,
    secondaryContainer = KraftContainer,
    onSecondaryContainer = Color(0xFF2A1F0E),
    tertiary = Terracotta,
    onTertiary = Color.White,
    tertiaryContainer = TerracottaContainer,
    onTertiaryContainer = Color(0xFF3A0B00),
    background = PaperCream,
    onBackground = InkDark,
    surface = PaperCream,
    onSurface = InkDark,
    surfaceVariant = Color(0xFFEDE6DA),
    onSurfaceVariant = Color(0xFF4D463C),
    outline = Color(0xFF80776A),
    outlineVariant = PaperLine,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF6F2EA),
    surfaceContainer = Color(0xFFF1ECE3),
    surfaceContainerHigh = Color(0xFFEBE6DC),
    surfaceContainerHighest = Color(0xFFE5DFD5),
)

private val DarkColors = darkColorScheme(
    primary = InkBlueNight,
    onPrimary = Color(0xFF00315A),
    primaryContainer = InkBlueNightContainer,
    onPrimaryContainer = Color(0xFFD3E3F7),
    secondary = KraftNight,
    onSecondary = Color(0xFF3D3020),
    secondaryContainer = KraftNightContainer,
    onSecondaryContainer = Color(0xFFF1E3CB),
    tertiary = TerracottaNight,
    onTertiary = Color(0xFF5E1A00),
    tertiaryContainer = TerracottaNightContainer,
    onTertiaryContainer = Color(0xFFFFDBCD),
    background = DeskNight,
    onBackground = PaperNight,
    surface = DeskNight,
    onSurface = PaperNight,
    surfaceVariant = Color(0xFF4D463C),
    onSurfaceVariant = Color(0xFFD0C6B8),
    outline = Color(0xFF999083),
    outlineVariant = Color(0xFF4D463C),
    surfaceContainerLowest = Color(0xFF141517),
    surfaceContainerLow = Color(0xFF1F2022),
    surfaceContainer = Color(0xFF232426),
    surfaceContainerHigh = Color(0xFF2D2E30),
    surfaceContainerHighest = Color(0xFF38393B),
)

@Composable
fun CuadernoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography,
        content = content,
    )
}
