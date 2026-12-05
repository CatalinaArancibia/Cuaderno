package cl.catalina.cuaderno.ui.canvas

import android.graphics.RectF
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import cl.catalina.cuaderno.ui.theme.glassShadow
import cl.catalina.cuaderno.ui.theme.Palette
import cl.catalina.cuaderno.ui.theme.ShadowLayer
import cl.catalina.cuaderno.ui.theme.GlassShadow
import cl.catalina.cuaderno.ui.theme.GlassPillButton
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.ink.ToolSelection
import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ui.theme.Cuaderno
import cl.catalina.cuaderno.ui.theme.GlassIconButton
import cl.catalina.cuaderno.ui.theme.Motion
import cl.catalina.cuaderno.ui.theme.Radii
import cl.catalina.cuaderno.ui.theme.Shadows
import cl.catalina.cuaderno.ui.theme.Sizes
import cl.catalina.cuaderno.ui.theme.Spacing
import cl.catalina.cuaderno.ui.theme.Sym
import cl.catalina.cuaderno.ui.theme.SymbolIcon
import cl.catalina.cuaderno.ui.theme.glass

/** Medidas de la repisa. */
object ShelfDims {
    /** Grosor de la repisa (h-16: alto si está arriba, ancho si está a la izquierda). */
    val thickness = 64.dp
    /** Zona táctil de cada instrumento (los dibujos de 32 dp quedan a ~16 dp entre sí). */
    val slot = 48.dp
    /** Tamaño del dibujo del instrumento (w-8 h-16). */
    val spriteW = 32.dp
    val spriteH = 64.dp
    /** El elegido sube y los demás bajan esto (translateY ±10). */
    val raise = 10.dp
    /** Círculos de color (w-6) y su zona táctil. */
    val swatch = 24.dp
    val swatchCell = 44.dp
    /** Margen entre la repisa y el borde de la pantalla (py-gutter-lg). */
    val margin = 24.dp
}

/** Qué panel de la repisa está abierto. */
enum class ShelfPanel { NONE, OPTIONS, TOOLS, COLOR, SEARCH, MORE }

/** Herramientas secundarias: van en el panel "Herramientas"; las 2 más recientes, en la repisa. */
enum class SecondaryTool(val label: String, val symbol: String) {
    LASSO("Lazo", Sym.lassoSelect),
    TEXT("Texto", Sym.textFields),
    TAPE("Cinta", Sym.rectangle),
    STICKY("Post-it", Sym.stickyNote2),
    LASER("Láser", Sym.stylusLaserPointer),
    SHAPES("Figuras", Sym.shapeRecognition),
    LINE("Línea", Sym.shapeLine),
    SEARCH("Buscar", Sym.search),
    IMAGE("Imagen", Sym.image),
    BEAUTIFY("Embellecer al escribir", Sym.autoFixHigh),
    MAGNIFIER("Lupa", Sym.magnificationLarge),
    RULER("Regla", Sym.straighten),
}

/** ¿Está "encendida" la herramienta secundaria? */
fun SecondaryTool.isOn(tools: ToolState, magOn: Boolean, rulerOn: Boolean = false): Boolean = when (this) {
    SecondaryTool.RULER -> rulerOn
    SecondaryTool.LASSO -> tools.selection == ToolSelection.SELECT
    SecondaryTool.TEXT -> tools.selection == ToolSelection.TEXT
    SecondaryTool.TAPE -> tools.selection == ToolSelection.TAPE
    SecondaryTool.STICKY -> tools.selection == ToolSelection.STICKY
    SecondaryTool.LASER -> tools.selection == ToolSelection.LASER
    SecondaryTool.SHAPES -> tools.shapesEnabled
    SecondaryTool.LINE -> tools.selection == ToolSelection.LINE
    SecondaryTool.BEAUTIFY -> tools.beautify
    SecondaryTool.MAGNIFIER -> magOn
    SecondaryTool.SEARCH, SecondaryTool.IMAGE -> false
}

