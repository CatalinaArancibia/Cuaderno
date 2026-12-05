package cl.catalina.cuaderno.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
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
    /** Separadores finos (on-surface al 10 %). */
    val divider: Color,
)

/**
 * Paleta del diseño de Stitch (docs/referencias/editor.html, tailwind.config), con los mismos
 * nombres. 1 px del diseño = 1 dp.
 */
object Palette {
    val warmPaper = Color(0xFFF7F4EE)
    val inkBlack = Color(0xFF1A1917)
    val inkBlue = Color(0xFF2563EB)
    val inkRed = Color(0xFFDC2626)
    val inkGreen = Color(0xFF16A34A)
    val inkYellow = Color(0xFFFACC15)
    val highlightYellow = Color(0xFFFEF08A)
    val bookmarkTerracotta = Color(0xFFB84A32)
    val bookmarkSage = Color(0xFF52796F)

    val primary = Color(0xFF091426)
    val onPrimary = Color(0xFFFFFFFF)
    val primaryContainer = Color(0xFF1E293B)
    val onPrimaryContainer = Color(0xFF8590A6)
    val secondary = Color(0xFF5B5E67)
    val onSecondary = Color(0xFFFFFFFF)
    val secondaryContainer = Color(0xFFDFE2ED)
    val onSecondaryContainer = Color(0xFF61646D)
    val tertiary = Color(0xFF1E1200)
    val onTertiary = Color(0xFFFFFFFF)
    val tertiaryContainer = Color(0xFF35260C)
    val onTertiaryContainer = Color(0xFFA38C6A)
    val error = Color(0xFFBA1A1A)
    val onError = Color(0xFFFFFFFF)
    val errorContainer = Color(0xFFFFDAD6)
    val onErrorContainer = Color(0xFF93000A)
    val background = Color(0xFFF7F4EE)
    val onBackground = Color(0xFF1C1C18)
    val surface = Color(0xFFFCF9F3)
    val surfaceDim = Color(0xFFDCDAD4)
    val surfaceBright = Color(0xFFFCF9F3)
    val surfaceContainerLowest = Color(0xFFFFFFFF)
    val surfaceContainerLow = Color(0xFFF6F3ED)
    val surfaceContainer = Color(0xFFF0EEE8)
    val surfaceContainerHigh = Color(0xFFEBE8E2)
    val surfaceContainerHighest = Color(0xFFE5E2DC)
    val onSurface = Color(0xFF1C1C18)
    val surfaceVariant = Color(0xFFE1E2E9)
    val onSurfaceVariant = Color(0xFF45474C)
    val outline = Color(0xFF75777D)
    val outlineVariant = Color(0xFFC5C6CD)
    val inverseSurface = Color(0xFF31312D)
    val inverseOnSurface = Color(0xFFF3F0EA)
    val inversePrimary = Color(0xFFBCC7DE)
    val shadow = Color(0xFF000000)
    val scrim = Color(0xFF000000)

    /** Sombras cálidas del diseño: rgba(45, 38, 25, a). */
    fun warmShadow(alpha: Float) = Color(45, 38, 25).copy(alpha = alpha)
    /** Trazos finos de tinta del diseño: rgba(28, 28, 24, a) (líneas de hoja, puntos, separadores). */
    fun inkLine(alpha: Float) = Color(28, 28, 24).copy(alpha = alpha)
}

val LightCuadernoColors = CuadernoColors(
    isDark = false,
    paper = Palette.warmPaper,
    paperDot = Palette.inkLine(0.085f),
    glass = Color.White.copy(alpha = 0.60f), // .glass-bar / .glass-btn / .glass-popover
    glassStrong = Palette.surface.copy(alpha = 0.94f),
    glassFallback = Palette.surface.copy(alpha = 0.88f),
    glassEdgeTop = Color.White.copy(alpha = 0.70f),
    glassEdgeBottom = Color.White.copy(alpha = 0.45f),
    glassSheen = Color.Transparent,
    shadow = Palette.warmShadow(0.10f),
    ink = Palette.onSurface,
    inkMuted = Palette.onSurfaceVariant,
    inkFaint = Palette.outline,
    primarySolid = Palette.primary,
    onPrimarySolid = Palette.onPrimary,
    accent = Palette.primary,
    accentSoft = Palette.secondaryContainer,
    danger = Palette.error,
    desk = Palette.warmPaper,
    divider = Palette.inkLine(0.10f),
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
    divider = Color(0x1AFFFFFF),
)

