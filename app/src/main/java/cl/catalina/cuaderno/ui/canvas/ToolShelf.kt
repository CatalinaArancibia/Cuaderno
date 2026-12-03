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
    /** Grosor de la repisa (alto si está arriba, ancho si está a la izquierda). */
    val thickness = 84.dp
    /** Espacio de cada instrumento. */
    val slot = 44.dp
    val slotCompact = 40.dp
    /** Tamaño del dibujo del instrumento (más alto que la repisa: el borde lo tapa en parte). */
    val spriteW = 40.dp
    val spriteH = 96.dp
    /** Cuánto sube la herramienta activa. */
    val raise = 8.dp
    val swatch = 28.dp
    val swatchCell = 38.dp
    /** Margen entre la repisa y el borde de la pantalla. */
    val margin = 8.dp
}

/** Qué panel de la repisa está abierto. */
enum class ShelfPanel { NONE, OPTIONS, TOOLS, COLOR, SEARCH }

/** Herramientas secundarias: van en el panel "Herramientas"; las 2 más recientes, en la repisa. */
enum class SecondaryTool(val label: String, val symbol: String) {
    LASSO("Lazo", Sym.lassoSelect),
    TEXT("Texto", Sym.textFields),
    TAPE("Cinta", Sym.rectangle),
    LASER("Láser", Sym.stylusLaserPointer),
    SHAPES("Figuras", Sym.shapeRecognition),
    LINE("Línea", Sym.shapeLine),
    SEARCH("Buscar", Sym.search),
    IMAGE("Imagen", Sym.image),
    BEAUTIFY("Embellecer al escribir", Sym.autoFixHigh),
    MAGNIFIER("Lupa", Sym.magnificationLarge),
}

/** ¿Está "encendida" la herramienta secundaria? */
fun SecondaryTool.isOn(tools: ToolState, magOn: Boolean): Boolean = when (this) {
    SecondaryTool.LASSO -> tools.selection == ToolSelection.SELECT
    SecondaryTool.TEXT -> tools.selection == ToolSelection.TEXT
    SecondaryTool.TAPE -> tools.selection == ToolSelection.TAPE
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
            .glass(shape, elevation = Shadows.glassRaised),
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
 * Repisa de herramientas flotante de vidrio. Horizontal (arriba) o vertical (a la izquierda).
 * Izquierda: atrás, deshacer, rehacer. Centro: instrumentos dibujados (el activo sube 8 dp).
 * Luego: herramientas secundarias recientes y el botón "Herramientas". Derecha: los 5 colores
 * favoritos de la herramienta activa y el círculo arcoíris. Al final: menú y ocultar.
 * Deslizar la repisa hacia arriba (o a la izquierda si es vertical) la oculta.
 */
@Composable
fun ToolShelf(
    tools: ToolState,
    vertical: Boolean,
    compact: Boolean,
    rulerOn: Boolean,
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
    val slot = if (compact) ShelfDims.slotCompact else ShelfDims.slot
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
        .glass(shape, elevation = Shadows.glassRaised)
        .then(hideGesture)

    val content: @Composable () -> Unit = {
        GlassIconButton(Sym.arrowBack, "Volver a la biblioteca", onBack)
        GlassIconButton(Sym.undo, "Deshacer", onUndo, enabled = canUndo)
        GlassIconButton(Sym.redo, "Rehacer", onRedo, enabled = canRedo)
        ShelfDivider(vertical)
        for (tool in ShelfTool.entries) {
            ShelfToolSlot(
                tool = tool,
                active = tool.isActive(tools, rulerOn),
                tip = tool.inkTool()?.let { Color(tools.styleOf(it).color) } ?: Color.Transparent,
                vertical = vertical,
                slot = slot,
                onClick = { onShelfTool(tool) },
                onPlaced = { onAnchor(tool.name, it) },
            )
        }
        ShelfDivider(vertical)
        if (!compact) for (s in recents.take(2)) {
            ShelfButton(s.symbol, s.label, s.isOn(tools, magOn), { onSecondary(s) }, Modifier.onGloballyPositioned { onAnchor(s.name, it.boundsInRoot()) })
        }
        ShelfButton(Sym.apps, "Herramientas", toolsPanelOpen, onToolsPanel, Modifier.onGloballyPositioned { onAnchor("tools", it.boundsInRoot()) })
        ShelfDivider(vertical)
        ColorGrid(tools, vertical, onFavorite, onPinFavorite, onRainbow, Modifier.onGloballyPositioned { onAnchor("colors", it.boundsInRoot()) })
        ShelfDivider(vertical)
        moreMenu()
        GlassIconButton(if (vertical) Sym.keyboardDoubleArrowLeft else Sym.keyboardDoubleArrowUp, "Ocultar la repisa", onHide)
    }

    if (vertical) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = base.width(ShelfDims.thickness).verticalScroll(rememberScrollState()).padding(vertical = Spacing.m),
        ) { content() }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = base.height(ShelfDims.thickness).horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.m),
        ) { content() }
    }
}