fun ShelfTool.inkTool(): InkTool? = when (this) {
    ShelfTool.FOUNTAIN -> InkTool.FOUNTAIN
    ShelfTool.PENCIL -> InkTool.PENCIL
    ShelfTool.BALLPOINT -> InkTool.BALLPOINT
    ShelfTool.HIGHLIGHTER -> InkTool.HIGHLIGHTER
    else -> null
}

fun ShelfTool.isActive(tools: ToolState, rulerOn: Boolean): Boolean = when (this) {
    ShelfTool.ERASER -> tools.eraserSelected
    ShelfTool.RULER -> rulerOn
    else -> tools.selection == ToolSelection.INK && tools.currentTool == inkTool()
}

// ------------------------------------------------------------------ zonas de vidrio

/**
 * Registro de las zonas donde Compose dibuja vidrio en el editor. El lienzo (View nativa debajo)
 * dibuja ahí una versión desenfocada de sí mismo; ver GlassBackdrop.
 */
class GlassRegions {
    val map = mutableStateMapOf<String, Pair<RectF, Float>>()
}

/** Registro de zonas de vidrio del editor (null fuera del editor: ahí no se registra nada). */
val LocalGlassRegions = staticCompositionLocalOf<GlassRegions?> { null }

/** Panel de vidrio del editor: registra su zona para que el lienzo dibuje el desenfoque detrás. */
@Composable
fun GlassPanel(key: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val regions = LocalGlassRegions.current
    val shape = RoundedCornerShape(Radii.menu)
    Box(
        modifier
            .then(if (regions != null) Modifier.glassRegion(regions, key, Radii.menu) else Modifier)
            .glass(shape, elevation = Shadows.popover),
    ) {
        CompositionLocalProvider(LocalContentColor provides Cuaderno.colors.ink) { content() }
    }
}

/** Registra este elemento como zona de vidrio (con su radio de esquina) mientras exista. */
@Composable
fun Modifier.glassRegion(regions: GlassRegions, key: String, radius: Dp): Modifier {
    val r = with(LocalDensity.current) { radius.toPx() }
    DisposableEffect(key) { onDispose { regions.map.remove(key) } }
    return onGloballyPositioned { c ->
        val b = c.boundsInRoot()
        val old = regions.map[key]?.first
        if (old == null || old.left != b.left || old.top != b.top || old.right != b.right || old.bottom != b.bottom) {
            regions.map[key] = RectF(b.left, b.top, b.right, b.bottom) to r
        }
    }
}

// ------------------------------------------------------------------ repisa

/**
 * Repisa de herramientas flotante de vidrio (.glass-bar del diseño), horizontal (arriba) o
 * vertical (a la izquierda). Atrás/deshacer/rehacer · instrumentos dibujados (el activo sube) ·
 * 5 favoritos + arcoíris · recientes + "Herramientas" · menú y ocultar.
 * Deslizar la repisa hacia arriba (o a la izquierda si es vertical) la oculta.
 */
