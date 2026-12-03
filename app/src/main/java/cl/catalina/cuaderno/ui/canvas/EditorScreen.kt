package cl.catalina.cuaderno.ui.canvas

import android.content.ClipboardManager
import android.content.Context
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas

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
    var showPages by remember { mutableStateOf(false) }
    // Fase 16: esquema y enlaces.
    var showOutline by remember { mutableStateOf(false) }
    var outlineEdit by remember { mutableStateOf<cl.catalina.cuaderno.data.db.OutlineEntity?>(null) }
    var outlineNew by remember { mutableStateOf<String?>(null) }
    var showLink by remember { mutableStateOf(false) }
    // Fase 17: stickers y plantillas.
    var showStickers by remember { mutableStateOf(false) }
    var showTemplates by remember { mutableStateOf(false) }
    var nameFor by remember { mutableStateOf<String?>(null) } // "sticker" o "plantilla"
    var importStickerUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val stickers by vm.stickers.collectAsState()
    val templates by vm.templates.collectAsState()
    val ocr by vm.ocr.collectAsState()
    // Fase 19: audio sincronizado.
    var showAudio by remember { mutableStateOf(false) }
    val audio by vm.audio.collectAsState()
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.startRecording() else vm.showMessage("Sin permiso de micrófono no se puede grabar")
    }
    val outline by vm.outline.collectAsState()
    val outlineDraft by vm.outlineDraft.collectAsState()
    /** Regla en pantalla (Fase 14): no se guarda, es una ayuda mientras escribes. */
    var rulerOn by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    /** Lupa / ventana de escritura ampliada (Fase 15). */
    var magOn by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var magRect by remember { mutableStateOf<RectF?>(null) }
    /** Barra oculta para escribir a pantalla completa (también se ocultan las barras del sistema). */
    var barsHidden by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showBookmark by remember { mutableStateOf(false) }
    var showExportPdf by remember { mutableStateOf(false) }
    val export by vm.export.collectAsState()
    val pageList by vm.pageList.collectAsState()
    /** Punto (en página) donde se tocó con la herramienta de texto: abre el diálogo de texto nuevo. */
    var newTextAt by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    val context = LocalContext.current

    Box(Modifier.fillMaxSize()) {
        // El lienzo es una View nativa que vive DEBAJO de esta capa de Compose (ver MainActivity):
        // así recibe la entrada directamente de Android. Aquí solo se le pasan el estado y los callbacks.
        val view = LocalDrawingView.current
        // Photo Picker de Android: elegir una imagen sin pedir permisos de almacenamiento.
        val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                val c = view.visiblePageCenter()
                vm.insertImage(uri, c[0], c[1])
            }
        }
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
            view.onTextPlace = { x, y -> newTextAt = x to y }
            view.onHighlightsDismissed = vm::dismissHighlights
            view.onElementChanged = { vm.replaceElements(listOf(it)) }
            view.onMagnifierRect = { magRect = it }
            view.onLinkTapped = { link ->
                val target = link.targetPageId
                val url = link.url
                if (target != null) {
                    if (vm.pageNumberOf(target) != null) vm.goToPageId(target) else vm.showMessage("La página enlazada ya no existe")
                } else if (url != null) {
                    runCatching {
                        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                    }.onFailure { vm.showMessage("No hay una app para abrir el enlace") }
                }
            }
            view.visibility = View.VISIBLE
            onDispose {
                view.visibility = View.INVISIBLE
                view.clearCallbacks()
            }
        }
        LaunchedEffect(notebookId) { view.resetZoom() }
        // Miniaturas de la página anterior y la siguiente, para verlas al deslizar.
        val app = LocalContext.current.applicationContext as cl.catalina.cuaderno.CuadernoApplication
        LaunchedEffect(pageList, nb.pageIndex, nb.notebook) {
            val notebook = nb.notebook ?: return@LaunchedEffect
            val prev = pageList.getOrNull(nb.pageIndex - 1)
            val next = pageList.getOrNull(nb.pageIndex + 1)
            view.setNeighbors(null, 0f, 0f, null, 0f, 0f)
            val nextBmp = next?.let { cl.catalina.cuaderno.ink.Thumbnails.load(app.repository, it, notebook, view.fitWidthPx(it.width, it.height)) }
            val prevBmp = prev?.let { cl.catalina.cuaderno.ink.Thumbnails.load(app.repository, it, notebook, view.fitWidthPx(it.width, it.height)) }
            view.setNeighbors(prevBmp, prev?.width ?: 0f, prev?.height ?: 0f, nextBmp, next?.width ?: 0f, next?.height ?: 0f)
        }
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
            view.shapeFillAlpha = if (tools.shapeFill) tools.shapeFillAlpha else null
            view.tapeColor = tools.tape.color
            view.tapeWidth = tools.tape.width
            view.rulerVisible = rulerOn
            view.audioClock = if (showAudio) vm::audioClock else null
            view.onPageTap = if (showAudio) { px, py -> vm.seekToStrokeAt(px, py) } else null
            view.magnifierOn = magOn
            view.verticalPaging = nb.notebook?.pageDirection == "VERTICAL"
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
                onOutline = if (selected.any { it is Stroke || it is cl.catalina.cuaderno.ink.model.TextElement }) vm::outlineFromSelection else null,
                onLink = { showLink = true },
                onSticker = { nameFor = "sticker" },
                onOcr = if (selected.any { it is cl.catalina.cuaderno.ink.model.ImageElement }) vm::ocrSelection else null,
                onFill = if (selected.any { it is cl.catalina.cuaderno.ink.model.ShapeElement && it.kind != cl.catalina.cuaderno.ink.model.ShapeKind.LINE && it.kind != cl.catalina.cuaderno.ink.model.ShapeKind.ARROW }) vm::toggleFillSelection else null,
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

        FullScreenEffect(barsHidden)
        if (barsHidden) {
            Surface(
                shape = CircleShape,
                tonalElevation = 3.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(top = 8.dp, end = 12.dp),
            ) {
                IconButton(onClick = { barsHidden = false }) {
                    Icon(androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown, "Mostrar la barra de herramientas")
                }
            }
        }
        if (!barsHidden) Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = 8.dp),
        ) {
            Toolbar(
                onHide = { showPanel = false; barsHidden = true },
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
                onTextClick = { showPanel = false; vm.selectText() },
                onTapeClick = {
                    if (tools.selection == ToolSelection.TAPE) showPanel = !showPanel else { showPanel = false; vm.selectTape() }
                },
                onLaserClick = { showPanel = false; vm.selectLaser() },
                rulerOn = rulerOn,
                onRulerClick = { rulerOn = !rulerOn },
                magOn = magOn,
                onMagClick = { magOn = !magOn },
                verticalPaging = nb.notebook?.pageDirection == "VERTICAL",
                onToggleDirection = { vm.setVerticalPaging(nb.notebook?.pageDirection != "VERTICAL") },
                onToggleTapes = vm::toggleAllTapes,
                onImageClick = {
                    showPanel = false
                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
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
                onOpenPages = { showPages = true },
                onBookmark = { showBookmark = true },
                onOutline = { showOutline = true },
                onStickers = { showStickers = true },
                onSaveTemplate = { nameFor = "plantilla" },
                onTemplates = { showTemplates = true },
                onOcrPage = vm::ocrPage,
                onAudio = { showAudio = true },
                onExportPng = vm::exportPagePng,
                onExportPdf = { showExportPdf = true },
                canPaste = clipboard.isNotEmpty(),
                onPaste = vm::paste,
                onPasteImage = {
                    val uri = clipboardImage(context)
                    if (uri == null) vm.showMessage("El portapapeles no tiene una imagen")
                    else view.visiblePageCenter().let { c -> vm.insertImage(uri, c[0], c[1]) }
                },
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
            } else if (showPanel && tools.selection == ToolSelection.TAPE) {
                Spacer(Modifier.height(8.dp))
                StyleOptionsPanel(
                    title = "Cinta adhesiva",
                    preview = { m -> TapePreview(tools.tape, m) },
                    style = tools.tape,
                    widthRange = ToolDefaults.tapeWidthRange,
                    palette = ToolDefaults.tapePalette,
                    favorites = tools.favorites,
                    onWidthChange = vm::setWidth,
                    onColorChange = vm::setColor,
                    onPinFavorite = vm::pinFavorite,
                ) {
                    Text(
                        "Arrastra sobre lo que quieras tapar. Toca una tira (con el dedo o con esta herramienta) para verla u ocultarla.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                }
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

        // Botones de la lupa, justo sobre la franja ampliada.
        val mr = magRect
        if (magOn && mr != null) {
            val dens = androidx.compose.ui.platform.LocalDensity.current
            Surface(
                shape = RoundedCornerShape(20.dp),
                tonalElevation = 3.dp,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { androidx.compose.ui.unit.IntOffset(-(with(dens) { 16.dp.roundToPx() }), (mr.top - with(dens) { 52.dp.toPx() }).toInt()) },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { view.magnifierStep(-1) }) { Text("◀") }
                    TextButton(onClick = { view.magnifierStep(1) }) { Text("▶") }
                    TextButton(onClick = { view.magnifierNewLine() }) { Text("↵ Línea") }
                    TextButton(onClick = { view.magnifierZoom(1f / 1.25f) }) { Text("−") }
                    TextButton(onClick = { view.magnifierZoom(1.25f) }) { Text("+") }
                    TextButton(onClick = { magOn = false }) { Text("Cerrar") }
                }
            }
        }

        if (showAudio || audio.recording) AudioPanel(
            state = audio,
            onRecord = {
                val has = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                if (has) vm.startRecording() else micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
            },
            onStop = vm::stopRecording,
            onPlay = { vm.playRecording(it) },
            onPause = vm::pauseAudio,
            onSeek = vm::seekAudio,
            onDelete = vm::deleteRecording,
            onClose = { vm.pauseAudio(); showAudio = false },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(start = 12.dp, end = 12.dp, bottom = if (barsHidden || magOn) 12.dp else 76.dp),
        )

        if (!barsHidden && !magOn) BookmarkTabs(
            pages = pageList,
            currentPageId = page.pageId,
            onGoTo = vm::goToPageId,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        )

        if (!barsHidden && !magOn) PageBar(
            title = nb.notebook?.name.orEmpty(),
            pageIndex = nb.pageIndex,
            pageCount = nb.pageCount,
            onOpenPages = { showPages = true },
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
            onFillChange = vm::setShapeFill,
            onFillAlphaChange = vm::setShapeFillAlpha,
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
    newTextAt?.let { (x, y) ->
        androidx.compose.runtime.key(x, y) {
            TextEditDialog(
                isNew = true,
                initialText = "",
                initialFont = tools.textFont,
                initialSize = NEW_TEXT_SIZE,
                initialColor = vm.newTextColor,
                onSave = { text, font, size, color -> vm.addText(x, y, text, font, size, color); newTextAt = null },
                onDismiss = { newTextAt = null },
            )
        }
    }
    if (showExportPdf) {
        ExportPdfDialog(
            pageCount = nb.pageCount,
            currentIndex = nb.pageIndex,
            onExport = { from, to -> vm.exportPdf(from, to); showExportPdf = false },
            onDismiss = { showExportPdf = false },
        )
    }
    ExportStatus(export, onDismiss = vm::dismissExport)
    if (showBookmark) {
        val cur = pageList.getOrNull(nb.pageIndex)
        BookmarkDialog(
            initialName = cur?.bookmarkName,
            initialColor = cur?.bookmarkColor,
            onSave = { name, color -> vm.setBookmark(name, color); showBookmark = false },
            onRemove = { vm.setBookmark("", 0); showBookmark = false },
            onDismiss = { showBookmark = false },
        )
    }
    if (showOutline) {
        BackHandler { showOutline = false }
        OutlinePanel(
            items = outline,
            pageNumberOf = vm::pageNumberOf,
            onGoTo = { vm.goToPageId(it); showOutline = false },
            onAdd = { outlineNew = "" },
            onEdit = { outlineEdit = it },
            onUpdate = vm::updateOutline,
            onDelete = vm::deleteOutline,
            onClose = { showOutline = false },
        )
    }
    val draft = outlineDraft
    if (outlineNew != null || draft != null) {
        OutlineTitleDialog(
            initialTitle = outlineNew ?: draft.orEmpty(),
            initialLevel = 1,
            initialPage = nb.pageIndex + 1,
            pageCount = nb.pageCount,
            editing = false,
            onSave = { t, l, p -> vm.addOutline(t, l, pageList.getOrNull(p - 1)?.id); outlineNew = null; vm.clearOutlineDraft() },
            onDismiss = { outlineNew = null; vm.clearOutlineDraft() },
        )
    }
    outlineEdit?.let { item ->
        OutlineTitleDialog(
            initialTitle = item.title,
            initialLevel = item.level,
            initialPage = vm.pageNumberOf(item.pageId) ?: 1,
            pageCount = nb.pageCount,
            editing = true,
            onSave = { t, l, p ->
                vm.updateOutline(item.copy(title = t, level = l, pageId = pageList.getOrNull(p - 1)?.id ?: item.pageId))
                outlineEdit = null
            },
            onDismiss = { outlineEdit = null },
        )
    }
    ocr?.let { state ->
        val drawingView = LocalDrawingView.current
        OcrDialog(
            state = state,
            onCopy = { t ->
                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("Texto extraído", t))
                vm.dismissOcr()
                vm.showMessage("Texto copiado")
            },
            onInsert = { t ->
                drawingView.visiblePageCenter().let { c ->
                    vm.addText(c[0] - 150f, c[1], t, cl.catalina.cuaderno.ink.FontCatalog.DEFAULT_KEY, 14f, tools.activeStyle.color)
                }
                vm.dismissOcr()
            },
            onDismiss = vm::dismissOcr,
        )
    }
    if (showStickers) {
        val drawingView = LocalDrawingView.current
        StickerLibraryDialog(
            stickers = stickers,
            thumbOf = vm::stickerThumb,
            onInsert = { id -> drawingView.visiblePageCenter().let { c -> vm.insertSticker(id, c[0], c[1]) }; showStickers = false },
            onFavorite = vm::setStickerFavorite,
            onDelete = vm::deleteSticker,
            onImport = { importStickerUri = it },
            onDismiss = { showStickers = false },
        )
    }
    importStickerUri?.let { uri ->
        NameDialog("Nombre del sticker", "Sticker", onSave = { vm.importSticker(uri, it); importStickerUri = null }, onDismiss = { importStickerUri = null })
    }
    when (nameFor) {
        "sticker" -> NameDialog("Guardar como sticker", "Sticker", onSave = { vm.saveSelectionAsSticker(it); nameFor = null }, onDismiss = { nameFor = null })
        "plantilla" -> NameDialog("Guardar página como plantilla", nb.notebook?.name?.let { "$it p${nb.pageIndex + 1}" } ?: "Plantilla",
            onSave = { vm.saveTemplate(it); nameFor = null }, onDismiss = { nameFor = null })
    }
    if (showTemplates) {
        TemplatePickerDialog(
            templates = templates,
            thumbOf = vm::templateThumb,
            onPick = { vm.addPageFromTemplate(it); showTemplates = false },
            onDelete = vm::deleteTemplate,
            onDismiss = { showTemplates = false },
        )
    }
    if (showLink) {
        LinkDialog(
            pageCount = nb.pageCount,
            currentPage = nb.pageIndex + 1,
            onCreate = { p, u -> vm.createLink(p, u); showLink = false },
            onDismiss = { showLink = false },
        )
    }
    if (showPages) {
        BackHandler { showPages = false }
        nb.notebook?.let { notebook ->
            PagesScreen(
                notebook = notebook,
                pages = pageList,
                currentIndex = nb.pageIndex,
                onGoTo = { vm.goToPageId(it); showPages = false },
                onMove = vm::movePages,
                onDuplicate = vm::duplicatePages,
                onDelete = vm::deletePages,
                onClose = { showPages = false },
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
    onOpenPages: () -> Unit,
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
            // Tocar el nombre o el número de página abre las miniaturas.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .pointerInput(Unit) { detectTapGestures { onOpenPages() } }
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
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
    onHide: () -> Unit,
    tools: ToolState,
    canUndo: Boolean,
    canRedo: Boolean,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToolClick: (InkTool) -> Unit,
    onLineClick: () -> Unit,
    onLassoClick: () -> Unit,
    onTextClick: () -> Unit,
    onTapeClick: () -> Unit,
    onLaserClick: () -> Unit,
    rulerOn: Boolean,
    onRulerClick: () -> Unit,
    magOn: Boolean,
    onMagClick: () -> Unit,
    verticalPaging: Boolean,
    onToggleDirection: () -> Unit,
    onToggleTapes: () -> Unit,
    onImageClick: () -> Unit,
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
    onOpenPages: () -> Unit,
    onBookmark: () -> Unit,
    onOutline: () -> Unit,
    onStickers: () -> Unit,
    onSaveTemplate: () -> Unit,
    onTemplates: () -> Unit,
    onOcrPage: () -> Unit,
    onAudio: () -> Unit,
    onExportPng: () -> Unit,
    onExportPdf: () -> Unit,
    canPaste: Boolean,
    onPaste: () -> Unit,
    onPasteImage: () -> Unit,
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
            IconButton(onClick = onHide) { Icon(Icons.Filled.KeyboardArrowUp, "Ocultar la barra (pantalla completa)") }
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
            IconButton(
                onClick = onTextClick,
                modifier = Modifier
                    .padding(horizontal = 1.dp)
                    .clip(CircleShape)
                    .background(
                        if (tools.selection == ToolSelection.TEXT) MaterialTheme.colorScheme.secondaryContainer
                        else Color.Transparent,
                    ),
            ) {
                Icon(ToolIcons.Text, contentDescription = "Texto con teclado")
            }
            ToggleIcon(tools.selection == ToolSelection.TAPE, onTapeClick) {
                Icon(ToolIcons.Tape, contentDescription = "Cinta adhesiva", tint = Color(tools.tape.color))
            }
            ToggleIcon(tools.selection == ToolSelection.LASER, onLaserClick) {
                Icon(ToolIcons.Laser, contentDescription = "Puntero láser", tint = Color(0xFFE53935))
            }
            ToggleIcon(rulerOn, onRulerClick) { Icon(ToolIcons.Ruler, contentDescription = "Regla") }
            ToggleIcon(magOn, onMagClick) { Icon(ToolIcons.Magnifier, contentDescription = "Lupa: escribir en grande") }
            IconButton(onClick = onImageClick, modifier = Modifier.padding(horizontal = 1.dp)) {
                Icon(ToolIcons.Image, contentDescription = "Insertar imagen")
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
                val range = when (tools.selection) {
                    ToolSelection.LINE -> ToolDefaults.lineWidthRange
                    ToolSelection.TAPE -> ToolDefaults.tapeWidthRange
                    else -> ToolDefaults.widthRange(tools.currentTool)
                }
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
                    DropdownMenuItem(text = { Text("Miniaturas de las páginas") }, onClick = { menuOpen = false; onOpenPages() })
                    DropdownMenuItem(text = { Text("Marcador…") }, onClick = { menuOpen = false; onBookmark() })
                    DropdownMenuItem(text = { Text("Esquema del cuaderno") }, onClick = { menuOpen = false; onOutline() })
                    DropdownMenuItem(text = { Text("Grabación de audio") }, onClick = { menuOpen = false; onAudio() })
                    DropdownMenuItem(text = { Text("Extraer texto de la página (PDF e imágenes)") }, onClick = { menuOpen = false; onOcrPage() })
                    DropdownMenuItem(text = { Text("Stickers…") }, onClick = { menuOpen = false; onStickers() })
                    DropdownMenuItem(text = { Text("Nueva página desde plantilla…") }, onClick = { menuOpen = false; onTemplates() })
                    DropdownMenuItem(text = { Text("Guardar página como plantilla…") }, onClick = { menuOpen = false; onSaveTemplate() })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("Agregar página después") }, onClick = { menuOpen = false; onAddPage() })
                    DropdownMenuItem(text = { Text("Duplicar página") }, onClick = { menuOpen = false; onDuplicatePage() })
                    DropdownMenuItem(
                        text = { Text("Eliminar página") },
                        enabled = pageCount > 1,
                        onClick = { menuOpen = false; onDeletePage() },
                    )
                    DropdownMenuItem(text = { Text("Mostrar / ocultar todas las cintas") }, onClick = { menuOpen = false; onToggleTapes() })
                    DropdownMenuItem(text = { Text("Borrar contenido de la página") }, onClick = { menuOpen = false; onClearPage() })
                    DropdownMenuItem(
                        text = { Text("Pegar") },
                        enabled = canPaste,
                        onClick = { menuOpen = false; onPaste() },
                    )
                    DropdownMenuItem(text = { Text("Pegar imagen del portapapeles") }, onClick = { menuOpen = false; onPasteImage() })
                    if (onPaper != null) {
                        DropdownMenuItem(text = { Text("Tipo de hoja…") }, onClick = { menuOpen = false; onPaper() })
                    }
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("Exportar página a PNG") }, onClick = { menuOpen = false; onExportPng() })
                    DropdownMenuItem(text = { Text("Exportar a PDF…") }, onClick = { menuOpen = false; onExportPdf() })
                    DropdownMenuItem(
                        text = { Text(if (verticalPaging) "Pasar páginas hacia el lado" else "Pasar páginas hacia arriba") },
                        onClick = { menuOpen = false; onToggleDirection() },
                    )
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

/** Tamaño de letra (pt) con que empieza un texto escrito con el teclado. */
private const val NEW_TEXT_SIZE = 18f

/**
 * Imagen del portapapeles del sistema (copiada desde otra app), o null si no hay.
 * Android muestra un aviso breve "Cuaderno pegó desde el portapapeles": es normal.
 */
private fun clipboardImage(context: Context): Uri? {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return null
    val clip = cm.primaryClip ?: return null
    for (i in 0 until clip.itemCount) {
        val uri = clip.getItemAt(i).uri ?: continue
        val type = clip.description.let { d -> (0 until d.mimeTypeCount).map { d.getMimeType(it) } }
            .firstOrNull { it.startsWith("image/") } ?: context.contentResolver.getType(uri)
        if (type?.startsWith("image/") == true) return uri
    }
    return null
}

/** Oculta (o vuelve a mostrar) las barras del sistema mientras la barra de herramientas está oculta. */
@Composable
private fun FullScreenEffect(hidden: Boolean) {
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(hidden) {
        val window = (view.context as? android.app.Activity)?.window
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        if (hidden) {
            controller?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
        onDispose { controller?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
    }
}

/** Botón de la barra que se ve "encendido" cuando su herramienta está elegida. */
@Composable
private fun ToggleIcon(on: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .padding(horizontal = 1.dp)
            .clip(CircleShape)
            .background(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent),
    ) { content() }
}

/** Vista previa de la cinta en el panel. */
@Composable
private fun TapePreview(style: ToolStyle, modifier: Modifier) {
    val paint = remember { android.graphics.Paint() }
    androidx.compose.foundation.Canvas(modifier) {
        val unit = 1.5f * density
        val w = size.width / unit
        val h = size.height / unit
        val t = cl.catalina.cuaderno.ink.model.TapeElement(14f, h / 2, w - 14f, h / 2, style.width, style.color)
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            nc.save()
            nc.scale(unit, unit)
            cl.catalina.cuaderno.ink.TapeRenderer.draw(nc, t, paint)
            nc.restore()
        }
    }
}
