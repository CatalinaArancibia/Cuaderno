package cl.catalina.cuaderno.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/*
 * SISTEMA DE DISEÑO de Cuaderno: "vidrio esmerilado" suave sobre papel cálido.
 *
 * Todo color, radio, espaciado, sombra y duración de animación de la interfaz sale de aquí.
 * Las pantallas NO deben escribir colores ni tamaños fijos: usan Cuaderno.colors, Radii,
 * Spacing, Sizes, Motion y los componentes de Glass.kt. (Excepción: los colores de tinta y de
 * papel del lienzo, que son datos del usuario y viven en ink/.)
 */

/** Colores de la interfaz (claro u oscuro). Se leen con `Cuaderno.colors`. */
@Immutable
data class CuadernoColors(
    val isDark: Boolean,
    /** Fondo de papel cálido de las pantallas. */
    val paper: Color,
    /** Puntos de la textura opcional del fondo. */
    val paperDot: Color,
    /** Relleno del vidrio (barras, botones, tarjetas). */
    val glass: Color,
    /** Vidrio más opaco: menús y diálogos (no siempre hay desenfoque detrás). */
    val glassStrong: Color,
    /** Relleno del vidrio cuando no hay desenfoque (Android < 12): un poco más opaco. */
    val glassFallback: Color,
    /** Borde de luz: arriba (claro) y abajo (sombra suave). */
    val glassEdgeTop: Color,
    val glassEdgeBottom: Color,
    /** Brillo interno del vidrio (degradado de arriba hacia abajo). */
    val glassSheen: Color,
    /** Color de las sombras difusas (nunca negro duro). */
    val shadow: Color,
    /** Texto e íconos. */
    val ink: Color,
    val inkMuted: Color,
    val inkFaint: Color,
    /** Botón primario: tono oscuro sólido (en el tema oscuro, claro sólido). */
    val primarySolid: Color,
    val onPrimarySolid: Color,
    /** Acento para selección y anillos (tinta azul). */
    val accent: Color,
    val accentSoft: Color,
    val danger: Color,
    /** Fondo de la "mesa" bajo la página en el editor. */
    val desk: Color,
)

val LightCuadernoColors = CuadernoColors(
    isDark = false,
    paper = Color(0xFFF7F4EE),
    paperDot = Color(0x1A5C4E3A),
    glass = Color(0xA6FFFFFF), // blanco al 65 %
    glassStrong = Color(0xEBFCFBF9),
    glassFallback = Color(0xD9FFFFFF),
    glassEdgeTop = Color(0x99FFFFFF), // blanco al 60 %
    glassEdgeBottom = Color(0x1F3C3428),
    glassSheen = Color(0x33FFFFFF),
    shadow = Color(0x2E52432C),
    ink = Color(0xFF26272B),
    inkMuted = Color(0xFF6E6A63),
    inkFaint = Color(0xFFA6A098),
    primarySolid = Color(0xFF26272B),
    onPrimarySolid = Color(0xFFF7F4EE),
    accent = Color(0xFF3466A0),
    accentSoft = Color(0x293466A0),
    danger = Color(0xFFB3412E),
    desk = Color(0xFFEDE9E1),
)

val DarkCuadernoColors = CuadernoColors(
    isDark = true,
    paper = Color(0xFF1C1D21),
    paperDot = Color(0x14FFFFFF),
    glass = Color(0x99383A40), // grafito translúcido
    glassStrong = Color(0xF02B2D32),
    glassFallback = Color(0xE6303237),
    glassEdgeTop = Color(0x33FFFFFF),
    glassEdgeBottom = Color(0x66000000),
    glassSheen = Color(0x14FFFFFF),
    shadow = Color(0x80000000),
    ink = Color(0xFFECEAE6),
    inkMuted = Color(0xFFA9A6A0),
    inkFaint = Color(0xFF6F6D69),
    primarySolid = Color(0xFFECEAE6),
    onPrimarySolid = Color(0xFF1C1D21),
    accent = Color(0xFF8DB6E8),
    accentSoft = Color(0x338DB6E8),
    danger = Color(0xFFF08A76),
    desk = Color(0xFF141518),
)

val LocalCuadernoColors = staticCompositionLocalOf { LightCuadernoColors }

/** Acceso corto a los tokens desde cualquier Composable: `Cuaderno.colors.ink`. */
object Cuaderno {
    val colors: CuadernoColors
        @Composable @ReadOnlyComposable get() = LocalCuadernoColors.current
}

/** Radios de las esquinas. */
object Radii {
    /** Barras flotantes (repisa, buscador, píldoras grandes). */
    val bar = 30.dp
    /** Diálogos y hojas inferiores. */
    val dialog = 28.dp
    /** Menús y paneles. */
    val menu = 20.dp
    /** Tarjetas. */
    val card = 18.dp
    val small = 12.dp
    /** Esquinas de la página del editor. */
    val page = 3.dp
    /** Portada del cuaderno: lomo y borde derecho. */
    val coverSpine = 3.dp
    val coverEdge = 12.dp
}

/** Espaciados (múltiplos de 4 dp). */
object Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp
}

/** Tamaños de controles. Ningún blanco táctil baja de 48 dp (usable con el lápiz y con el dedo). */
object Sizes {
    val touch = 48.dp
    /** Botón circular de vidrio (dibujado); su zona táctil es [touch]. */
    val iconButton = 44.dp
    val iconButtonSmall = 36.dp
    val icon = 22.dp
    val iconSmall = 18.dp
    val pillHeight = 48.dp
    val searchHeight = 52.dp
    val fabHeight = 56.dp
    val border = 1.dp
    /** Desenfoque del vidrio (Android 12+). */
    val blur = 24.dp
}

/** Sombras difusas y amplias. */
object Shadows {
    val glass = 18.dp
    val glassRaised = 26.dp
    val card = 10.dp
    val cardPressed = 18.dp
    val page = 14.dp
}

/** Animaciones: 150–250 ms con la curva estándar, sin rebotes. */
object Motion {
    const val SHORT = 150
    const val MEDIUM = 200
    const val LONG = 250
    val standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    fun <T> short(): TweenSpec<T> = tween(SHORT, easing = standard)
    fun <T> medium(): TweenSpec<T> = tween(MEDIUM, easing = standard)
    fun <T> long(): TweenSpec<T> = tween(LONG, easing = standard)
}