@Composable
fun ToolShelf(
    tools: ToolState,
    vertical: Boolean,
    compact: Boolean,
    rulerOn: Boolean,
    /** La regla se muestra entre los instrumentos de la repisa (por defecto no; ver "Herramientas"). */
    rulerOnShelf: Boolean,
    magOn: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    recents: List<SecondaryTool>,
    toolsPanelOpen: Boolean,
    regions: GlassRegions,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onShelfTool: (ShelfTool) -> Unit,
    onSecondary: (SecondaryTool) -> Unit,
    onToolsPanel: () -> Unit,
    onFavorite: (Int) -> Unit,
    onPinFavorite: (Int) -> Unit,
    onRainbow: () -> Unit,
    onHide: () -> Unit,
    onAnchor: (String, Rect) -> Unit,
    moreMenu: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val hideDistance = with(density) { 40.dp.toPx() }
    val shape = RoundedCornerShape(Radii.bar)
    // Solo el eje perpendicular a la repisa: así no compite con su desplazamiento.
    val hideGesture = Modifier.pointerInput(vertical) {
        var total = 0f
        val onDrag = { change: androidx.compose.ui.input.pointer.PointerInputChange, d: Float ->
            total += d
            if (total < -hideDistance) { total = 0f; change.consume(); onHide() }
        }
        if (vertical) detectHorizontalDragGestures(onDragStart = { total = 0f }, onHorizontalDrag = onDrag)
        else detectVerticalDragGestures(onDragStart = { total = 0f }, onVerticalDrag = onDrag)
    }
    val base = modifier
        .glassRegion(regions, "repisa", Radii.bar)
        .glass(shape, elevation = Shadows.bar)
        .then(hideGesture)
    // gap-gutter-lg entre grupos (gutter-sm si la pantalla es angosta).
    val gap = if (compact) Spacing.s else Spacing.l
    // Los botones dibujan 40 dp con zona táctil de 44: así quedan a 8 dp como en el diseño.
    val inner = Arrangement.spacedBy(Spacing.xs)

    val buttons: @Composable () -> Unit = {
        GlassIconButton(Sym.arrowBack, "Volver a la biblioteca", onBack)
        GlassIconButton(Sym.undo, "Deshacer", onUndo, enabled = canUndo)
        GlassIconButton(Sym.redo, "Rehacer", onRedo, enabled = canRedo)
    }
    val trailing: @Composable () -> Unit = {
        if (!compact) for (s in recents.take(2)) {
            ShelfButton(s.symbol, s.label, s.isOn(tools, magOn, rulerOn),{ onSecondary(s) }, Modifier.onGloballyPositioned { onAnchor(s.name, it.boundsInRoot()) })
        }
        val anchor = Modifier.onGloballyPositioned { onAnchor("tools", it.boundsInRoot()) }
        if (compact || vertical) GlassIconButton(Sym.gridView, "Herramientas", onToolsPanel, anchor, selected = toolsPanelOpen)
        else GlassPillButton("Herramientas", onToolsPanel, anchor, symbol = Sym.gridView)
    }
    val colors = Modifier.onGloballyPositioned { onAnchor("colors", it.boundsInRoot()) }

    if (vertical) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(gap),
            modifier = base.width(ShelfDims.thickness).verticalScroll(rememberScrollState()).padding(vertical = Spacing.m),
        ) {
            Column(verticalArrangement = inner) { buttons() }
            ShelfDivider(true)
            ToolsArea(tools, rulerOn, rulerOnShelf, true, onShelfTool, onAnchor)
            ShelfDivider(true)
            ColorDots(tools, true, onFavorite, onPinFavorite, onRainbow, colors)
            ShelfDivider(true)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = inner) {
                trailing()
                moreMenu()
                GlassIconButton(Sym.keyboardDoubleArrowLeft, "Ocultar la repisa", onHide)
            }
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap),
            modifier = base.height(ShelfDims.thickness).horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.m),
        ) {
            Row(horizontalArrangement = inner) { buttons() }
            ShelfDivider(false)
            ToolsArea(tools, rulerOn, rulerOnShelf, false, onShelfTool, onAnchor)
            ShelfDivider(false)
            ColorDots(tools, false, onFavorite, onPinFavorite, onRainbow, colors)
            ShelfDivider(false)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = inner) {
                trailing()
                moreMenu()
                GlassIconButton(Sym.keyboardDoubleArrowUp, "Ocultar la repisa", onHide)
            }
        }
    }
}

/** Separador fino: 28 dp, on-surface al 10 %. */
@Composable
private fun ShelfDivider(vertical: Boolean) {
    val c = Cuaderno.colors
    Box((if (vertical) Modifier.width(28.dp).height(Sizes.border) else Modifier.height(28.dp).width(Sizes.border)).background(c.divider))
}

/**
 * Los 6 instrumentos de pie, con el borde inferior esmerilado (.shelf-lip) que tapa a los que
 * no están elegidos. El área recorta lo que sobresale (como overflow: hidden).
 */
