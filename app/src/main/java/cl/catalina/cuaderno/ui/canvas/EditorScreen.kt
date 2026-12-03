package cl.catalina.cuaderno.ui.canvas

import android.graphics.RectF
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import android.view.View
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.viewmodel.compose.viewModel
import cl.catalina.cuaderno.ink.DrawingView
import cl.catalina.cuaderno.ink.ToolDefaults
import cl.catalina.cuaderno.ink.ToolSelection
import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.TextElement
import cl.catalina.cuaderno.recognition.TextConversion
import androidx.compose.ui.unit.sp

/** El lienzo nativo que crea MainActivity (uno solo para toda la app). */
val LocalDrawingView = staticCompositionLocalOf<DrawingView> { error("Falta el lienzo (lo provee MainActivity)") }

/** Pantalla del editor: la página, la barra de herramientas flotante y la barra de páginas. */
@Composable
fun EditorScreen(
    notebookId: Long,
    startPageId: Long?,
    highlightQuery: String,
    onStartConsumed: () -> Unit,
    onBack: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    vm: EditorViewModel = viewModel(),
) {
    LaunchedEffect(notebookId, startPageId) {
        vm.open(notebookId, startPageId, highlightQuery)
        // Se usa una sola vez: así, al rotar la pantalla no vuelve a saltar a esa página.
        if (startPageId != null) onStartConsumed()
    }
    val highlights by vm.highlights.collectAsState()
    val close = {
        vm.close()
        onBack()
    }
    BackHandler(onBack = close)

    val page by vm.page.collectAsState()
    val tools by vm.tools.collectAsState()
    val nb by vm.notebook.collectAsState()
    val selectedIds by vm.selection.collectAsState()
    val clipboard by vm.clipboard.collectAsState()
    var selectionRect by remember { mutableStateOf<RectF?>(null) }
    val recognition by vm.recognition.collectAsState()
    var editingTextId by remember { mutableStateOf<Long?>(null) }
    var showPanel by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var confirmDeletePage by remember { mutableStateOf(false) }
    var showPaper by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        // El lienzo es una View nativa que vive DEBAJO de esta capa de Compose (ver MainActivity):
        // así recibe la entrada directamente de Android. Aquí solo se le pasan el estado y los callbacks.
        val view = LocalDrawingView.current
        DisposableEffect(view) {
            view.onElementAdded = vm::addElement
            view.onElementsErased = vm::eraseElements
            view.onUndoGesture = vm::undo
            view.onRedoGesture = vm::redo
            view.onSwipePage = { if (it > 0) vm.nextPage() else vm.previousPage() }
            view.onSelectionChanged = vm::setSelection
            view.onSelectionTransformed = vm::replaceElements
            view.onSelectionRect = { selectionRect = it }
            view.onInkActiveChanged = vm::onInkActiveChanged
            view.onTextTapped = { editingTextId = it }
            view.onHighlightsDismissed = vm::dismissHighlights
            view.visibility = View.VISIBLE
            onDispose {
                view.visibility = View.INVISIBLE
                view.clearCallbacks()
            }
        }
        LaunchedEffect(notebookId) { view.resetZoom() }
        // Se ejecuta tras cada recomposición (como el "update" de AndroidView).
        SideEffect {
            view.selection = tools.selection
            view.currentStyle = tools.currentStrokeStyle
            view.smoothing = tools.smoothing
            view.eraserMode = tools.eraserMode
            view.eraserSizeDp = tools.eraserSizeDp
            view.lineColor = tools.line.color
            view.lineWidth = tools.line.width
            view.lineStyle = tools.lineStyle
            view.shapesEnabled = tools.shapesEnabled
            view.inputEnabled = page.loaded
            view.setPageSetup(nb.pageWidth, nb.pageHeight, nb.pdf)
            view.prefetchPdf(nb.nextPdf, nb.nextPageWidth, nb.nextPageHeight)
            view.setPaper(nb.paper)
            view.setElements(page.elements)
            view.setSelection(selectedIds)
            view.setHighlights(highlights)
            view.hasPrevPage = nb.pageIndex > 0
            view.hasNextPage = nb.pageIndex < nb.pageCount - 1
            view.setPageId(page.pageId)
        }

        val rect = selectionRect
        if (selectedIds.isNotEmpty() && rect != null && !showPanel) {
            val selected = page.elements.filter { it.id in selectedIds }
            val single = selected.singleOrNull() as? TextElement
            SelectionMenu(
                onConvert = if (selected.any { it is Stroke && TextConversion.convertible(it) }) vm::convertSelectionToText else null,
                onEditText = single?.let { t -> { editingTextId = t.id } },
                rect = rect,
                favorites = tools.favorites,
                canPaste = clipboard.isNotEmpty(),
                onColor = vm::recolorSelection,
                onCopy = vm::copySelection,
                onCut = vm::cutSelection,
                onPaste = vm::paste,
                onDuplicate = vm::duplicateSelection,
                onDelete = vm::deleteSelection,
            )
        }

        // Capa transparente que cierra el panel al tocar fuera de él.
        if (showPanel) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { showPanel = false } },
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = 8.dp),
        ) {
            Toolbar(
                tools = tools,
                canUndo = page.canUndo,
                canRedo = page.canRedo,
                onBack = close,
                onUndo = vm::undo,
                onRedo = vm::redo,
                onToolClick = { tool ->
                    // Tocar la herramienta ya elegida abre/cierra su panel, como en GoodNotes.
                    if (tools.selection == ToolSelection.INK && tool == tools.currentTool) showPanel = !showPanel
                    else vm.selectTool(tool)
                },
                onLineClick = {
                    if (tools.selection == ToolSelection.LINE) showPanel = !showPanel else vm.selectLine()
                },
                onLassoClick = { showPanel = false; vm.selectLasso() },
                onBeautifyClick = { vm.setBeautify(!tools.beautify) },
                onEraserClick = {
                    if (tools.eraserSelected) showPanel = !showPanel else vm.selectEraser()
                },
                onStyleClick = { showPanel = !showPanel },
                onFavoriteClick = { if (selectedIds.isNotEmpty()) vm.recolorSelection(it) else vm.setColor(it) },
                onFavoriteLongClick = { vm.pinFavorite(it) },
                pageCount = nb.pageCount,
                onAddPage = vm::addPageAfterCurrent,
                onDuplicatePage = vm::duplicateCurrentPage,
                onDeletePage = { confirmDeletePage = true },
                onClearPage = { vm.clearPage() },
                canPaste = clipboard.isNotEmpty(),
                onPaste = vm::paste,
                // En una página de PDF el fondo es el PDF: no hay tipo de hoja que elegir.
                onPaper = if (nb.pdf == null) ({ showPaper = true }) else null,
                onFitPage = { view.resetZoom() },
                onOpenSettings = { showSettings = true },
                onOpenDiagnostics = onOpenDiagnostics,
            )
            if (showPanel && tools.selection == ToolSelection.LINE) {
                Spacer(Modifier.height(8.dp))
                LineOptionsPanel(
                    tools = tools,
                    onWidthChange = vm::setWidth,
                    onColorChange = vm::setColor,
                    onPinFavorite = vm::pinFavorite,
                    onStyleChange = vm::setLineStyle,
                )
            } else if (showPanel && tools.eraserSelected) {
                Spacer(Modifier.height(8.dp))
                EraserOptionsPanel(
                    tools = tools,
                    onModeChange = vm::setEraserMode,
                    onSizeChange = vm::setEraserSize,
                )
            } else if (tools.selection == ToolSelection.SELECT) {
                if (selectedIds.isEmpty() && clipboard.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    PasteChip(onPaste = vm::paste)
                }
            } else if (showPanel) {
                Spacer(Modifier.height(8.dp))
                ToolOptionsPanel(
                    tools = tools,
                    onWidthChange = vm::setWidth,
                    onColorChange = vm::setColor,
                    onPinFavorite = vm::pinFavorite,
                    onNibAngleChange = vm::setNibAngle,
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(bottom = 76.dp),
        ) {
            if (recognition.busy) BusyPill("Reconociendo escritura…")
            recognition.message?.let { MessagePill(it, onTimeout = vm::clearMessage) }
        }

        PageBar(
            title = nb.notebook?.name.orEmpty(),
            pageIndex = nb.pageIndex,
            pageCount = nb.pageCount,
            onPrevious = vm::previousPage,
            onNext = vm::nextPage,
            onAddPage = vm::addPageAfterCurrent,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(bottom = 12.dp),
        )
    }

    if (showSettings) {
        SettingsDialog(
            tools = tools,
            onSmoothingChange = vm::setSmoothing,
            onAllowFingerChange = vm::setAllowFingerDrawing,
            onShapesChange = vm::setShapesEnabled,
            onDismiss = { showSettings = false },
        )
    }
    if (recognition.askDownload) {
        ModelDownloadDialog(
            downloading = recognition.downloading,
            error = recognition.downloadError,
            onDownload = vm::downloadModel,
            onDismiss = vm::dismissDownload,
        )
    }
    recognition.proposal?.let { p ->
        androidx.compose.runtime.key(p) {
            ConvertTextDialog(
                alternatives = p.alternatives,
                initialFont = tools.textFont,
                onConfirm = vm::confirmConversion,
                onDismiss = vm::cancelConversion,
            )
        }
    }
    editingTextId?.let { id ->
        val t = page.elements.firstOrNull { it.id == id } as? TextElement
        if (t == null) editingTextId = null
        else androidx.compose.runtime.key(id) {
            TextEditDialog(
                initialText = t.text,
                initialFont = t.font,
                initialSize = t.size,
                initialColor = t.color,
                onSave = { text, font, size, color -> vm.updateText(id, text, font, size, color); editingTextId = null },
                onDismiss = { editingTextId = null },
            )
        }
    }
    if (showPaper) {
        PaperDialog(
            current = nb.paper,
            onApplyToPage = { vm.setPagePaper(it); showPaper = false },
            onApplyToNotebook = { vm.setNotebookPaper(it); showPaper = false },
            onDismiss = { showPaper = false },
        )
    }
    if (confirmDeletePage) {
        AlertDialog(
            onDismissRequest = { confirmDeletePage = false },
            title = { Text("¿Eliminar esta página?") },
            text = { Text("Se eliminará la página ${nb.pageIndex + 1} con todo su contenido.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteCurrentPage(); confirmDeletePage = false }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { confirmDeletePage = false }) { Text("Cancelar") } },
        )
    }
}

/** Píldora inferior: nombre del cuaderno, página actual y navegación. */
@Composable
private fun PageBar(
    title: String,
    pageIndex: Int,
    pageCount: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onAddPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 3.dp,
        shadowElevation = 4.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            IconButton(onClick = onPrevious, enabled = pageIndex > 0) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Página anterior")
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 4.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 220.dp),
                )
                Text(
                    if (pageCount == 0) "…" else "${pageIndex + 1} / $pageCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onNext, enabled = pageIndex < pageCount - 1) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Página siguiente")
            }
            VerticalDivider(Modifier.height(24.dp))
            IconButton(onClick = onAddPage) { Icon(Icons.Filled.Add, "Agregar página") }
        }
    }
}

