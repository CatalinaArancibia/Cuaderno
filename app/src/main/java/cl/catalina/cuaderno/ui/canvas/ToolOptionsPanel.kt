package cl.catalina.cuaderno.ui.canvas

import androidx.compose.foundation.background
import cl.catalina.cuaderno.ui.theme.SymbolIcon
import cl.catalina.cuaderno.ui.theme.Sym
import cl.catalina.cuaderno.ui.theme.Spacing
import cl.catalina.cuaderno.ui.theme.Sizes
import cl.catalina.cuaderno.ui.theme.Radii
import cl.catalina.cuaderno.ui.theme.Palette
import cl.catalina.cuaderno.ui.theme.GlassSlider
import cl.catalina.cuaderno.ui.theme.Cuaderno
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.ink.ToolDefaults
import cl.catalina.cuaderno.ink.FontCatalog
import cl.catalina.cuaderno.ui.theme.GlassSwitch
import androidx.compose.ui.unit.sp
import cl.catalina.cuaderno.ink.model.InkTool
import java.util.Locale
import kotlin.math.roundToInt

/** Panel de la herramienta de tinta actual: vista previa, grosor, opacidad y favoritos. */
@Composable
fun ToolOptionsPanel(
    tools: ToolState,
    onWidthChange: (Float) -> Unit,
    onColorChange: (Int) -> Unit,
    onPinFavorite: (Int) -> Unit,
    onNibAngleChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onAddFavorite: () -> Unit,
    onBeautifyChange: (Boolean) -> Unit,
    onBeautifyFontChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tool = tools.currentTool
    StyleOptionsPanel(
        title = ToolDefaults.displayName(tool),
        preview = { m -> StrokePreview(style = tools.currentStrokeStyle, modifier = m) },
        style = tools.styleOf(tool),
        widthRange = ToolDefaults.widthRange(tool),
        palette = null,
        favorites = tools.favorites,
        onWidthChange = onWidthChange,
        onColorChange = onColorChange,
        onPinFavorite = onPinFavorite,
        onAddFavorite = onAddFavorite,
        // El destacador tiene su transparencia fija (se dibuja bajo la tinta).
        opacity = if (tool == InkTool.HIGHLIGHTER) null else tools.opacity,
        onOpacityChange = onOpacityChange,
        modifier = modifier,
        footer = {
            BeautifySection(
                on = tools.beautifyOn(tool),
                font = tools.beautifyFontOf(tool),
                onChange = onBeautifyChange,
                onFontChange = onBeautifyFontChange,
            )
        },
    ) {
        if (tool == InkTool.FOUNTAIN) {
            ValueRow("Ángulo de la punta", "${tools.nibAngleDeg.roundToInt()}°")
            GlassSlider(tools.nibAngleDeg, onNibAngleChange, 0f..180f, contentDescription = "Ángulo de la punta")
            Spacer(Modifier.height(Spacing.s))
        }
    }
}

/**
 * "Embellecer al escribir" de ESTA herramienta: interruptor y, si está activo, una fila
 * deslizable de fuentes (cada una escrita con su letra; las favoritas primero). Cada lápiz
 * recuerda lo suyo.
 */
@Composable
private fun BeautifySection(on: Boolean, font: String, onChange: (Boolean) -> Unit, onFontChange: (String) -> Unit) {
    val c = Cuaderno.colors
    Spacer(Modifier.height(Spacing.s))
    Box(Modifier.fillMaxWidth().height(Sizes.border).background(c.divider))
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs)) {
        SymbolIcon(Sym.autoFixHigh, null, size = Sizes.iconSmall, tint = if (on) c.accent else c.inkMuted)
        Spacer(Modifier.width(Spacing.s))
        Column(Modifier.weight(1f)) {
            Text("Embellecer al escribir", style = MaterialTheme.typography.labelLarge, color = c.ink)
            Text(
                if (on) "Convierte tu letra 1,5 s después de escribir" else "Solo para esta herramienta",
                style = MaterialTheme.typography.labelSmall,
                color = c.inkMuted,
            )
        }
        GlassSwitch(on, onChange)
    }
    androidx.compose.animation.AnimatedVisibility(on) {
        val favorites = FontCatalog.favorites
        val fonts = remember(favorites) { FontCatalog.fonts.sortedBy { if (it.key in favorites) 0 else 1 } }
        val listState = androidx.compose.foundation.lazy.rememberLazyListState(
            initialFirstVisibleItemIndex = fonts.indexOfFirst { it.key == font }.coerceAtLeast(0),
        )
        androidx.compose.foundation.lazy.LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs),
        ) {
            items(fonts.size, key = { fonts[it].key }) { i ->
                val f = fonts[i]
                val selected = f.key == font
                val shape = RoundedCornerShape(Radii.small)
                Box(
                    Modifier
                        .height(Sizes.touch)
                        .clip(shape)
                        .background(if (selected) c.accentSoft else c.glass)
                        .border(Sizes.border, if (selected) c.accent else c.divider, shape)
                        .clickable(role = Role.RadioButton, onClickLabel = "Embellecer con ${f.displayName}") { onFontChange(f.key) }
                        .padding(horizontal = Spacing.m),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(f.displayName, fontFamily = fontFamilyOf(f.key), fontSize = 18.sp, color = c.ink, maxLines = 1)
                }
            }
        }
    }
}