@Composable
private fun ToolsArea(
    tools: ToolState,
    rulerOn: Boolean,
    rulerOnShelf: Boolean,
    vertical: Boolean,
    onShelfTool: (ShelfTool) -> Unit,
    onAnchor: (String, Rect) -> Unit,
) {
    val area = if (vertical) Modifier.width(ShelfDims.thickness) else Modifier.height(ShelfDims.thickness)
    Box(area.clipToBounds()) {
        val slots: @Composable () -> Unit = {
            for (tool in ShelfTool.entries.filter { it != ShelfTool.RULER || rulerOnShelf }) {
                ShelfToolSlot(
                    tool = tool,
                    active = tool.isActive(tools, rulerOn),
                    tip = tool.inkTool()?.let { Color(tools.styleOf(it).color) } ?: Color.Transparent,
                    vertical = vertical,
                    onClick = { onShelfTool(tool) },
                    onPlaced = { onAnchor(tool.name, it) },
                )
            }
        }
        if (vertical) Column { slots() } else Row { slots() }
        ShelfLip(vertical, Modifier.align(if (vertical) Alignment.CenterStart else Alignment.BottomCenter))
    }
}

/** .shelf-lip: degradado blanco 15 % → 65 % con una línea de luz al 65 %, de 12 dp. */
@Composable
private fun ShelfLip(vertical: Boolean, modifier: Modifier) {
    val lip = listOf(Color.White.copy(alpha = 0.15f), Color.White.copy(alpha = 0.65f))
    val edge = Color.White.copy(alpha = 0.65f)
    if (vertical) {
        Box(
            modifier.width(12.dp).fillMaxHeight()
                .clip(RoundedCornerShape(topStart = Radii.menu, bottomStart = Radii.menu))
                .background(Brush.horizontalGradient(lip.reversed()))
                .drawBehind { drawLine(edge, Offset(size.width, 0f), Offset(size.width, size.height), strokeWidth = 1.dp.toPx()) },
        )
    } else {
        Box(
            modifier.height(12.dp).fillMaxWidth()
                .clip(RoundedCornerShape(bottomStart = Radii.menu, bottomEnd = Radii.menu))
                .background(Brush.verticalGradient(lip))
                .drawBehind { drawLine(edge, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx()) },
        )
    }
}

/** Un instrumento: el elegido sube 10 dp, los demás bajan 10 dp (180 ms). Zona táctil de 48 dp. */
@Composable
private fun ShelfToolSlot(
    tool: ShelfTool,
    active: Boolean,
    tip: Color,
    vertical: Boolean,
    onClick: () -> Unit,
    onPlaced: (Rect) -> Unit,
) {
    val shift by animateDpAsState(if (active) -ShelfDims.raise else ShelfDims.raise, Motion.toolSlot(), label = "subir")
    val lift by animateFloatAsState(if (active) 1f else 0f, Motion.toolSlot(), label = "sombra")
    val interaction = remember { MutableInteractionSource() }
    val desc = tool.label + if (active) " (elegida; toca de nuevo para sus opciones)" else ""
    Box(
        Modifier
            .then(if (vertical) Modifier.width(ShelfDims.thickness).height(ShelfDims.slot) else Modifier.width(ShelfDims.slot).height(ShelfDims.thickness))
            .onGloballyPositioned { onPlaced(it.boundsInRoot()) }
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) {
        ToolSprite(
            tool, tip, lift,
            Modifier
                .then(if (vertical) Modifier.offset(x = -shift) else Modifier.offset(y = shift))
                .requiredSize(ShelfDims.spriteW, ShelfDims.spriteH)
                .graphicsLayer { if (vertical) rotationZ = 90f },
        )
    }
}

