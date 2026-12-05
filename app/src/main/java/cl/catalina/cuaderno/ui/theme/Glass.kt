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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.draw.drawWithCache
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
 * Componentes de "vidrio esmerilado", con los valores del diseño de Stitch
 * (.glass-bar, .glass-btn, .glass-popover en docs/referencias/editor.html):
 *  - relleno blanco al 60 % (Cuaderno.colors.glass),
 *  - borde de 1 dp blanco al 45 % con el borde superior al 70 %,
 *  - sombras cálidas exactas rgba(45, 38, 25, …) en dos capas ([GlassShadow]),
 *  - y, cuando hay un HazeState (solo biblioteca, Android 12+), desenfoque real de lo de atrás
 *    (22/28/30 dp). En el editor el desenfoque lo dibuja el lienzo (GlassBackdrop), con la
 *    saturación del 165 %; Haze 1.1.1 no ofrece saturación.
 */

/** ¿El sistema puede desenfocar (RenderEffect, Android 12+)? Si no, el vidrio es más opaco. */
val blurSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Borde de luz del vidrio: 45 % alrededor y 70 % arriba. */
@Composable
fun glassEdge(): BorderStroke {
    val c = Cuaderno.colors
    val edge = with(LocalDensity.current) { 3.dp.toPx() }
    return BorderStroke(Sizes.border, Brush.verticalGradient(listOf(c.glassEdgeTop, c.glassEdgeBottom), startY = 0f, endY = edge))
}

/**
 * Sombras CSS (box-shadow) exactas: cada capa con su desplazamiento, desenfoque, extensión y
 * opacidad, en el tono cálido del diseño. Como en CSS, la sombra no se dibuja debajo de la
 * superficie (se recorta su forma), así no oscurece el vidrio translúcido.
 * Necesita Android 9+ (sombras de Paint con aceleración por hardware); antes se usa una sombra
 * de elevación aproximada.
 */
@Composable
fun Modifier.glassShadow(shape: Shape, shadow: GlassShadow): Modifier {
    if (shadow.layers.isEmpty()) return this
    val dark = Cuaderno.colors.isDark
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
        val c = Cuaderno.colors.shadow
        return this.shadow(shadow.layers.first().blur / 3, shape, clip = false, ambientColor = c, spotColor = c)
    }
    return this.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = androidx.compose.ui.graphics.Path().apply { addOutline(outline) }.asAndroidPath()
        val layers = shadow.layers.map { l ->
            val color = when {
                // Brillos de color (p. ej. el blanco del botón flotante): muy tenues en oscuro.
                l.color != null -> l.color.copy(alpha = if (dark) l.alpha * 0.08f else l.alpha)
                dark -> Color.Black.copy(alpha = (l.alpha * 3f).coerceAtMost(1f))
                else -> Palette.warmShadow(l.alpha)
            }
            val spread = l.spread.toPx()
            val shaped = android.graphics.Path(path)
            if (spread != 0f && size.width > 0f && size.height > 0f) {
                val m = android.graphics.Matrix()
                m.setScale((size.width + 2 * spread) / size.width, (size.height + 2 * spread) / size.height, size.width / 2f, size.height / 2f)
                shaped.transform(m)
            }
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                this.color = android.graphics.Color.BLACK
                // Desenfoque CSS B ≈ sigma B/2 → radio de Android ≈ 0,87 B.
                setShadowLayer((l.blur.toPx() * 0.866f).coerceAtLeast(0.5f), 0f, l.y.toPx(), color.toArgb())
            }
            shaped to paint
        }
        onDrawBehind {
            drawIntoCanvas { c ->
                val nc = c.nativeCanvas
                nc.save()
                nc.clipOutPath(path)
                for ((p, paint) in layers) nc.drawPath(p, paint)
                nc.restore()
            }
        }
    }
}

/**
 * Aplica el estilo de vidrio a cualquier elemento. Con [haze] (y Android 12+) desenfoca lo que
 * queda detrás; si no, usa un relleno translúcido sin desenfoque.
 * [strong] = más opaco (menús, diálogos sin desenfoque). [elevation] = sombra del diseño
 * (Shadows.bar, button, popover o none). [blur] = radio del desenfoque con Haze.
 */
@Composable
fun Modifier.glass(
    shape: Shape,
    haze: HazeState? = null,
    strong: Boolean = false,
    elevation: GlassShadow = Shadows.bar,
    blur: Dp = Sizes.blur,
): Modifier {
    val c = Cuaderno.colors
    val fill = when {
        strong -> c.glassStrong
        haze != null && blurSupported -> c.glass
        haze == null -> c.glass
        else -> c.glassFallback
    }
    var m = this.glassShadow(shape, elevation)
    m = if (haze != null) {
        m.hazeChild(
            haze, shape,
            HazeStyle(
                backgroundColor = c.paper,
                tint = HazeTint(fill),
                blurRadius = blur,
                noiseFactor = 0f,
                fallbackTint = HazeTint(c.glassFallback),
            ),
        )
    } else {
        m.clip(shape).background(fill)
    }
    return m
        .clip(shape)
        .border(glassEdge(), shape)
}