val LocalCuadernoColors = staticCompositionLocalOf { LightCuadernoColors }

/** Acceso corto a los tokens desde cualquier Composable: `Cuaderno.colors.ink`. */
object Cuaderno {
    val colors: CuadernoColors
        @Composable @ReadOnlyComposable get() = LocalCuadernoColors.current
}

/** Radios (borderRadius del diseño: sm 4, DEFAULT 12, md 16, lg 20, xl 28, 2xl 32). */
object Radii {
    /** sm: página del editor, marcas pequeñas. */
    val sm = 4.dp
    /** DEFAULT. */
    val small = 12.dp
    /** md: tarjetas, vista previa del trazo. */
    val card = 16.dp
    /** lg: paneles flotantes y menús (.glass-popover). */
    val menu = 20.dp
    /** xl: diálogos. */
    val dialog = 28.dp
    /** 2xl: barras flotantes (repisa, navegación, buscador). */
    val bar = 32.dp
    /** Esquinas de la página del editor (= sm). */
    val page = 4.dp
    /** Portada del cuaderno: lomo y borde derecho. */
    /** .notebook-card: rounded-l-sm (lomo) y rounded-r-md. */
    val coverSpine = 4.dp
    val coverEdge = 16.dp
}

/** Espaciados del diseño: gutter-xs 4, sm 8, md 16, lg 24, xl 32, section 48. */
object Spacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 16.dp
    val l = 24.dp
    val xl = 32.dp
    val xxl = 48.dp
    /** page-margin. */
    val pageMargin = 24.dp
}

/** Tamaños de controles. Ningún blanco táctil baja de 44 dp (usable con el lápiz y con el dedo). */
object Sizes {
    val touch = 44.dp
    /** Radio del resplandor color papel detrás de los títulos sobre fondos variados (bajo los cuadernos). */
    val textGlow = 6.dp
    /** Botón circular de vidrio (.glass-btn w-10); su zona táctil es [touch]. */
    val iconButton = 40.dp
    val iconButtonSmall = 32.dp
    val icon = 20.dp
    val iconSmall = 18.dp
    val pillHeight = 40.dp
    /** Buscador de la biblioteca (h-11) y su ancho máximo (max-w-2xl). */
    val searchHeight = 44.dp
    val searchMaxWidth = 672.dp
    /** .glass-fab h-12. */
    val fabHeight = 48.dp
    /** Botón "más" de las tarjetas de cuaderno (w-7) y su ícono. */
    val iconButtonTiny = 28.dp
    val iconTiny = 16.dp
    /** Lomo de las portadas (.notebook-spine w-3.5). */
    val coverSpine = 14.dp
    /** Cuánto sube una tarjeta de cuaderno al presionarla (translateY -4). */
    val cardLift = 4.dp
    val border = 1.dp
    /** Desenfoque del vidrio: botón 22, barra 28, panel 30 (backdrop-filter del diseño). */
    val blur = 28.dp
    val blurButton = 22.dp
    val blurPopover = 30.dp
    /** Saturación del fondo desenfocado (saturate 165 %). */
    const val SATURATION = 1.65f
}

/** Una capa de sombra CSS: desplazamiento y, desenfoque, extensión (spread) y opacidad del tono cálido. */
@Immutable
data class ShadowLayer(
    val y: Dp,
    val blur: Dp,
    val spread: Dp,
    val alpha: Float,
    /** Color de la capa; null = sombra cálida rgba(45, 38, 25) (negra en el tema oscuro). */
    val color: Color? = null,
)

/** Sombra de una superficie de vidrio: una o más capas (box-shadow del diseño). */
@Immutable
data class GlassShadow(val layers: List<ShadowLayer>)