/** Botón redondo plano dentro de la repisa (para no poner vidrio sobre vidrio). */
@Composable
fun ShelfButton(symbol: String, label: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = Cuaderno.colors
    Box(
        modifier
            .size(Sizes.touch)
            .clip(CircleShape)
            .background(if (on) c.accentSoft else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SymbolIcon(symbol, label, tint = when { !enabled -> c.inkFaint; on -> c.accent; else -> c.ink })
    }
}

/**
 * Los 5 favoritos de la herramienta activa en una fila (columna si la repisa es vertical) y el
 * círculo arcoíris. Se ven de 24 dp a 8 dp entre sí; cada uno se toca en 44 dp (las zonas
 * táctiles se superponen un poco, sin dejar huecos).
 */
@Composable
private fun ColorDots(
    tools: ToolState,
    vertical: Boolean,
    onFavorite: (Int) -> Unit,
    onPin: (Int) -> Unit,
    onRainbow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = tools.activeStyle.color and 0xFFFFFF
    val spacing = Arrangement.spacedBy(ShelfDims.swatch + Spacing.s - ShelfDims.swatchCell)
    val content: @Composable () -> Unit = {
        tools.favorites.forEachIndexed { slot, color ->
            FavoriteDot(
                color = Color(color),
                selected = (color and 0xFFFFFF) == current,
                description = "Color favorito ${slot + 1}",
                onClick = { onFavorite(color) },
                onLongClick = { onPin(slot) },
            )
        }
        RainbowDot(onRainbow)
    }
    if (vertical) Column(modifier, verticalArrangement = spacing) { content() }
    else Row(modifier, horizontalArrangement = spacing) { content() }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FavoriteDot(color: Color, selected: Boolean, description: String, onClick: () -> Unit, onLongClick: () -> Unit) {
    val c = Cuaderno.colors
    val scale by animateFloatAsState(if (selected) 1f else 0f, Motion.stateChange(), label = "anillo")
    val ringColor = if (c.isDark) c.ink else Palette.inkBlack
    val light = color.luminance() > 0.85f
    Box(
        Modifier
            .size(ShelfDims.swatchCell)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, role = Role.Button)
            .semantics { contentDescription = description + if (selected) " (actual)" else "" },
        contentAlignment = Alignment.Center,
    ) {
        // ring-2 ring-offset-2: anillo de 2 dp separado 2 dp del círculo.
        if (scale > 0f) Box(
            Modifier
                .size(ShelfDims.swatch + 8.dp)
                .graphicsLayer { alpha = scale }
                .border(2.dp, ringColor, CircleShape),
        )
        Box(
            Modifier
                .size(ShelfDims.swatch)
                .clip(CircleShape)
                .background(color)
                .then(if (light) Modifier.border(Sizes.border, Palette.inkLine(0.14f), CircleShape) else Modifier),
        )
    }
}

/** Círculo arcoíris (conic-gradient del diseño) con borde blanco al 80 % y sombra pequeña. */
@Composable
fun RainbowDot(onClick: () -> Unit) {
    val colors = listOf(
        Color(0xFFEF4444), Color(0xFFF59E0B), Color(0xFF10B981), Color(0xFF3B82F6),
        Color(0xFF8B5CF6), Color(0xFFEC4899), Color(0xFFEF4444),
    )
    Box(
        Modifier
            .size(ShelfDims.swatchCell)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Color personalizado" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(ShelfDims.swatch)
                .glassShadow(CircleShape, RainbowShadow)
                .clip(CircleShape)
                .drawBehind {
                    // conic-gradient(from 0deg) empieza arriba; el de Compose, a la derecha.
                    rotate(-90f) { drawCircle(Brush.sweepGradient(colors)) }
                }
                .border(Sizes.border, Color.White.copy(alpha = 0.80f), CircleShape),
        )
    }
}

/** shadow-sm: 0 1 2 / .05. */
private val RainbowShadow = GlassShadow(listOf(ShadowLayer(1.dp, 2.dp, 0.dp, 0.05f)))