@Composable
private fun ShelfDivider(vertical: Boolean) {
    val c = Cuaderno.colors
    val m = if (vertical) Modifier.padding(vertical = Spacing.s).width(36.dp).height(Sizes.border)
    else Modifier.padding(horizontal = Spacing.s).height(36.dp).width(Sizes.border)
    Box(m.background(c.glassEdgeBottom))
}

/** Un instrumento en la repisa. Guardado más abajo; el activo sube [ShelfDims.raise]. */
@Composable
private fun ShelfToolSlot(
    tool: ShelfTool,
    active: Boolean,
    tip: Color,
    vertical: Boolean,
    slot: Dp,
    onClick: () -> Unit,
    onPlaced: (Rect) -> Unit,
) {
    // Distancia del centro del dibujo al centro de la repisa: la punta asoma, el resto queda tapado.
    val shift by animateDpAsState(if (active) 12.dp else 12.dp + ShelfDims.raise, Motion.medium(), label = "subir")
    val lift by animateFloatAsState(if (active) 1f else 0f, Motion.medium(), label = "sombra")
    val interaction = remember { MutableInteractionSource() }
    val desc = tool.label + if (active) " (elegida; toca de nuevo para sus opciones)" else ""
    Box(
        Modifier
            .then(if (vertical) Modifier.fillMaxWidth().height(slot) else Modifier.width(slot).fillMaxHeight())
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

/** Favoritos (3 × 2 en horizontal, 2 × 3 en vertical) con el arcoíris en la última casilla. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ColorGrid(
    tools: ToolState,
    vertical: Boolean,
    onFavorite: (Int) -> Unit,
    onPin: (Int) -> Unit,
    onRainbow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = tools.activeStyle.color
    val cells: List<@Composable () -> Unit> = tools.favorites.mapIndexed { slot, color ->
        @Composable {
            ColorDot(
                color = Color(color),
                selected = color == current,
                description = "Color favorito ${slot + 1}",
                onClick = { onFavorite(color) },
                onLongClick = { onPin(slot) },
            )
        }
    } + listOf(@Composable { RainbowDot(onRainbow) })
    val perLine = if (vertical) 2 else 3
    if (vertical) {
        Column(modifier) { for (line in cells.chunked(perLine)) Row { line.forEach { it() } } }
    } else {
        Column(modifier) { for (line in cells.chunked(perLine)) Row { line.forEach { it() } } }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ColorDot(color: Color, selected: Boolean, description: String, onClick: () -> Unit, onLongClick: () -> Unit) {
    val c = Cuaderno.colors
    val ring by animateDpAsState(if (selected) 2.dp else 0.dp, Motion.short(), label = "anillo")
    Box(
        Modifier
            .size(ShelfDims.swatchCell)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, role = Role.Button)
            .semantics { contentDescription = description + if (selected) " (actual)" else "" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(ShelfDims.swatch + 6.dp)
                .border(ring, if (selected) c.ink else Color.Transparent, CircleShape)
                .padding(3.dp)
                .clip(CircleShape)
                .background(color)
                .border(Sizes.border, c.glassEdgeBottom, CircleShape),
        )
    }
}

@Composable
private fun RainbowDot(onClick: () -> Unit) {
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
                .clip(CircleShape)
                .background(
                    Brush.sweepGradient(
                        listOf(
                            Color(0xFFFF3B30), Color(0xFFFFCC00), Color(0xFF34C759), Color(0xFF00C7BE),
                            Color(0xFF007AFF), Color(0xFFAF52DE), Color(0xFFFF2D55), Color(0xFFFF3B30),
                        ),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(Color.White))
        }
    }
}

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
                .glass(CircleShape, elevation = Shadows.glass),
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
    val gap = with(LocalDensity.current) { 10.dp.roundToPx() }
    val margin = with(LocalDensity.current) { 12.dp.roundToPx() }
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
    onPick: (SecondaryTool) -> Unit,
) {
    val c = Cuaderno.colors
    Column(
        Modifier
            .width(340.dp)
            .glassRegion(regions, "panel-herramientas", Radii.menu)
            .glass(RoundedCornerShape(Radii.menu), elevation = Shadows.glassRaised)
            .padding(Spacing.m),
    ) {
        Text("Herramientas", style = MaterialTheme.typography.titleMedium, color = c.ink, modifier = Modifier.padding(start = Spacing.s, bottom = Spacing.s))
        for (row in SecondaryTool.entries.chunked(4)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                for (t in row) {
                    val on = t.isOn(tools, magOn)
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
            .glass(RoundedCornerShape(Radii.menu), elevation = Shadows.glassRaised)
            .padding(Spacing.l),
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

/** Menú ⋮ de la repisa (vidrio), con las acciones de página, cuaderno y ajustes. */
@Composable
fun EditorMoreMenu(
    expanded: Boolean,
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
    @Composable
    fun Divider() = Box(Modifier.padding(vertical = Spacing.xs).fillMaxWidth().height(Sizes.border).background(c.glassEdgeBottom))
    cl.catalina.cuaderno.ui.theme.GlassMenu(expanded = expanded, onDismissRequest = onDismiss) {
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Miniaturas de las páginas", act(onOpenPages), Sym.gridView)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Marcador…", act(onBookmark), Sym.bookmark)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Esquema del cuaderno", act(onOutline), Sym.toc)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Grabación de audio", act(onAudio), Sym.mic)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Extraer texto de la página", act(onOcrPage), Sym.documentScanner)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Stickers…", act(onStickers), Sym.emojiEmotions)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Nueva página desde plantilla…", act(onTemplates), Sym.noteAdd)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Guardar página como plantilla…", act(onSaveTemplate), Sym.widgets)
        Divider()
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Agregar página después", act(onAddPage), Sym.add)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Duplicar página", act(onDuplicatePage), Sym.fileCopy)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Eliminar página", act(onDeletePage), Sym.delete, enabled = pageCount > 1, danger = true)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Mostrar / ocultar todas las cintas", act(onToggleTapes), Sym.rectangle)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Borrar contenido de la página", act(onClearPage), Sym.inkEraser)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Pegar", act(onPaste), Sym.contentCopy, enabled = canPaste)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Pegar imagen del portapapeles", act(onPasteImage), Sym.image)
        if (onPaper != null) cl.catalina.cuaderno.ui.theme.GlassMenuItem("Tipo de hoja…", act(onPaper), Sym.texture)
        Divider()
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Exportar página a PNG", act(onExportPng), Sym.image)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Exportar a PDF…", act(onExportPdf), Sym.pictureAsPdf)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem(
            if (verticalPaging) "Pasar páginas hacia el lado" else "Pasar páginas hacia arriba", act(onToggleDirection), Sym.swipeVertical,
        )
        cl.catalina.cuaderno.ui.theme.GlassMenuItem(
            if (shelfLeft) "Repisa arriba" else "Repisa a la izquierda", act(onToggleShelfSide),
            if (shelfLeft) Sym.topPanelOpen else Sym.leftPanelOpen,
        )
        Divider()
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Ajustar página a la pantalla", act(onFitPage), Sym.pinchZoomOut)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Ajustes", act(onOpenSettings), Sym.tune)
        cl.catalina.cuaderno.ui.theme.GlassMenuItem("Diagnóstico del lápiz", act(onOpenDiagnostics), Sym.stylus)
    }
}
