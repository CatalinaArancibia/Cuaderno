@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package cl.catalina.cuaderno.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.R
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeChild

/*
 * Componentes de "vidrio esmerilado". El vidrio es:
 *  - un relleno translúcido (Cuaderno.colors.glass),
 *  - un brillo interno suave (degradado de arriba hacia abajo),
 *  - un borde de luz de 1 dp: blanco arriba, gris suave abajo,
 *  - una sombra difusa y amplia del color `shadow` (nunca negro duro),
 *  - y, cuando hay un HazeState (solo biblioteca, Android 12+), desenfoque real de lo de atrás.
 */

/** ¿El sistema puede desenfocar (RenderEffect, Android 12+)? Si no, el vidrio es más opaco. */
val blurSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Borde de luz del vidrio. */
@Composable
fun glassEdge(): BorderStroke {
    val c = Cuaderno.colors
    return BorderStroke(Sizes.border, Brush.verticalGradient(listOf(c.glassEdgeTop, c.glassEdgeBottom)))
}

/**
 * Aplica el estilo de vidrio a cualquier elemento. Con [haze] (y Android 12+) desenfoca lo que
 * queda detrás; si no, usa un relleno translúcido sin desenfoque.
 * [strong] = más opaco (menús, diálogos). [elevation] = tamaño de la sombra difusa.
 */
@Composable
fun Modifier.glass(
    shape: Shape,
    haze: HazeState? = null,
    strong: Boolean = false,
    elevation: Dp = Shadows.glass,
): Modifier {
    val c = Cuaderno.colors
    val fill = when {
        strong -> c.glassStrong
        haze != null && blurSupported -> c.glass
        haze == null -> c.glass
        else -> c.glassFallback
    }
    var m = this
    if (elevation > 0.dp) m = m.shadow(elevation, shape, clip = false, ambientColor = c.shadow, spotColor = c.shadow)
    m = if (haze != null) {
        m.hazeChild(
            haze, shape,
            HazeStyle(
                backgroundColor = c.paper,
                tint = HazeTint(fill),
                blurRadius = Sizes.blur,
                noiseFactor = 0f,
                fallbackTint = HazeTint(c.glassFallback),
            ),
        )
    } else {
        m.clip(shape).background(fill)
    }
    return m
        .clip(shape)
        .background(Brush.verticalGradient(listOf(c.glassSheen, Color.Transparent)))
        .border(glassEdge(), shape)
}

/** Superficie de vidrio con contenido. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Radii.card),
    haze: HazeState? = null,
    strong: Boolean = false,
    elevation: Dp = Shadows.glass,
    content: @Composable () -> Unit,
) {
    Box(modifier.glass(shape, haze, strong, elevation)) {
        CompositionLocalProvider(LocalContentColor provides Cuaderno.colors.ink) { content() }
    }
}

// ------------------------------------------------------------------ íconos

private val SymbolsLine = FontFamily(
    Font(R.font.symbols_rounded, variationSettings = FontVariation.Settings(FontVariation.Setting("FILL", 0f))),
)
private val SymbolsFilled = FontFamily(
    Font(R.font.symbols_rounded, variationSettings = FontVariation.Settings(FontVariation.Setting("FILL", 1f))),
)

/**
 * Ícono de la interfaz (Material Symbols Rounded, línea fina). [symbol] es una constante de [Sym].
 * [filled] = versión rellena (para estados activos, p. ej. una estrella de favorito).
 */
@Composable
fun SymbolIcon(
    symbol: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = Sizes.icon,
    tint: Color = LocalContentColor.current,
    filled: Boolean = false,
) {
    val fontSize = with(LocalDensity.current) { size.toSp() }
    val desc = if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
    Box(modifier.size(size).then(desc), contentAlignment = Alignment.Center) {
        Text(
            symbol,
            color = tint,
            style = TextStyle(
                fontFamily = if (filled) SymbolsFilled else SymbolsLine,
                fontSize = fontSize,
                lineHeight = fontSize,
                textAlign = TextAlign.Center,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
            ),
        )
    }
}

// ------------------------------------------------------------------ botones

/** Escala suave al presionar (sin rebote). */
@Composable
private fun pressScale(interaction: MutableInteractionSource, pressed: Float = 0.96f): Float {
    val isPressed by interaction.collectIsPressedAsState()
    val s by androidx.compose.animation.core.animateFloatAsState(if (isPressed) pressed else 1f, Motion.short(), label = "press")
    return s
}

/**
 * Botón circular de vidrio con un ícono. Dibuja [size] pero su zona táctil es de al menos 48 dp.
 * [selected] lo marca con el acento.
 */