/** Píldora de vidrio que queda al ocultar la repisa: tocarla (o deslizarla) la vuelve a mostrar. */
@Composable
fun HiddenShelfPill(vertical: Boolean, regions: GlassRegions, onShow: () -> Unit, modifier: Modifier = Modifier) {
    val c = Cuaderno.colors
    val showDistance = with(LocalDensity.current) { 24.dp.toPx() }
    Box(
        modifier
            .then(if (vertical) Modifier.width(Sizes.touch).height(72.dp) else Modifier.width(72.dp).height(Sizes.touch))
            .clickable(role = Role.Button, onClick = onShow)
            .pointerInput(vertical) {
                var total = 0f
                detectDragGestures(onDragStart = { total = 0f }) { change, drag ->
                    total += if (vertical) drag.x else drag.y
                    if (total > showDistance) { total = 0f; change.consume(); onShow() }
                }
            }
            .semantics { contentDescription = "Mostrar la repisa de herramientas" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .then(if (vertical) Modifier.width(32.dp).height(64.dp) else Modifier.width(64.dp).height(32.dp))
                .glassRegion(regions, "pildora-repisa", 16.dp)
                .glass(CircleShape, elevation = Shadows.bar),
            contentAlignment = Alignment.Center,
        ) {
            SymbolIcon(if (vertical) Sym.chevronRight else Sym.expandMore, null, tint = c.inkMuted)
        }
    }
}

// ------------------------------------------------------------------ paneles

/**
 * Ubica [content] junto a [anchor] (coordenadas de la raíz): debajo de la repisa si está arriba,
 * a su derecha si está a la izquierda, sin salirse de la pantalla.
 */
@Composable
fun AnchoredPanel(anchor: Rect?, shelf: Rect?, vertical: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // top-20 bajo una barra h-16: 16 dp entre la repisa y el panel.
    val gap = with(LocalDensity.current) { Spacing.m.roundToPx() }
    val margin = with(LocalDensity.current) { Spacing.m.roundToPx() }
    Layout(content, modifier) { measurables, constraints ->
        val top = if (vertical) margin else (shelf?.bottom ?: 0f).toInt() + gap
        val maxH = (constraints.maxHeight - top - margin).coerceAtLeast(0)
        val p = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0, maxHeight = maxH))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val a = anchor ?: shelf
            val x: Int
            val y: Int
            if (vertical) {
                x = ((shelf?.right ?: 0f).toInt() + gap)
                y = (((a?.center?.y ?: 0f) - p.height / 3f).toInt()).coerceIn(margin, (constraints.maxHeight - p.height - margin).coerceAtLeast(margin))
            } else {
                y = top
                x = (((a?.center?.x ?: 0f) - p.width / 2f).toInt()).coerceIn(margin, (constraints.maxWidth - p.width - margin).coerceAtLeast(margin))
            }
            p.place(x, y)
        }
    }
}

/** Panel de vidrio con la grilla de herramientas secundarias (ícono y nombre). */
@Composable
fun SecondaryToolsPanel(
    tools: ToolState,
    magOn: Boolean,
    regions: GlassRegions,
    rulerOn: Boolean,
    rulerOnShelf: Boolean,
    onRulerOnShelf: (Boolean) -> Unit,
    onPick: (SecondaryTool) -> Unit,
) {
    val c = Cuaderno.colors
    Column(
        Modifier
            .width(340.dp)
            .glassRegion(regions, "panel-herramientas", Radii.menu)
            .glass(RoundedCornerShape(Radii.menu), elevation = Shadows.popover)
            .padding(Spacing.m),
    ) {
        Text("Herramientas", style = MaterialTheme.typography.titleMedium, color = c.ink, modifier = Modifier.padding(start = Spacing.s, bottom = Spacing.s))
        for (row in SecondaryTool.entries.chunked(4)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                for (t in row) {
                    val on = t.isOn(tools, magOn, rulerOn)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(76.dp)
                            .clip(RoundedCornerShape(Radii.small))
                            .background(if (on) c.accentSoft else Color.Transparent)
                            .clickable(role = Role.Button) { onPick(t) }
                            .padding(vertical = Spacing.s),
                    ) {
                        SymbolIcon(t.symbol, null, tint = if (on) c.accent else c.ink, size = 26.dp)
                        Spacer(Modifier.height(Spacing.xs))
                        Text(
                            t.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (on) c.accent else c.inkMuted,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                        )
                    }
                }
            }
        }
        // La regla no va en la repisa salvo que se pida aquí.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = Spacing.s, top = Spacing.s),
        ) {
            Text(
                "Mostrar la regla en la repisa",
                style = MaterialTheme.typography.labelLarge,
                color = c.ink,
                modifier = Modifier.weight(1f),
            )
            cl.catalina.cuaderno.ui.theme.GlassSwitch(rulerOnShelf, onRulerOnShelf)
        }
    }
}