/** Superficie de vidrio con contenido. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Radii.card),
    haze: HazeState? = null,
    strong: Boolean = false,
    elevation: GlassShadow = Shadows.bar,
    content: @Composable () -> Unit,
) {
    Box(modifier.glass(shape, haze, strong, elevation)) {
        CompositionLocalProvider(LocalContentColor provides Cuaderno.colors.ink) { content() }
    }
}

// ------------------------------------------------------------------ íconos

private val SymbolsLine = FontFamily(
    Font(R.font.symbols_outlined, variationSettings = FontVariation.Settings(FontVariation.Setting("FILL", 0f))),
)
private val SymbolsFilled = FontFamily(
    Font(R.font.symbols_outlined, variationSettings = FontVariation.Settings(FontVariation.Setting("FILL", 1f))),
)

/**
 * Ícono de la interfaz (Material Symbols Outlined, línea fina). [symbol] es una constante de [Sym].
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
 * Botón circular de vidrio con un ícono. Dibuja [size] pero su zona táctil es de al menos 44 dp.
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
    elevation: GlassShadow = Shadows.button,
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
                .glass(CircleShape, haze, elevation = elevation, blur = Sizes.blurButton)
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
    elevation: GlassShadow = Shadows.button,
    enabled: Boolean = true,
) {
    val c = Cuaderno.colors
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .defaultMinSize(minHeight = Sizes.touch)
            .scale(pressScale(interaction))
            .height(height)
            .glass(CircleShape, haze, elevation = elevation, blur = Sizes.blurButton)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (symbol != null) Spacing.m else Spacing.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (symbol != null) {
            SymbolIcon(symbol, null, size = Sizes.iconSmall, tint = if (enabled) c.ink else c.inkFaint)
            Spacer(Modifier.width(Spacing.s))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (enabled) c.ink else c.inkFaint)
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
            .glassShadow(CircleShape, Shadows.button)
            .clip(CircleShape)
            .background(bg)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.l),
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
    // Pastilla del contador: surface-container-highest, label-sm, px-2 py-0.5, cifras tabulares.
    Box(
        modifier
            .clip(CircleShape)
            .background(if (c.isDark) Color.White.copy(alpha = 0.10f) else Palette.surfaceContainerHighest)
            .padding(horizontal = Spacing.s, vertical = 2.dp),
    ) {
        Text("$count", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = c.inkMuted)
    }
}

/**
 * Botón flotante de vidrio (.glass-fab): vidrio al 68 %, borde blanco al 80 %, brillo blanco
 * alrededor y sombra cálida, 48 dp de alto, ícono de 20 dp y texto label-lg.
 */
@Composable
fun GlassFab(text: String, symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier, haze: HazeState? = null) {
    val c = Cuaderno.colors
    val interaction = remember { MutableInteractionSource() }
    val shape = CircleShape
    val fill = if (c.isDark) c.glass else Color.White.copy(alpha = 0.68f)
    Row(
        modifier
            .scale(pressScale(interaction, 0.98f))
            .height(Sizes.fabHeight)
            .glassShadow(shape, Shadows.fab)
            .then(
                if (haze != null) Modifier.hazeChild(
                    haze, shape,
                    HazeStyle(backgroundColor = c.paper, tint = HazeTint(fill), blurRadius = Sizes.blur, noiseFactor = 0f, fallbackTint = HazeTint(c.glassFallback)),
                )
                else Modifier.background(fill, shape),
            )
            .clip(shape)
            .border(Sizes.border, if (c.isDark) c.glassEdgeTop else Color.White.copy(alpha = 0.80f), shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SymbolIcon(symbol, null, size = Sizes.icon, tint = c.ink)
        Spacer(Modifier.width(Spacing.s))
        Text(text, style = MaterialTheme.typography.labelLarge, color = c.ink)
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
        shadowElevation = Shadows.menuElevation,
        border = glassEdge(),
        content = content,
    )
}

/**
 * Campo desplegable de vidrio (reemplaza al OutlinedButton de Material que abría un menú):
 * píldora con el valor elegido en bodyLarge y la flecha expand_more. Va dentro de un Box junto
 * a su [GlassMenu].
 */
@Composable
fun GlassDropdownField(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Cuaderno.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .heightIn(min = Sizes.touch)
            .glass(CircleShape, elevation = Shadows.none)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = Spacing.m, end = Spacing.s),
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = c.ink, maxLines = 1)
        Spacer(Modifier.width(Spacing.xs))
        SymbolIcon(Sym.expandMore, null, tint = c.inkMuted)
    }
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
        contentPadding = PaddingValues(horizontal = Spacing.m),
    )
}

// ------------------------------------------------------------------ fondo

/** Fondo de papel cálido, con una textura de puntos muy sutil opcional. */
@Composable
fun Modifier.paperBackground(dots: Boolean): Modifier {
    val c = Cuaderno.colors
    // .paper-desk: puntos de 1 dp cada 20 dp, rgba(28, 28, 24, 0.085).
    val step = with(LocalDensity.current) { 20.dp.toPx() }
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