/** Sombras cálidas exactas del diseño: rgba(45, 38, 25, a). */
object Shadows {
    val none = GlassShadow(emptyList())
    /** .glass-bar: 0 16 40 -10 / .10, 0 4 12 / .04. */
    val bar = GlassShadow(listOf(ShadowLayer(16.dp, 40.dp, (-10).dp, 0.10f), ShadowLayer(4.dp, 12.dp, 0.dp, 0.04f)))
    /** .glass-btn: 0 8 20 -4 / .08, 0 2 6 / .04. */
    val button = GlassShadow(listOf(ShadowLayer(8.dp, 20.dp, (-4).dp, 0.08f), ShadowLayer(2.dp, 6.dp, 0.dp, 0.04f)))
    /** .glass-popover: 0 22 48 -12 / .12, 0 6 16 / .05. */
    val popover = GlassShadow(listOf(ShadowLayer(22.dp, 48.dp, (-12).dp, 0.12f), ShadowLayer(6.dp, 16.dp, 0.dp, 0.05f)))
    /** .a4-page: 0 24 56 -14 / .13, 0 8 20 -4 / .06, 0 1 3 / .04 (la dibuja el lienzo). */
    val page = GlassShadow(listOf(
        ShadowLayer(24.dp, 56.dp, (-14).dp, 0.13f), ShadowLayer(8.dp, 20.dp, (-4).dp, 0.06f), ShadowLayer(1.dp, 3.dp, 0.dp, 0.04f),
    ))
    /** Elevación de los menús desplegables (ventana emergente: no admite sombras CSS). */
    val menuElevation = 16.dp
    /** .notebook-card: 0 16 32 -10 / .18, 0 6 14 -4 / .09, 0 1 2 / .06. */
    val notebook = GlassShadow(listOf(
        ShadowLayer(16.dp, 32.dp, (-10).dp, 0.18f), ShadowLayer(6.dp, 14.dp, (-4).dp, 0.09f), ShadowLayer(1.dp, 2.dp, 0.dp, 0.06f),
    ))
    /** .notebook-card presionada (:hover del diseño): 0 22 42 -10 / .22, 0 8 18 -4 / .10. */
    val notebookPressed = GlassShadow(listOf(
        ShadowLayer(22.dp, 42.dp, (-10).dp, 0.22f), ShadowLayer(8.dp, 18.dp, (-4).dp, 0.10f), ShadowLayer(1.dp, 2.dp, 0.dp, 0f),
    ))
    /** .glass-fab: 0 18 42 -10 / .14, 0 4 14 / .06 y un brillo blanco 0 0 18 / .75. */
    val fab = GlassShadow(listOf(
        ShadowLayer(18.dp, 42.dp, (-10).dp, 0.14f), ShadowLayer(4.dp, 14.dp, 0.dp, 0.06f),
        ShadowLayer(0.dp, 18.dp, 0.dp, 0.75f, Color.White),
    ))
    /** shadow-sm de Tailwind: 0 1 2 / .05 (stickers, círculo arcoíris). */
    val small = GlassShadow(listOf(ShadowLayer(1.dp, 2.dp, 0.dp, 0.05f)))

    /** Mezcla dos sombras con el mismo número de capas (para animarlas). */
    fun lerp(a: GlassShadow, b: GlassShadow, t: Float): GlassShadow = GlassShadow(
        a.layers.zip(b.layers) { x, y ->
            ShadowLayer(
                androidx.compose.ui.unit.lerp(x.y, y.y, t), androidx.compose.ui.unit.lerp(x.blur, y.blur, t),
                androidx.compose.ui.unit.lerp(x.spread, y.spread, t), x.alpha + (y.alpha - x.alpha) * t, x.color,
            )
        },
    )
}

/**
 * Animaciones del diseño: state-change 140 ms (0.2, 0, 0, 1), surface-enter 240 ms
 * (0.16, 1, 0.3, 1), surface-exit 160 ms (0.3, 0, 1, 1). Herramientas de la repisa: 180 ms.
 */
object Motion {
    const val STATE_CHANGE = 140
    const val SURFACE_ENTER = 240
    const val SURFACE_EXIT = 160
    const val TOOL_SLOT = 180
    /** Tarjetas de cuaderno: transform/box-shadow 180 ms. */
    const val CARD = 180
    val standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val enter = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    val exit = CubicBezierEasing(0.3f, 0f, 1f, 1f)
    fun <T> stateChange(): TweenSpec<T> = tween(STATE_CHANGE, easing = standard)
    fun <T> surfaceEnter(): TweenSpec<T> = tween(SURFACE_ENTER, easing = enter)
    fun <T> surfaceExit(): TweenSpec<T> = tween(SURFACE_EXIT, easing = exit)
    fun <T> toolSlot(): TweenSpec<T> = tween(TOOL_SLOT, easing = standard)
    // Nombres anteriores (se mantienen para no tocar cada pantalla).
    fun <T> short(): TweenSpec<T> = stateChange()
    fun <T> medium(): TweenSpec<T> = stateChange()
    fun <T> long(): TweenSpec<T> = surfaceEnter()
}