/** Panel de vidrio con el selector de color personalizado (círculo arcoíris). */
@Composable
fun CustomColorPanel(initial: Int, regions: GlassRegions, onColor: (Int) -> Unit) {
    val c = Cuaderno.colors
    Column(
        Modifier
            .width(320.dp)
            .glassRegion(regions, "panel-color", Radii.menu)
            .glass(RoundedCornerShape(Radii.menu), elevation = Shadows.popover)
            .padding(Spacing.m),
    ) {
        Text("Color personalizado", style = MaterialTheme.typography.titleMedium, color = c.ink)
        Spacer(Modifier.height(Spacing.s))
        HsvColorPicker(initialColor = initial, onColorChange = onColor)
        Spacer(Modifier.height(Spacing.xs))
        Text(
            "Mantén presionado un favorito de la repisa para guardar ahí el color actual.",
            style = MaterialTheme.typography.bodySmall,
            color = c.inkMuted,
        )
    }
}

/** Una acción del menú ⋮ (mosaico con ícono y nombre corto). */
private class MoreAction(
    val label: String,
    val symbol: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val danger: Boolean = false,
)

/**
 * Menú ⋮ de la repisa: panel de vidrio (como la grilla de Herramientas, con el desenfoque del
 * lienzo detrás) con las acciones en mosaicos agrupados por sección, y abajo Ajustes y
 * Diagnóstico como píldoras. Reemplaza a la lista larga del DropdownMenu de Material.
 */