@Composable
fun GlassIconButton(
    symbol: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = Sizes.iconButton,
    haze: HazeState? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    elevation: Dp = Shadows.glass / 2,
    iconSize: Dp = Sizes.icon,
) {
    val c = Cuaderno.colors
    val interaction = remember { MutableInteractionSource() }
    val tint by animateColorAsState(
        when { !enabled -> c.inkFaint; selected -> c.accent; else -> c.ink }, Motion.short(), label = "tint",
    )
    Box(
        modifier
            .defaultMinSize(Sizes.touch, Sizes.touch)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size)
                .scale(pressScale(interaction))
                .glass(CircleShape, haze, elevation = elevation)
                .then(if (selected) Modifier.background(c.accentSoft) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            SymbolIcon(symbol, contentDescription, size = iconSize, tint = tint)
        }
    }
}

/** Botón tipo píldora de vidrio (ícono opcional + texto). Botón secundario de los diálogos. */
@Composable
fun GlassPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    symbol: String? = null,
    haze: HazeState? = null,
    height: Dp = Sizes.pillHeight,
    elevation: Dp = Shadows.glass / 2,
    enabled: Boolean = true,
) {
    val c = Cuaderno.colors
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .defaultMinSize(minHeight = Sizes.touch)
            .scale(pressScale(interaction))
            .height(height)
            .glass(CircleShape, haze, elevation = elevation)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(PaddingValues(start = if (symbol != null) Spacing.l else Spacing.xl, end = Spacing.xl)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (symbol != null) {
            SymbolIcon(symbol, null, tint = if (enabled) c.ink else c.inkFaint)
            Spacer(Modifier.width(Spacing.s))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (enabled) c.ink else c.inkFaint)
    }
}

/** Botón primario: píldora sólida oscura (clara en el tema oscuro). */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    symbol: String? = null,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    val c = Cuaderno.colors
    val interaction = remember { MutableInteractionSource() }
    val bg = when { !enabled -> c.inkFaint; danger -> c.danger; else -> c.primarySolid }
    Row(
        modifier
            .defaultMinSize(minHeight = Sizes.touch)
            .scale(pressScale(interaction))
            .height(Sizes.pillHeight)
            .shadow(Shadows.card, CircleShape, ambientColor = c.shadow, spotColor = c.shadow)
            .clip(CircleShape)
            .background(bg)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.xl),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (symbol != null) {
            SymbolIcon(symbol, null, tint = c.onPrimarySolid)
            Spacer(Modifier.width(Spacing.s))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = c.onPrimarySolid)
    }
}

/** Pastilla pequeña con un número (contador de cuadernos de una categoría). */
@Composable
fun CountBadge(count: Int, modifier: Modifier = Modifier) {
    val c = Cuaderno.colors
    Box(
        modifier
            .clip(CircleShape)
            .background(c.accentSoft)
            .padding(horizontal = Spacing.s, vertical = Spacing.xxs),
    ) {
        Text("$count", style = MaterialTheme.typography.labelSmall, color = c.inkMuted)
    }
}

// ------------------------------------------------------------------ menús

/** Menú desplegable con estilo de vidrio (opaco: los menús se abren sobre cualquier cosa). */
@Composable
fun GlassMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, Spacing.xs),
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
        shape = RoundedCornerShape(Radii.menu),
        containerColor = Cuaderno.colors.glassStrong,
        tonalElevation = 0.dp,
        shadowElevation = Shadows.glass,
        border = glassEdge(),
        content = content,
    )
}

/** Opción de un [GlassMenu], con ícono opcional. */
@Composable
fun GlassMenuItem(
    text: String,
    onClick: () -> Unit,
    symbol: String? = null,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    val c = Cuaderno.colors
    val color = when { !enabled -> c.inkFaint; danger -> c.danger; else -> c.ink }
    DropdownMenuItem(
        text = { Text(text, style = MaterialTheme.typography.bodyLarge, color = color) },
        leadingIcon = symbol?.let { { SymbolIcon(it, null, tint = if (danger) c.danger else c.inkMuted) } },
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = Spacing.l),
    )
}

// ------------------------------------------------------------------ fondo

/** Fondo de papel cálido, con una textura de puntos muy sutil opcional. */
@Composable
fun Modifier.paperBackground(dots: Boolean): Modifier {
    val c = Cuaderno.colors
    val step = with(LocalDensity.current) { 22.dp.toPx() }
    val r = with(LocalDensity.current) { 1.dp.toPx() }
    return this
        .background(c.paper)
        .then(
            if (!dots) Modifier else Modifier.drawBehind {
                var y = step / 2
                while (y < size.height) {
                    var x = step / 2
                    while (x < size.width) {
                        drawCircle(c.paperDot, r, Offset(x, y))
                        x += step
                    }
                    y += step
                }
            },
        )
}