/** Etiqueta a la izquierda y valor numérico a la derecha (label-md, cifras de ancho fijo). */
@Composable
fun ValueRow(label: String, value: String) {
    val c = Cuaderno.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.inkMuted)
        Text(value, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = c.ink)
    }
}

/**
 * Panel de estilo (.glass-popover del diseño, 288 dp): vista previa del trazo, Grosor, Opacidad
 * (si [opacity] no es null), opciones extra, paleta (solo si [palette] no es null: línea y cinta)
 * y Favoritos con el botón +. Lo usan la tinta, la línea divisoria y la cinta.
 */
@Composable
fun StyleOptionsPanel(
    title: String,
    preview: @Composable (Modifier) -> Unit,
    style: ToolStyle,
    widthRange: ClosedFloatingPointRange<Float>,
    palette: List<Int>?,
    favorites: List<Int>,
    onWidthChange: (Float) -> Unit,
    onColorChange: (Int) -> Unit,
    onPinFavorite: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onAddFavorite: (() -> Unit)? = null,
    opacity: Float? = null,
    onOpacityChange: (Float) -> Unit = {},
    footer: @Composable ColumnScope.() -> Unit = {},
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    val c = Cuaderno.colors
    GlassPanel("panel-estilo", modifier.width(288.dp).semantics { contentDescription = "Opciones: $title" }) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(Spacing.m),
        ) {
            // Vista previa: caja blanca al 55 % con borde blanco al 60 %.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(Radii.card))
                    .background(Palette.surfaceContainerLowest.copy(alpha = 0.55f))
                    .border(Sizes.border, Color.White.copy(alpha = 0.60f), RoundedCornerShape(Radii.card))
                    .padding(horizontal = Spacing.m),
            ) { preview(Modifier.fillMaxSize()) }
            Spacer(Modifier.height(Spacing.m))

            ValueRow("Grosor", String.format(Locale.US, "%.1f pt", style.width))
            GlassSlider(style.width, onWidthChange, widthRange, contentDescription = "Grosor del trazo")
            Spacer(Modifier.height(Spacing.s))

            if (opacity != null) {
                ValueRow("Opacidad", "${(opacity * 100).roundToInt()}%")
                GlassSlider(opacity, onOpacityChange, 0.2f..1f, contentDescription = "Opacidad del trazo")
                Spacer(Modifier.height(Spacing.s))
            }

            extra()

            // Colores: la paleta de la herramienta (línea y cinta), los pasteles y el arcoíris.
            Text("Colores", style = MaterialTheme.typography.labelMedium, color = c.inkMuted)
            ColorChoices(palette.orEmpty(), style.color, onColorChange)
            Spacer(Modifier.height(Spacing.s))

            // Favoritos: separador fino arriba, fila de círculos y el botón +.
            Box(Modifier.fillMaxWidth().height(Sizes.border).background(c.divider))
            Spacer(Modifier.height(Spacing.s))
            Text("Favoritos", style = MaterialTheme.typography.labelMedium, color = c.inkMuted)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(ShelfDims.swatch + Spacing.s - ShelfDims.swatchCell)) {
                    favorites.forEachIndexed { slot, col ->
                        FavoriteDot(
                            color = Color(col),
                            selected = (col and 0xFFFFFF) == (style.color and 0xFFFFFF),
                            description = "Favorito ${slot + 1} (mantén presionado para guardar aquí el color actual)",
                            onClick = { onColorChange(col) },
                            onLongClick = { onPinFavorite(slot) },
                        )
                    }
                }
                if (onAddFavorite != null) {
                    Box(
                        Modifier
                            .size(Sizes.touch)
                            .clickable(role = Role.Button, onClickLabel = "Añadir favorito", onClick = onAddFavorite),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(ShelfDims.swatch).border(Sizes.border, Palette.inkLine(0.20f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { SymbolIcon(Sym.add, "Añadir el color actual a favoritos", size = 15.dp, tint = c.inkMuted) }
                    }
                }
            }
            footer()
        }
    }
}

/** Círculo de color. Con [onLongClick] admite mantener presionado. */
@Composable
fun ColorSwatch(
    color: Int,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    size: Dp = 34.dp,
) {
    val ring = if (selected) MaterialTheme.colorScheme.primary else Color(0x33000000)
    Box(
        Modifier
            .size(size)
            .border(if (selected) 3.dp else 1.dp, ring, CircleShape)
            .padding(if (selected) 5.dp else 2.dp)
            .clip(CircleShape)
            .background(Color(color))
            .pointerInput(onClick, onLongClick) {
                detectTapGestures(
                    onTap = { onClick() },
                    onLongPress = onLongClick?.let { { _ -> it() } },
                )
            },
        contentAlignment = Alignment.Center,
    ) {}
}
