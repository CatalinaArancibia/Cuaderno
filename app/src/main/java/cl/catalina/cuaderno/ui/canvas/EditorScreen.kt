package cl.catalina.cuaderno.ui.canvas

import cl.catalina.cuaderno.ui.theme.GlassDialog
import cl.catalina.cuaderno.ui.theme.DialogButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.geometry.Rect
import cl.catalina.cuaderno.ui.theme.glass
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import cl.catalina.cuaderno.ui.theme.GlassIconButton
import cl.catalina.cuaderno.ui.theme.Sym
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
    var panel by remember { mutableStateOf(ShelfPanel.NONE) }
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

    val glassRegions = remember { GlassRegions() }
    Box(Modifier.fillMaxSize()) {
      androidx.compose.runtime.CompositionLocalProvider(LocalGlassRegions provides glassRegions) {
        // El lienzo es una View nativa que vive DEBAJO de esta capa de Compose (ver MainActivity):
        // así recibe la entrada directamente de Android. Aquí solo se le pasan el estado y los callbacks.
        val view = LocalDrawingView.current
        // La mesa usa el mismo fondo que la biblioteca (puede haber cambiado desde la última vez).
        LaunchedEffect(view) { view.refreshDesk() }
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
            view.stickyShape = tools.stickyShape
            view.lowLatencyEnabled = tools.lowLatency
            view.stickyColor = tools.sticky.color
            view.stickySize = tools.sticky.width
            view.rulerVisible = rulerOn
            view.audioClock = if (showAudio) vm::audioClock else null
            // Con el audio abierto, tocar un trazo salta a ese momento; si no, la agenda navega.
            view.onPageTap = if (showAudio) { px, py -> vm.seekToStrokeAt(px, py) } else { px, py -> vm.agendaTap(px, py) }
            view.magnifierOn = magOn
            view.verticalPaging = nb.notebook?.pageDirection == "VERTICAL"
            // Antes de pasarle nada de la página nueva, el lienzo congela lo que se ve (fundido).
            view.beginPageChange(nb.pageId)
            view.beginPageChange(page.pageId)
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

        // ------------------------------------------------------------ tapa de entrada
        // Hasta que la primera página está completa, el lienzo queda tapado con el mismo fondo de
        // la biblioteca, y luego la tapa se funde: entrar se ve como una transición, sin pestañeo.
        var canvasReady by remember { mutableStateOf(false) }
        DisposableEffect(view) {
            view.onReadyToShow = { canvasReady = true }
            onDispose { view.onReadyToShow = null }
        }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(1500) // por si algo no llega: nunca queda tapado
            canvasReady = true
        }
        val coverAlpha by androidx.compose.animation.core.animateFloatAsState(
            if (canvasReady) 0f else 1f, androidx.compose.animation.core.tween(120, easing = cl.catalina.cuaderno.ui.theme.Motion.enter), label = "tapa",
        )
        if (coverAlpha > 0.01f) {
            cl.catalina.cuaderno.ui.library.LibraryBackdrop(
                Modifier.graphicsLayer { alpha = coverAlpha }.pointerInput(Unit) { detectTapGestures { } },
            )
        }

        // ------------------------------------------------------------ repisa de herramientas
        val shelfPrefs = remember { context.getSharedPreferences("interfaz", Context.MODE_PRIVATE) }
        var shelfLeft by remember { mutableStateOf(shelfPrefs.getBoolean("repisaIzquierda", false)) }
        // La regla no va en la repisa por defecto (se usa desde "Herramientas").
        var rulerOnShelf by remember { mutableStateOf(shelfPrefs.getBoolean("reglaEnRepisa", false)) }
        var recents by remember {
            mutableStateOf(
                shelfPrefs.getString("recientes", null)?.split(',')
                    ?.mapNotNull { n -> SecondaryTool.entries.firstOrNull { it.name == n } }
                    ?.takeIf { it.isNotEmpty() }
                    ?: listOf(SecondaryTool.LASSO, SecondaryTool.TEXT),
            )
        }
        val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 960
        val anchors = remember { androidx.compose.runtime.mutableStateMapOf<String, Rect>() }
        val onAnchor: (String, Rect) -> Unit = { k, r -> if (anchors[k] != r) anchors[k] = r }
        val shownRecents = if (compact) emptyList() else recents.take(2)
        fun togglePanel(p: ShelfPanel) { panel = if (panel == p) ShelfPanel.NONE else p }
        fun useSecondary(s: SecondaryTool) {
            when (s) {
                SecondaryTool.LASSO -> { panel = ShelfPanel.NONE; vm.selectLasso() }
                SecondaryTool.TEXT -> { panel = ShelfPanel.NONE; vm.selectText() }
                SecondaryTool.TAPE ->
                    if (tools.selection == ToolSelection.TAPE) togglePanel(ShelfPanel.OPTIONS) else { panel = ShelfPanel.NONE; vm.selectTape() }
                SecondaryTool.LASER -> { panel = ShelfPanel.NONE; vm.selectLaser() }
                // Al elegir el post-it se abre su panel (forma, color y tamaño) para empezar rápido.
                SecondaryTool.STICKY ->
                    if (tools.selection == ToolSelection.STICKY) togglePanel(ShelfPanel.OPTIONS)
                    else { vm.selectSticky(); panel = ShelfPanel.OPTIONS }
                SecondaryTool.SHAPES -> {
                    panel = ShelfPanel.NONE
                    val on = !tools.shapesEnabled
                    vm.setShapesEnabled(on)
                    vm.showMessage(if (on) "Figuras perfectas: dibuja y mantén el lápiz quieto 0,5 s" else "Figuras perfectas desactivadas")
                }
                SecondaryTool.LINE ->
                    if (tools.selection == ToolSelection.LINE) togglePanel(ShelfPanel.OPTIONS) else { panel = ShelfPanel.NONE; vm.selectLine() }
                SecondaryTool.SEARCH -> togglePanel(ShelfPanel.SEARCH)
                SecondaryTool.IMAGE -> {
                    panel = ShelfPanel.NONE
                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                SecondaryTool.BEAUTIFY -> { panel = ShelfPanel.NONE; vm.setBeautify(!tools.beautify) }
                SecondaryTool.MAGNIFIER -> { panel = ShelfPanel.NONE; magOn = !magOn }
                SecondaryTool.RULER -> { panel = ShelfPanel.NONE; rulerOn = !rulerOn }
            }
        }
        // Dónde se abre el panel de opciones: junto a la herramienta activa.
        val optionsAnchor = when (tools.selection) {
            ToolSelection.LINE -> if (SecondaryTool.LINE in shownRecents) "LINE" else "tools"
            ToolSelection.TAPE -> if (SecondaryTool.TAPE in shownRecents) "TAPE" else "tools"
            ToolSelection.STICKY -> if (SecondaryTool.STICKY in shownRecents) "STICKY" else "tools"
            ToolSelection.ERASER -> "ERASER"
            else -> tools.currentTool.name
        }

        // Espacio que la página deja a la repisa (y su fondo desenfocado, dibujado por el lienzo).
        val dens = androidx.compose.ui.platform.LocalDensity.current
        val safeTop = WindowInsets.safeDrawing.getTop(dens)
        val safeLeft = WindowInsets.safeDrawing.getLeft(dens, androidx.compose.ui.unit.LayoutDirection.Ltr)
        val chromeTop = with(dens) {
            if (barsHidden || shelfLeft) safeTop + 24.dp.toPx()
            else safeTop + (ShelfDims.margin * 2 + ShelfDims.thickness + 4.dp).toPx()
        }
        val chromeLeft = with(dens) { if (!barsHidden && shelfLeft) safeLeft + (ShelfDims.margin + ShelfDims.thickness).toPx() else 0f }
        SideEffect { view.setChromeInsets(chromeTop, chromeLeft) }
        LaunchedEffect(view, glassRegions) {
            androidx.compose.runtime.snapshotFlow { glassRegions.map.values.toList() }.collect { view.setGlassRegions(it) }
        }

        // Capa transparente que cierra el panel al tocar fuera de él.
        if (panel != ShelfPanel.NONE) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { panel = ShelfPanel.NONE } },
            )
        }

        FullScreenEffect(barsHidden)
        val shelfAlign = if (shelfLeft) Alignment.CenterStart else Alignment.TopCenter
        if (barsHidden) {
            HiddenShelfPill(
                vertical = shelfLeft,
                regions = glassRegions,
                onShow = { barsHidden = false },
                modifier = Modifier.align(shelfAlign).windowInsetsPadding(WindowInsets.safeDrawing),
            )
        } else {
            ToolShelf(
                tools = tools,
                vertical = shelfLeft,
                compact = compact,
                rulerOn = rulerOn,
                rulerOnShelf = rulerOnShelf,
                magOn = magOn,
                canUndo = page.canUndo,
                canRedo = page.canRedo,
                recents = shownRecents,
                toolsPanelOpen = panel == ShelfPanel.TOOLS,
                regions = glassRegions,
                onBack = close,
                onUndo = vm::undo,
                onRedo = vm::redo,
                onShelfTool = { t ->
                    when (t) {
                        ShelfTool.RULER -> rulerOn = !rulerOn
                        ShelfTool.ERASER ->
                            if (tools.eraserSelected) togglePanel(ShelfPanel.OPTIONS) else { if (panel != ShelfPanel.OPTIONS) panel = ShelfPanel.NONE; vm.selectEraser() }
                        else -> {
                            val ink = t.inkTool()!!
                            // Tocar la herramienta ya elegida abre/cierra su panel, como en GoodNotes.
                            if (tools.selection == ToolSelection.INK && tools.currentTool == ink) togglePanel(ShelfPanel.OPTIONS)
                            else { if (panel != ShelfPanel.OPTIONS) panel = ShelfPanel.NONE; vm.selectTool(ink) }
                        }
                    }
                },
                onSecondary = { useSecondary(it) },
                onToolsPanel = { togglePanel(ShelfPanel.TOOLS) },
                onFavorite = { if (selectedIds.isNotEmpty()) vm.recolorSelection(it) else vm.setColor(it) },
                onPinFavorite = vm::pinFavorite,
                onRainbow = { togglePanel(ShelfPanel.COLOR) },
                onHide = { panel = ShelfPanel.NONE; barsHidden = true },
                onAnchor = onAnchor,
                moreMenu = {
                    GlassIconButton(
                        Sym.moreVert, "Más opciones", { togglePanel(ShelfPanel.MORE) },
                        selected = panel == ShelfPanel.MORE,
                        modifier = Modifier.onGloballyPositioned { onAnchor("more", it.boundsInRoot()) },
                    )
                },
                modifier = Modifier
                    .align(shelfAlign)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(ShelfDims.margin)
                    .onGloballyPositioned { onAnchor("shelf", it.boundsInRoot()) },
            )
        }

        val shelfRect = anchors["shelf"]
        // Menú del lazo: después de la repisa (queda encima) y sin taparla: no sube más allá de
        // su borde inferior (o de su borde derecho, si la repisa está a la izquierda).
        val rect = selectionRect
        if (selectedIds.isNotEmpty() && rect != null && panel == ShelfPanel.NONE) {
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
                avoidTop = if (!barsHidden && !shelfLeft) shelfRect?.bottom ?: chromeTop else safeTop.toFloat(),
                avoidLeft = if (!barsHidden && shelfLeft) shelfRect?.right ?: chromeLeft else 0f,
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
        if (!barsHidden) when (panel) {
            ShelfPanel.TOOLS -> AnchoredPanel(anchors["tools"], shelfRect, shelfLeft, Modifier.fillMaxSize()) {
                SecondaryToolsPanel(
                    tools, magOn, glassRegions,
                    rulerOn = rulerOn,
                    rulerOnShelf = rulerOnShelf,
                    onRulerOnShelf = {
                        rulerOnShelf = it
                        shelfPrefs.edit().putBoolean("reglaEnRepisa", it).apply()
                    },
                ) { s ->
                    if (s !in recents.take(2)) {
                        recents = (listOf(s) + recents.filter { it != s }).take(2)
                        shelfPrefs.edit().putString("recientes", recents.joinToString(",") { it.name }).apply()
                    }
                    panel = ShelfPanel.NONE
                    useSecondary(s)
                }
            }
            ShelfPanel.MORE -> AnchoredPanel(anchors["more"], shelfRect, shelfLeft, Modifier.fillMaxSize()) {
                EditorMoreMenu(
                    regions = glassRegions,
                    onDismiss = { panel = ShelfPanel.NONE },
                    pageCount = nb.pageCount,
                    canPaste = clipboard.isNotEmpty(),
                    verticalPaging = nb.notebook?.pageDirection == "VERTICAL",
                    shelfLeft = shelfLeft,
                    onToggleShelfSide = {
                        panel = ShelfPanel.NONE
                        shelfLeft = !shelfLeft
                        shelfPrefs.edit().putBoolean("repisaIzquierda", shelfLeft).apply()
                    },
                    onOpenPages = { showPages = true },
                    onBookmark = { showBookmark = true },
                    onOutline = { showOutline = true },
                    onAudio = { showAudio = true },
                    onOcrPage = vm::ocrPage,
                    onStickers = { showStickers = true },
                    onTemplates = { showTemplates = true },
                    onSaveTemplate = { nameFor = "plantilla" },
                    onAddPage = vm::addPageAfterCurrent,
                    onDuplicatePage = vm::duplicateCurrentPage,
                    onDeletePage = { confirmDeletePage = true },
                    onToggleTapes = vm::toggleAllTapes,
                    onClearPage = { vm.clearPage() },
                    onPaste = vm::paste,
                    onPasteImage = {
                        val uri = clipboardImage(context)
                        if (uri == null) vm.showMessage("El portapapeles no tiene una imagen")
                        else view.visiblePageCenter().let { c -> vm.insertImage(uri, c[0], c[1]) }
                    },
                    // En una página de PDF el fondo es el PDF: no hay tipo de hoja que elegir.
                    onPaper = if (nb.pdf == null) ({ showPaper = true }) else null,
                    onExportPng = vm::exportPagePng,
                    onExportPdf = { showExportPdf = true },
                    onToggleDirection = { vm.setVerticalPaging(nb.notebook?.pageDirection != "VERTICAL") },
                    onFitPage = { view.resetZoom() },
                    onOpenSettings = { showSettings = true },
                    onOpenDiagnostics = onOpenDiagnostics,
                )
            }
            ShelfPanel.COLOR -> AnchoredPanel(anchors["colors"], shelfRect, shelfLeft, Modifier.fillMaxSize()) {
                CustomColorPanel(tools.activeStyle.color, glassRegions, onColor = vm::setColor)
            }
            ShelfPanel.SEARCH -> AnchoredPanel(anchors["SEARCH"] ?: anchors["tools"], shelfRect, shelfLeft, Modifier.fillMaxSize()) {
                NotebookSearchPanel(
                    search = vm::searchHere,
                    onOpen = { r, q -> panel = ShelfPanel.NONE; vm.openSearchResult(r.pageId, q) },
                    onClose = { panel = ShelfPanel.NONE },
                )
            }
            ShelfPanel.OPTIONS -> AnchoredPanel(anchors[optionsAnchor], shelfRect, shelfLeft, Modifier.fillMaxSize()) {
                when {
                    tools.selection == ToolSelection.LINE -> LineOptionsPanel(
                        tools = tools,
                        onWidthChange = vm::setWidth,
                        onColorChange = vm::setColor,
                        onPinFavorite = vm::pinFavorite,
                        onAddFavorite = vm::addFavorite,
                        onStyleChange = vm::setLineStyle,
                    )
                    tools.selection == ToolSelection.STICKY -> StickyOptionsPanel(
                        tools = tools,
                        onShape = vm::setStickyShape,
                        onSizeChange = vm::setWidth,
                        onColorChange = vm::setColor,
                        onPinFavorite = vm::pinFavorite,
                        onAddFavorite = vm::addFavorite,
                    )
                    tools.selection == ToolSelection.TAPE -> StyleOptionsPanel(
                        title = "Cinta adhesiva",
                        preview = { m -> TapePreview(tools.tape, m) },
                        style = tools.tape,
                        widthRange = ToolDefaults.tapeWidthRange,
                        palette = ToolDefaults.tapePalette,
                        favorites = tools.favorites,
                        onWidthChange = vm::setWidth,
                        onColorChange = vm::setColor,
                        onPinFavorite = vm::pinFavorite,
                        onAddFavorite = vm::addFavorite,
                    ) {
                        Text(
                            "Arrastra sobre lo que quieras tapar. Toca una tira (con el dedo o con esta herramienta) para verla u ocultarla.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cl.catalina.cuaderno.ui.theme.Cuaderno.colors.inkMuted,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    tools.eraserSelected -> EraserOptionsPanel(
                        tools = tools,
                        onModeChange = vm::setEraserMode,
                        onSizeChange = vm::setEraserSize,
                    )
                    tools.selection == ToolSelection.INK -> ToolOptionsPanel(
                        tools = tools,
                        onWidthChange = vm::setWidth,
                        onColorChange = vm::setColor,
                        onPinFavorite = vm::pinFavorite,
                        onNibAngleChange = vm::setNibAngle,
                        onOpacityChange = vm::setOpacity,
                        onAddFavorite = vm::addFavorite,
                        onBeautifyChange = vm::setBeautify,
                        onBeautifyFontChange = vm::setBeautifyFont,
                    )
                    else -> LaunchedEffect(Unit) { panel = ShelfPanel.NONE }
                }
            }
            ShelfPanel.NONE -> if (tools.selection == ToolSelection.SELECT && selectedIds.isEmpty() && clipboard.isNotEmpty()) {
                AnchoredPanel(anchors["LASSO"] ?: anchors["tools"], shelfRect, shelfLeft, Modifier.fillMaxSize()) {
                    PasteChip(onPaste = vm::paste)
                }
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
            GlassPanel(
                "lupa",
                Modifier
                    .align(Alignment.TopEnd)
                    .offset { androidx.compose.ui.unit.IntOffset(-(with(dens) { 16.dp.roundToPx() }), (mr.top - with(dens) { 56.dp.toPx() }).toInt()) },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DialogButton(onClick = { view.magnifierStep(-1) }) { Text("◀") }
                    DialogButton(onClick = { view.magnifierStep(1) }) { Text("▶") }
                    DialogButton(onClick = { view.magnifierNewLine() }) { Text("↵ Línea") }
                    DialogButton(onClick = { view.magnifierZoom(1f / 1.25f) }) { Text("−") }
                    DialogButton(onClick = { view.magnifierZoom(1.25f) }) { Text("+") }
                    DialogButton(onClick = { magOn = false }) { Text("Cerrar") }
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

        val writing by vm.writing.collectAsState()
        var dimNav by remember { mutableStateOf(false) }
        LaunchedEffect(writing) {
            if (writing) dimNav = true else { kotlinx.coroutines.delay(900); dimNav = false }
        }
        if (!barsHidden && !magOn) PageBar(
            pageIndex = nb.pageIndex,
            pageCount = nb.pageCount,
            dimmed = dimNav,
            onOpenPages = { showPages = true },
            // Las flechas dan vuelta la hoja con animación; si no se puede, cambian directo.
            onPrevious = { if (!view.turnPage(-1)) vm.previousPage() },
            onNext = { if (!view.turnPage(1)) vm.nextPage() },
            onAddPage = vm::addPageAfterCurrent,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(bottom = 12.dp),
        )
      }
    }

    if (showSettings) {
        SettingsDialog(
            tools = tools,
            onSmoothingChange = vm::setSmoothing,
            onAllowFingerChange = vm::setAllowFingerDrawing,
            onShapesChange = vm::setShapesEnabled,
            onFillChange = vm::setShapeFill,
            onFillAlphaChange = vm::setShapeFillAlpha,
            onTextFontChange = vm::setTextFont,
            onLowLatencyChange = vm::setLowLatency,
            onHoverBlocksChange = vm::setHoverBlocksFingers,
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
        GlassDialog(
            onDismissRequest = { confirmDeletePage = false },
            title = { Text("¿Eliminar esta página?") },
            text = { Text("Se eliminará la página ${nb.pageIndex + 1} con todo su contenido.") },
            confirmButton = {
                DialogButton(onClick = { vm.deleteCurrentPage(); confirmDeletePage = false }) { Text("Eliminar") }
            },
            dismissButton = { DialogButton(onClick = { confirmDeletePage = false }) { Text("Cancelar") } },
        )
    }
}

/** Píldora inferior: nombre del cuaderno, página actual y navegación. */
/**
 * Navegación de páginas: píldora de vidrio "‹ 1 / 2 ›" y "+". Tocar el número abre las miniaturas.
 * Mientras se escribe se atenúa al 40 % (y deja de registrar su zona de vidrio).
 */
@Composable
private fun PageBar(
    pageIndex: Int,
    pageCount: Int,
    dimmed: Boolean,
    onOpenPages: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onAddPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = cl.catalina.cuaderno.ui.theme.Cuaderno.colors
    val alpha by androidx.compose.animation.core.animateFloatAsState(
        if (dimmed) 0.4f else 1f, cl.catalina.cuaderno.ui.theme.Motion.long(), label = "atenuar",
    )
    val regions = LocalGlassRegions.current
    val shape = RoundedCornerShape(cl.catalina.cuaderno.ui.theme.Radii.bar)
    // Píldora de vidrio de 44 dp (como el diseño): íconos de 18 dp con zona táctil de 44 dp,
    // así el espacio visible entre ellos queda en ~16 dp sin agregar separación.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .graphicsLayer { this.alpha = alpha }
            .then(if (regions != null && !dimmed) Modifier.glassRegion(regions, "paginas", cl.catalina.cuaderno.ui.theme.Radii.bar) else Modifier)
            .glass(shape, elevation = cl.catalina.cuaderno.ui.theme.Shadows.bar)
            .height(cl.catalina.cuaderno.ui.theme.Sizes.touch)
            .padding(horizontal = cl.catalina.cuaderno.ui.theme.Spacing.xs),
    ) {
        PageBarButton(Sym.chevronLeft, "Página anterior", pageIndex > 0, onPrevious)
        Text(
            if (pageCount == 0) "…" else "${pageIndex + 1} / $pageCount",
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = c.ink,
            modifier = Modifier
                .clip(RoundedCornerShape(cl.catalina.cuaderno.ui.theme.Radii.small))
                .clickable(onClickLabel = "Ver miniaturas", onClick = onOpenPages)
                .padding(horizontal = cl.catalina.cuaderno.ui.theme.Spacing.xs, vertical = cl.catalina.cuaderno.ui.theme.Spacing.s),
        )
        PageBarButton(Sym.chevronRight, "Página siguiente", pageIndex < pageCount - 1, onNext)
        Box(Modifier.height(16.dp).width(cl.catalina.cuaderno.ui.theme.Sizes.border).background(cl.catalina.cuaderno.ui.theme.Palette.inkLine(0.15f)))
        PageBarButton(Sym.add, "Agregar página", true, onAddPage)
    }
}

@Composable
private fun PageBarButton(symbol: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    val c = cl.catalina.cuaderno.ui.theme.Cuaderno.colors
    Box(
        Modifier
            .size(cl.catalina.cuaderno.ui.theme.Sizes.touch)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        cl.catalina.cuaderno.ui.theme.SymbolIcon(symbol, label, size = cl.catalina.cuaderno.ui.theme.Sizes.iconSmall, tint = if (enabled) c.ink else c.inkFaint)
    }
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