@Composable
fun EditorMoreMenu(
    regions: GlassRegions,
    onDismiss: () -> Unit,
    pageCount: Int,
    canPaste: Boolean,
    verticalPaging: Boolean,
    shelfLeft: Boolean,
    onToggleShelfSide: () -> Unit,
    onOpenPages: () -> Unit,
    onBookmark: () -> Unit,
    onOutline: () -> Unit,
    onAudio: () -> Unit,
    onOcrPage: () -> Unit,
    onStickers: () -> Unit,
    onTemplates: () -> Unit,
    onSaveTemplate: () -> Unit,
    onAddPage: () -> Unit,
    onDuplicatePage: () -> Unit,
    onDeletePage: () -> Unit,
    onToggleTapes: () -> Unit,
    onClearPage: () -> Unit,
    onPaste: () -> Unit,
    onPasteImage: () -> Unit,
    onPaper: (() -> Unit)?,
    onExportPng: () -> Unit,
    onExportPdf: () -> Unit,
    onToggleDirection: () -> Unit,
    onFitPage: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDiagnostics: () -> Unit,
) {
    val c = Cuaderno.colors
    fun act(f: () -> Unit): () -> Unit = { onDismiss(); f() }
    val sections = listOf(
        "Página" to listOfNotNull(
            MoreAction("Miniaturas", Sym.gridView, act(onOpenPages)),
            MoreAction("Agregar", Sym.add, act(onAddPage)),
            MoreAction("Duplicar", Sym.fileCopy, act(onDuplicatePage)),
            onPaper?.let { MoreAction("Tipo de hoja", Sym.texture, act(it)) },
            MoreAction("Marcador", Sym.bookmark, act(onBookmark)),
            MoreAction("Cintas", Sym.rectangle, act(onToggleTapes)),
            MoreAction("Vaciar", Sym.inkEraser, act(onClearPage)),
            MoreAction("Eliminar", Sym.delete, act(onDeletePage), enabled = pageCount > 1, danger = true),
        ),
        "Insertar" to listOf(
            MoreAction("Pegar", Sym.contentPaste, act(onPaste), enabled = canPaste),
            MoreAction("Pegar imagen", Sym.image, act(onPasteImage)),
            MoreAction("Stickers", Sym.emojiEmotions, act(onStickers)),
            MoreAction("Desde plantilla", Sym.noteAdd, act(onTemplates)),
        ),
        "Cuaderno" to listOf(
            MoreAction("Esquema", Sym.toc, act(onOutline)),
            MoreAction("Audio", Sym.mic, act(onAudio)),
            MoreAction("Extraer texto", Sym.documentScanner, act(onOcrPage)),
            MoreAction("Guardar plantilla", Sym.widgets, act(onSaveTemplate)),
            MoreAction("Exportar PNG", Sym.image, act(onExportPng)),
            MoreAction("Exportar PDF", Sym.pictureAsPdf, act(onExportPdf)),
        ),
        "Vista" to listOf(
            MoreAction("Ajustar página", Sym.pinchZoomOut, act(onFitPage)),
            MoreAction(if (verticalPaging) "Pasar al lado" else "Pasar hacia arriba", Sym.swipeVertical, act(onToggleDirection)),
            MoreAction(
                if (shelfLeft) "Repisa arriba" else "Repisa a la izquierda",
                if (shelfLeft) Sym.topPanelOpen else Sym.leftPanelOpen,
                act(onToggleShelfSide),
            ),
        ),
    )
    Column(
        Modifier
            .width(MORE_PANEL_WIDTH)
            .glassRegion(regions, "panel-mas", Radii.menu)
            .glass(RoundedCornerShape(Radii.menu), elevation = Shadows.popover)
            .verticalScroll(rememberScrollState())
            .padding(Spacing.m),
    ) {
        sections.forEachIndexed { i, (title, actions) ->
            if (i > 0) {
                Box(Modifier.padding(vertical = Spacing.s).fillMaxWidth().height(Sizes.border).background(c.divider))
            }
            Text(
                title.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = c.inkFaint,
                modifier = Modifier.padding(start = Spacing.s, bottom = Spacing.xs),
            )
            for (row in actions.chunked(4)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    for (a in row) MoreTile(a)
                }
            }
        }
        Spacer(Modifier.height(Spacing.m))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.fillMaxWidth()) {
            GlassPillButton("Ajustes", act(onOpenSettings), Modifier.weight(1f), symbol = Sym.tune, elevation = Shadows.none)
            GlassPillButton("Diagnóstico", act(onOpenDiagnostics), Modifier.weight(1f), symbol = Sym.stylus, elevation = Shadows.none)
        }
    }
}

@Composable
private fun MoreTile(a: MoreAction) {
    val c = Cuaderno.colors
    val tint = when {
        !a.enabled -> c.inkFaint
        a.danger -> c.danger
        else -> c.ink
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(MORE_TILE_WIDTH)
            .clip(RoundedCornerShape(Radii.small))
            .clickable(enabled = a.enabled, role = Role.Button, onClick = a.onClick)
            .padding(vertical = Spacing.s),
    ) {
        // Ícono en un círculo de vidrio suave, como los botones de la repisa.
        Box(
            Modifier
                .size(Sizes.iconButton)
                .background(if (a.danger && a.enabled) c.danger.copy(alpha = 0.10f) else c.glass, CircleShape)
                .border(Sizes.border, c.glassEdgeTop, CircleShape),
            contentAlignment = Alignment.Center,
        ) { SymbolIcon(a.symbol, null, tint = tint, size = Sizes.icon) }
        Spacer(Modifier.height(Spacing.xs))
        Text(
            a.label,
            style = MaterialTheme.typography.labelSmall,
            color = if (a.enabled) (if (a.danger) c.danger else c.inkMuted) else c.inkFaint,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

private val MORE_TILE_WIDTH = 76.dp
private val MORE_PANEL_WIDTH = 76.dp * 4 + 4.dp * 3 + 16.dp * 2