@Composable
private fun Toolbar(
    tools: ToolState,
    canUndo: Boolean,
    canRedo: Boolean,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToolClick: (InkTool) -> Unit,
    onLineClick: () -> Unit,
    onLassoClick: () -> Unit,
    onBeautifyClick: () -> Unit,
    onEraserClick: () -> Unit,
    onStyleClick: () -> Unit,
    onFavoriteClick: (Int) -> Unit,
    onFavoriteLongClick: (Int) -> Unit,
    pageCount: Int,
    onAddPage: () -> Unit,
    onDuplicatePage: () -> Unit,
    onDeletePage: () -> Unit,
    onClearPage: () -> Unit,
    canPaste: Boolean,
    onPaste: () -> Unit,
    onPaper: (() -> Unit)?,
    onFitPage: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDiagnostics: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(28.dp),
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .horizontalScroll(rememberScrollState()) // por si la pantalla es angosta
                .padding(horizontal = 6.dp, vertical = 2.dp)
                .height(52.dp),
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver a la biblioteca") }
            ToolbarDivider()
            IconButton(onClick = onUndo, enabled = canUndo) { Icon(ToolIcons.Undo, "Deshacer") }
            IconButton(onClick = onRedo, enabled = canRedo) { Icon(ToolIcons.Redo, "Rehacer") }
            ToolbarDivider()

            for (tool in InkTool.entries) {
                val selected = tools.selection == ToolSelection.INK && tool == tools.currentTool
                IconButton(
                    onClick = { onToolClick(tool) },
                    modifier = Modifier
                        .padding(horizontal = 1.dp)
                        .clip(CircleShape)
                        .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent),
                ) {
                    Icon(
                        ToolIcons.forTool(tool),
                        contentDescription = ToolDefaults.displayName(tool),
                        tint = Color(tools.styleOf(tool).color),
                    )
                }
            }
            IconButton(
                onClick = onLineClick,
                modifier = Modifier
                    .padding(horizontal = 1.dp)
                    .clip(CircleShape)
                    .background(
                        if (tools.selection == ToolSelection.LINE) MaterialTheme.colorScheme.secondaryContainer
                        else Color.Transparent,
                    ),
            ) {
                Icon(ToolIcons.Line, contentDescription = "Línea divisoria", tint = Color(tools.line.color))
            }
            IconButton(
                onClick = onLassoClick,
                modifier = Modifier
                    .padding(horizontal = 1.dp)
                    .clip(CircleShape)
                    .background(
                        if (tools.selection == ToolSelection.SELECT) MaterialTheme.colorScheme.secondaryContainer
                        else Color.Transparent,
                    ),
            ) {
                Icon(ToolIcons.Lasso, contentDescription = "Lazo de selección")
            }
            // "Embellecer al escribir": convierte la escritura en texto al dejar de escribir 1,5 s.
            IconButton(
                onClick = onBeautifyClick,
                modifier = Modifier
                    .padding(horizontal = 1.dp)
                    .clip(CircleShape)
                    .background(if (tools.beautify) MaterialTheme.colorScheme.tertiaryContainer else Color.Transparent),
            ) {
                Text(
                    "Aa",
                    fontFamily = fontFamilyOf(tools.textFont),
                    fontSize = 20.sp,
                    color = if (tools.beautify) MaterialTheme.colorScheme.onTertiaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onEraserClick,
                modifier = Modifier
                    .padding(horizontal = 1.dp)
                    .clip(CircleShape)
                    .background(
                        if (tools.eraserSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    ),
            ) {
                Icon(ToolIcons.Eraser, contentDescription = "Borrador")
            }
            ToolbarDivider()

            // Color y grosor actuales: abre el panel.
            val current = tools.activeStyle
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .pointerInput(Unit) { detectTapGestures { onStyleClick() } },
                contentAlignment = Alignment.Center,
            ) {
                val range = if (tools.selection == ToolSelection.LINE) ToolDefaults.lineWidthRange
                else ToolDefaults.widthRange(tools.currentTool)
                val frac = (current.width - range.start) / (range.endInclusive - range.start)
                Box(
                    Modifier
                        .size((10 + 20 * frac).dp)
                        .clip(CircleShape)
                        .background(Color(current.color)),
                )
            }
            Spacer(Modifier.width(4.dp))
            for ((slot, c) in tools.favorites.withIndex()) {
                Box(Modifier.padding(horizontal = 3.dp)) {
                    ColorSwatch(
                        color = c,
                        selected = c == current.color,
                        onClick = { onFavoriteClick(c) },
                        onLongClick = { onFavoriteLongClick(slot) },
                        size = 28.dp,
                    )
                }
            }
            ToolbarDivider()

            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "Más opciones") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Agregar página después") }, onClick = { menuOpen = false; onAddPage() })
                    DropdownMenuItem(text = { Text("Duplicar página") }, onClick = { menuOpen = false; onDuplicatePage() })
                    DropdownMenuItem(
                        text = { Text("Eliminar página") },
                        enabled = pageCount > 1,
                        onClick = { menuOpen = false; onDeletePage() },
                    )
                    DropdownMenuItem(text = { Text("Borrar contenido de la página") }, onClick = { menuOpen = false; onClearPage() })
                    DropdownMenuItem(
                        text = { Text("Pegar") },
                        enabled = canPaste,
                        onClick = { menuOpen = false; onPaste() },
                    )
                    if (onPaper != null) {
                        DropdownMenuItem(text = { Text("Tipo de hoja…") }, onClick = { menuOpen = false; onPaper() })
                    }
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("Ajustar página a la pantalla") }, onClick = { menuOpen = false; onFitPage() })
                    DropdownMenuItem(text = { Text("Ajustes") }, onClick = { menuOpen = false; onOpenSettings() })
                    DropdownMenuItem(
                        text = { Text("Diagnóstico del lápiz") },
                        onClick = { menuOpen = false; onOpenDiagnostics() },
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolbarDivider() {
    VerticalDivider(Modifier.height(28.dp).padding(horizontal = 4.dp))
}
