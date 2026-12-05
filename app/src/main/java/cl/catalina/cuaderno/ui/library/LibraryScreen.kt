package cl.catalina.cuaderno.ui.library

import androidx.compose.foundation.background
import androidx.compose.ui.graphics.asImageBitmap
import androidx.activity.result.PickVisualMediaRequest
import cl.catalina.cuaderno.ui.theme.GlassDialog
import cl.catalina.cuaderno.ui.theme.DialogButton
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.offset
import cl.catalina.cuaderno.ui.theme.GlassFab
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.viewmodel.compose.viewModel
import cl.catalina.cuaderno.data.db.CategoryEntity
import cl.catalina.cuaderno.data.db.NotebookEntity
import cl.catalina.cuaderno.ui.theme.CountBadge
import cl.catalina.cuaderno.ui.theme.Cuaderno
import cl.catalina.cuaderno.ui.theme.GlassIconButton
import cl.catalina.cuaderno.ui.theme.GlassMenu
import cl.catalina.cuaderno.ui.theme.GlassMenuItem
import cl.catalina.cuaderno.ui.theme.GlassPillButton
import cl.catalina.cuaderno.ui.theme.Motion
import cl.catalina.cuaderno.ui.theme.Radii
import cl.catalina.cuaderno.ui.theme.Shadows
import cl.catalina.cuaderno.ui.theme.Sizes
import cl.catalina.cuaderno.ui.theme.Spacing
import cl.catalina.cuaderno.ui.theme.Sym
import cl.catalina.cuaderno.ui.theme.SymbolIcon
import cl.catalina.cuaderno.ui.theme.TitleSerif
import cl.catalina.cuaderno.ui.theme.glass
import cl.catalina.cuaderno.ui.theme.paperBackground
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Diálogos posibles de la biblioteca (solo uno abierto a la vez). */
private sealed interface LibraryDialog {
    data object NewCategory : LibraryDialog
    data class NewSubfolder(val parent: CategoryEntity) : LibraryDialog
    data class RenameCategory(val category: CategoryEntity) : LibraryDialog
    data class DeleteCategory(val category: CategoryEntity, val count: Int, val children: Int = 0) : LibraryDialog
    data class NewNotebook(val categoryId: Long?) : LibraryDialog
    data class RenameNotebook(val notebook: NotebookEntity) : LibraryDialog
    data class ChangeCover(val notebook: NotebookEntity) : LibraryDialog
    data class MoveNotebook(val notebook: NotebookEntity) : LibraryDialog
    data class DeleteNotebook(val notebook: NotebookEntity) : LibraryDialog
}

/**
 * Medidas del encabezado (para fijar el buscador arriba al desplazar): pt-gutter-lg (24) + fila
 * del título (44), y el hueco del buscador (44 de alto + 8 extra para llegar a 24 antes de la
 * primera categoría, porque la grilla separa sus filas 16 dp).
 */
private val HeaderTop = Spacing.l
private val TitleHeight = 44.dp
private val SearchSpace = Sizes.searchHeight + Spacing.s
/** Encabezado de categoría: margen superior + fila táctil. */
private val CategoryHeaderHeight = Spacing.s + Sizes.touch
/** Bajo cada tapa: separación, título de 2 líneas (title-md 22), fecha (label-md 16) y margen inferior. */
private val CardTextHeight = Spacing.s + 44.dp + 16.dp + Spacing.s

/**
 * Biblioteca: título grande en serif, buscador de vidrio que queda fijo arriba al desplazar,
 * cuadernos en grilla agrupados en categorías plegables y botón flotante "Nuevo cuaderno".
 * El contenido que pasa por detrás del buscador y del botón se desenfoca (Haze, Android 12+).
 */
@Composable
fun LibraryScreen(
    onOpenNotebook: (Long) -> Unit,
    onPrefetchNotebook: (Long) -> Unit = {},
    onOpenSearchResult: (notebookId: Long, pageId: Long, query: String) -> Unit,
    onOpenDiagnostics: () -> Unit,
    vm: LibraryViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()
    val content by vm.content.collectAsState()
    val pdfImport by vm.pdfImport.collectAsState()
    val backup by vm.backup.collectAsState()
    val background by vm.background.collectAsState()
    val backgroundVersion by vm.backgroundVersion.collectAsState()
    val dots = background == LibraryBackground.DOTS
    // La mesa del editor usa este mismo fondo: se prepara ya, para que al entrar esté lista.
    val canvasView = cl.catalina.cuaderno.ui.canvas.LocalDrawingView.current
    androidx.compose.runtime.LaunchedEffect(background, backgroundVersion) { canvasView.refreshDesk() }
    // Photo Picker del sistema para el fondo: no pide permisos.
    val backgroundPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.importBackground(uri)
    }
    var confirmRestore by remember { mutableStateOf(false) }
    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.prepareRestore(uri)
    }
    // Selector de documentos del sistema: no necesita permisos de almacenamiento.
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importPdf(uri, onOpenNotebook)
    }
    var dialog by remember { mutableStateOf<LibraryDialog?>(null) }
    val searching = state.query.isNotBlank()
    val c = Cuaderno.colors

    val haze = remember { HazeState() }
    val grid = rememberLazyGridState()
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val density = LocalDensity.current
    val topInset = insets.calculateTopPadding()
    // El buscador va bajo el título y, al desplazar, se queda fijo arriba.
    val searchY by remember(topInset) {
        derivedStateOf {
            with(density) {
                val pinned = (topInset + Spacing.s).toPx()
                if (grid.firstVisibleItemIndex > 0) pinned
                else maxOf(pinned, (topInset + HeaderTop + TitleHeight + Spacing.m).toPx() - grid.firstVisibleItemScrollOffset)
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().paperBackground(dots)) {
        val wide = maxWidth > 700.dp
        // Márgenes de 32 dp (px-gutter-xl); 6 columnas en horizontal (la 6.ª queda libre, ver más abajo) y 4 en vertical.
        val side = Spacing.xl
        val landscape = maxWidth > maxHeight
        val columns = if (landscape) 6 else 4
        // En horizontal, la tapa se achica lo justo para que se vean 2 filas completas (12
        // cuadernos con título y fecha) bajo el encabezado, hasta el borde mismo de la pantalla
        // (la fecha de la 2.ª fila puede quedar bajo la barra de gestos). "Nuevo cuaderno" puede
        // tapar el título de la última tapa: Catalina prefirió tapas más grandes (2026-12-05).
        val coverMaxWidth = if (landscape) {
            val chrome = topInset + HeaderTop + TitleHeight + SearchSpace + CategoryHeaderHeight + Spacing.m * 3
            val row = (maxHeight - chrome - Spacing.m) / 2
            ((row - CardTextHeight) * (210f / 297f)).coerceAtLeast(96.dp)
        } else androidx.compose.ui.unit.Dp.Infinity
        // Fuente del desenfoque: la imagen de fondo y la grilla (lo que pasa detrás del vidrio).
        Box(Modifier.fillMaxSize().haze(haze)) {
        if (background == LibraryBackground.IMAGE) LibraryBackgroundImage(vm.backgroundImage, backgroundVersion)
        if (state.loaded && state.groups.isEmpty() && !(searching && (content.results.isNotEmpty() || content.searching))) {
            Box(Modifier.fillMaxSize().padding(horizontal = side), contentAlignment = Alignment.Center) {
                Text(
                    if (searching) "No se encontró \"${state.query.trim()}\" en tus cuadernos ni en tus notas."
                    else "Crea una categoría o un cuaderno para empezar.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = c.inkMuted,
                    textAlign = TextAlign.Center,
                )
            }
        }

        LazyVerticalGrid(
            state = grid,
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(start = side, end = side, top = topInset + HeaderTop, bottom = insets.calculateBottomPadding() + 120.dp),
            // gap-gutter-lg entre tarjetas; entre filas 16 + 8 de margen inferior de cada tarjeta = 24.
            horizontalArrangement = Arrangement.spacedBy(Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
                // Título serif a la izquierda; píldoras de vidrio y "más" a la derecha.
                Row(Modifier.fillMaxWidth().height(TitleHeight), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Mis cuadernos",
                        style = if (wide) TitleSerif else cl.catalina.cuaderno.ui.theme.TypeScale.displayLgMobile,
                        color = c.ink,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        if (wide) {
                            GlassPillButton("Importar PDF", { pdfPicker.launch(arrayOf("application/pdf")) }, symbol = Sym.pictureAsPdf)
                            GlassPillButton("Nueva categoría", { dialog = LibraryDialog.NewCategory }, symbol = Sym.createNewFolder)
                        } else {
                            GlassIconButton(Sym.pictureAsPdf, "Importar PDF", { pdfPicker.launch(arrayOf("application/pdf")) }, iconSize = Sizes.iconSmall)
                            GlassIconButton(Sym.createNewFolder, "Nueva categoría", { dialog = LibraryDialog.NewCategory }, iconSize = Sizes.iconSmall)
                        }
                        Box {
                            var topMenu by remember { mutableStateOf(false) }
                            GlassIconButton(Sym.moreHoriz, "Más opciones", { topMenu = true })
                            GlassMenu(expanded = topMenu, onDismissRequest = { topMenu = false }) {
                                GlassMenuItem("Crear copia de seguridad", { topMenu = false; vm.createBackup() }, Sym.backup)
                                GlassMenuItem("Restaurar copia de seguridad…", { topMenu = false; confirmRestore = true }, Sym.restore)
                                val ctx = androidx.compose.ui.platform.LocalContext.current
                                var autoBackup by remember { mutableStateOf(cl.catalina.cuaderno.export.BackupManager.isAutoEnabled(ctx)) }
                                GlassMenuItem(
                                    if (autoBackup) "Respaldo automático: activado" else "Respaldo automático: desactivado",
                                    {
                                        autoBackup = !autoBackup
                                        cl.catalina.cuaderno.export.BackupManager.setAutoEnabled(ctx, autoBackup)
                                    },
                                    Sym.backup,
                                )
                                for (b in LibraryBackground.entries) {
                                    if (b == background || b == LibraryBackground.IMAGE) continue
                                    GlassMenuItem(b.label, { topMenu = false; vm.setBackground(b) }, Sym.texture)
                                }
                                GlassMenuItem(
                                    if (background == LibraryBackground.IMAGE) "Cambiar imagen de fondo…" else "Fondo con imagen…",
                                    { topMenu = false; backgroundPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                    Sym.image,
                                )
                                GlassMenuItem("Diagnóstico del lápiz", { topMenu = false; onOpenDiagnostics() }, Sym.stylus)
                            }
                        }
                    }
                }
            }
            // Hueco donde se dibuja el buscador (que flota encima y se fija arriba al desplazar).
            item(key = "search-space", span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(SearchSpace)) }
            if (searching) contentResults(content, state.query, onOpenSearchResult, vm::downloadModel)
            for (group in state.groups) {
                if (!group.visible) continue
                val cat = group.category
                val expanded = searching || cat == null || !cat.collapsed
                item(key = "cat-${cat?.id ?: "none"}", span = { GridItemSpan(maxLineSpan) }) {
                    CategoryHeader(
                        group = group,
                        expanded = expanded,
                        canMoveUp = group.canMoveUp,
                        canMoveDown = group.canMoveDown,
                        onNewSubfolder = { cat?.let { dialog = LibraryDialog.NewSubfolder(it) } },
                        onToggle = { if (cat != null && !searching) vm.toggleCollapsed(cat) },
                        onNewNotebook = { dialog = LibraryDialog.NewNotebook(cat?.id) },
                        onRename = { cat?.let { dialog = LibraryDialog.RenameCategory(it) } },
                        onMove = { delta -> cat?.let { vm.moveCategory(it.id, delta) } },
                        onDelete = { cat?.let { dialog = LibraryDialog.DeleteCategory(it, group.notebooks.size, group.childCount) } },
                        modifier = Modifier.animateItem(),
                    )
                }
                if (expanded) {
                    if (group.notebooks.isEmpty()) {
                        item(key = "empty-${cat?.id}", span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                "Sin cuadernos todavía",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.inkFaint,
                                modifier = Modifier.animateItem().padding(start = (group.depth * 24).dp + Spacing.xxl),
                            )
                        }
                    }
                    group.notebooks.forEachIndexed { index, nb ->
                      item(key = "nb-${nb.id}") {
                        NotebookCard(
                            notebook = nb,
                            onOpen = { onOpenNotebook(nb.id) },
                            onPress = { onPrefetchNotebook(nb.id) },
                            onRename = { dialog = LibraryDialog.RenameNotebook(nb) },
                            onCover = { dialog = LibraryDialog.ChangeCover(nb) },
                            onMove = { dialog = LibraryDialog.MoveNotebook(nb) },
                            onDuplicate = { vm.duplicateNotebook(nb.id) },
                            onDelete = { dialog = LibraryDialog.DeleteNotebook(nb) },
                            coverMaxWidth = coverMaxWidth,
                            modifier = Modifier.animateItem(),
                        )
                      }
                      // En horizontal: 5 por fila con el tamaño y la separación de 6 columnas; la
                      // última columna queda libre (ahí cabe el botón "Nuevo cuaderno").
                      if (landscape && index % 5 == 4) item(key = "hueco-${nb.id}") { Spacer(Modifier) }
                    }
                }
            }
        }

        } // fin de la fuente del desenfoque

        // Buscador (.glass-bar, 44 dp, máx. 672 dp): desenfoca la grilla que pasa por detrás.
        SearchPill(
            query = state.query,
            onQueryChange = vm::setQuery,
            haze = haze,
            modifier = Modifier
                .offset { IntOffset(0, searchY.toInt()) }
                .padding(horizontal = side)
                .widthIn(max = Sizes.searchMaxWidth)
                .fillMaxWidth(),
        )

        // "Nuevo cuaderno": .glass-fab abajo a la derecha (bottom-gutter-lg, right-gutter-xl).
        GlassFab(
            text = "Nuevo cuaderno",
            symbol = Sym.add,
            onClick = { dialog = LibraryDialog.NewNotebook(state.categories.firstOrNull()?.id) },
            haze = haze,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = side, bottom = insets.calculateBottomPadding() + Spacing.l),
        )
    }

    if (confirmRestore) {
        ConfirmDialog(
            title = "¿Restaurar una copia de seguridad?",
            message = "Se REEMPLAZARÁ todo lo que hay ahora en la app (cuadernos, páginas, imágenes y PDFs) " +
                "por el contenido de la copia. Si quieres conservar lo actual, crea antes una copia de seguridad.\n\n" +
                "Los respaldos automáticos están en Descargas/Cuaderno/Respaldos automáticos.",
            confirmLabel = "Elegir archivo",
            onConfirm = { confirmRestore = false; restorePicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
            onDismiss = { confirmRestore = false },
        )
    }
    backup.running?.let { label ->
        GlassDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text(label) },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
        )
    }
    if (backup.result != null || backup.error != null) {
        GlassDialog(
            onDismissRequest = vm::dismissBackup,
            confirmButton = { DialogButton(onClick = vm::dismissBackup) { Text("Aceptar") } },
            title = { Text(if (backup.error != null) "Algo salió mal" else "Listo") },
            text = { Text(backup.error ?: backup.result.orEmpty()) },
        )
    }
    if (backup.restoreReady) {
        GlassDialog(
            onDismissRequest = {},
            confirmButton = { DialogButton(onClick = vm::restartToRestore) { Text("Reiniciar ahora") } },
            title = { Text("Copia de seguridad lista") },
            text = { Text("La app se reiniciará para terminar de restaurar.") },
        )
    }
    if (pdfImport.importing) {
        GlassDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("Importando PDF…") },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
        )
    }
    pdfImport.error?.let { msg ->
        GlassDialog(
            onDismissRequest = vm::dismissPdfError,
            confirmButton = { DialogButton(onClick = vm::dismissPdfError) { Text("Aceptar") } },
            title = { Text("No se pudo importar") },
            text = { Text(msg) },
        )
    }

    val dismiss = { dialog = null }
    // Para los selectores: carpetas en orden de árbol y con la ruta completa ("Semestre 7 › Cálculo").
    val pickerCategories = remember(state.categories) {
        val names = categoryPathNames(state.categories)
        categoryTree(state.categories).map { (c, _) -> c.copy(name = names[c.id] ?: c.name) }
    }
    when (val d = dialog) {
        null -> {}
        LibraryDialog.NewCategory -> TextInputDialog(
            title = "Nueva categoría", initial = "", confirmLabel = "Crear", placeholder = "Ej.: Semestre 7",
            onConfirm = { vm.createCategory(it); dismiss() }, onDismiss = dismiss,
        )
        is LibraryDialog.NewSubfolder -> TextInputDialog(
            title = "Nueva subcarpeta en \"${d.parent.name}\"", initial = "", confirmLabel = "Crear", placeholder = "Ej.: Cálculo",
            onConfirm = { vm.createCategory(it, d.parent.id); dismiss() }, onDismiss = dismiss,
        )
        is LibraryDialog.RenameCategory -> TextInputDialog(
            title = "Renombrar categoría", initial = d.category.name, confirmLabel = "Guardar",
            onConfirm = { vm.renameCategory(d.category.id, it); dismiss() }, onDismiss = dismiss,
        )
        is LibraryDialog.DeleteCategory -> ConfirmDialog(
            title = "¿Eliminar \"${d.category.name}\"?",
            message = if (d.count == 0 && d.children == 0) "La carpeta está vacía."
            else "Sus cuadernos y subcarpetas NO se borran: pasan a " +
                (if (d.category.parentId != null) "la carpeta de arriba." else "\"Sin categoría\" (las subcarpetas quedan como categorías)."),
            confirmLabel = "Eliminar",
            onConfirm = { vm.deleteCategory(d.category.id); dismiss() }, onDismiss = dismiss,
        )
        is LibraryDialog.NewNotebook -> NewNotebookDialog(
            categories = pickerCategories,
            initialCategoryId = d.categoryId,
            coverImages = vm.coverImages,
            onCreate = { name, cat, cover, paper ->
                dismiss()
                vm.createNotebook(name, cat, cover, paper, onOpenNotebook)
            },
            onCreateAgenda = { name, cat, cover, paperColor, options ->
                dismiss()
                vm.createAgenda(name, cat, cover, paperColor, options, onOpenNotebook)
            },
            onDismiss = dismiss,
        )
        is LibraryDialog.RenameNotebook -> TextInputDialog(
            title = "Renombrar cuaderno", initial = d.notebook.name, confirmLabel = "Guardar",
            onConfirm = { vm.renameNotebook(d.notebook.id, it); dismiss() }, onDismiss = dismiss,
        )
        is LibraryDialog.ChangeCover -> CoverDialog(
            initial = d.notebook.cover(),
            coverImages = vm.coverImages,
            onSave = { vm.setCover(d.notebook.id, it); dismiss() },
            onDismiss = dismiss,
        )
        is LibraryDialog.MoveNotebook -> MoveNotebookDialog(
            categories = pickerCategories,
            currentCategoryId = d.notebook.categoryId,
            onMove = { vm.moveNotebook(d.notebook.id, it); dismiss() },
            onDismiss = dismiss,
        )
        is LibraryDialog.DeleteNotebook -> ConfirmDialog(
            title = "¿Eliminar \"${d.notebook.name}\"?",
            message = "Se borrarán todas sus páginas. Esta acción no se puede deshacer.",
            confirmLabel = "Eliminar",
            onConfirm = { vm.deleteNotebook(d.notebook.id); dismiss() }, onDismiss = dismiss,
        )
    }
}

/**
 * Imagen propia de fondo: llena la pantalla (recortada) con un velo color papel encima, para
 * que los títulos y las tarjetas se sigan leyendo. Se decodifica fuera del hilo principal.
 */
@Composable
private fun LibraryBackgroundImage(file: java.io.File, version: Long) {
    val c = Cuaderno.colors
    // Se decodifica una vez y queda en memoria: al volver del editor la imagen aparece de inmediato
    // (antes se releía el archivo y se veía un instante el fondo de puntos: un "pestañeo").
    val image by androidx.compose.runtime.produceState(BackgroundImageCache.get(file, version), file, version) {
        if (value != null) return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { android.graphics.BitmapFactory.decodeFile(file.path)?.asImageBitmap() }.getOrNull()
        }?.also { BackgroundImageCache.put(file, version, it) }
    }
    image?.let {
        androidx.compose.foundation.Image(
            it, contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(c.paper.copy(alpha = if (c.isDark) 0.45f else 0.30f)))
    }
}

/** Última imagen de fondo decodificada (una sola: es grande). */
private object BackgroundImageCache {
    private var key: String? = null
    private var image: androidx.compose.ui.graphics.ImageBitmap? = null
    fun get(file: java.io.File, version: Long) = if (key == "${file.path}:$version") image else null
    fun put(file: java.io.File, version: Long, img: androidx.compose.ui.graphics.ImageBitmap) {
        key = "${file.path}:$version"
        image = img
    }
}

/**
 * El fondo de la biblioteca tal cual (puntos, liso o imagen), leído de las preferencias. El editor
 * lo usa como tapa mientras carga la primera página, y la funde al quedar lista.
 */
@Composable
fun LibraryBackdrop(modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("interfaz", android.content.Context.MODE_PRIVATE) }
    val file = remember { java.io.File(java.io.File(context.filesDir, "fondo"), "biblioteca.jpg") }
    val mode = remember {
        prefs.getString("fondoBiblioteca", null) ?: if (prefs.getBoolean("puntosBiblioteca", true)) "DOTS" else "PLAIN"
    }
    val version = remember { prefs.getLong("fondoVersion", 0L) }
    Box(modifier.fillMaxSize().paperBackground(mode == "DOTS")) {
        if (mode == "IMAGE" && file.exists()) LibraryBackgroundImage(file, version)
    }
}

/** Buscador tipo píldora de vidrio con la lupa. */
@Composable
private fun SearchPill(query: String, onQueryChange: (String) -> Unit, haze: HazeState, modifier: Modifier = Modifier) {
    val c = Cuaderno.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(Sizes.searchHeight)
            .glass(CircleShape, haze, elevation = Shadows.bar)
            .padding(start = Spacing.m, end = Spacing.xs),
    ) {
        SymbolIcon(Sym.search, null, tint = c.inkMuted)
        Spacer(Modifier.width(Spacing.s))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text("Buscar en cuadernos y en tus notas", style = MaterialTheme.typography.bodyMedium, color = c.inkMuted, maxLines = 1)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.ink),
                cursorBrush = SolidColor(c.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            GlassIconButton(Sym.close, "Limpiar búsqueda", { onQueryChange("") }, size = Sizes.iconButtonSmall, elevation = Shadows.none, iconSize = Sizes.iconSmall)
        } else {
            Spacer(Modifier.width(Spacing.m))
        }
    }
}

@Composable
private fun CategoryHeader(
    group: CategoryGroup,
    expanded: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggle: () -> Unit,
    onNewNotebook: () -> Unit,
    onNewSubfolder: () -> Unit,
    onRename: () -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cat = group.category
    val c = Cuaderno.colors
    var menu by remember { mutableStateOf(false) }
    // El chevron gira -90° al plegar (140 ms, state-change).
    val arrow by animateFloatAsState(if (expanded) 0f else -90f, Motion.stateChange(), label = "flecha")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = Spacing.s, start = (group.depth * 24).dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClickLabel = if (expanded) "Plegar" else "Desplegar", onClick = onToggle)
                .heightIn(min = Sizes.touch)
                .padding(end = Spacing.s),
        ) {
            Box(Modifier.width(Spacing.l), contentAlignment = Alignment.CenterStart) {
                SymbolIcon(Sym.expandMore, null, size = Sizes.iconSmall, tint = c.inkMuted, modifier = Modifier.rotate(arrow))
            }
            // Un solo estilo para todas: el nombre tal como se escribió, en title-md.
            Text(cat?.name ?: "Sin categoría", style = MaterialTheme.typography.titleMedium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(Spacing.s))
            CountBadge(group.notebooks.size)
        }
        if (cat != null) {
            Box {
                Box(
                    Modifier
                        .size(Sizes.touch)
                        .clip(CircleShape)
                        .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Opciones de ${cat.name}") { menu = true },
                    contentAlignment = Alignment.Center,
                ) { SymbolIcon(Sym.moreHoriz, "Opciones de la categoría", size = Sizes.iconSmall, tint = c.inkMuted) }
                GlassMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    GlassMenuItem("Nuevo cuaderno aquí", { menu = false; onNewNotebook() }, Sym.noteAdd)
                    if (group.depth < 4) GlassMenuItem("Nueva subcarpeta", { menu = false; onNewSubfolder() }, Sym.createNewFolder)
                    GlassMenuItem("Renombrar", { menu = false; onRename() }, Sym.edit)
                    GlassMenuItem("Subir", { menu = false; onMove(-1) }, Sym.keyboardArrowUp, enabled = canMoveUp)
                    GlassMenuItem("Bajar", { menu = false; onMove(1) }, Sym.keyboardArrowDown, enabled = canMoveDown)
                    GlassMenuItem("Eliminar", { menu = false; onDelete() }, Sym.delete, danger = true)
                }
            }
        }
    }
}

/**
 * Neblina color papel detrás del nombre y la fecha: un óvalo con degradado radial que se
 * desvanece hacia los bordes (sin contorno ni caja), para aclarar fondos oscuros bajo el texto.
 */
@Composable
private fun Modifier.paperMist(): Modifier {
    val paper = Cuaderno.colors.paper
    return drawBehind {
        // Ocupa el ancho de la columna (así también un nombre corto queda bien cubierto).
        val w = size.width
        val h = size.height * 1.7f
        val r = maxOf(w, h) / 2f
        val brush = androidx.compose.ui.graphics.Brush.radialGradient(
            0f to paper.copy(alpha = 0.85f),
            0.6f to paper.copy(alpha = 0.6f),
            1f to paper.copy(alpha = 0f),
            center = center,
            radius = r,
        )
        // El degradado es circular: se aplasta para que siga la forma del texto.
        scale(w / (2f * r), h / (2f * r), pivot = center) {
            drawCircle(brush, radius = r, center = center)
        }
    }
}

/**
 * Texto con un resplandor difuso color papel detrás de las letras (sin borde ni caja), para que
 * el nombre y la fecha de los cuadernos se lean sobre la imagen de fondo. Debajo va una copia
 * del texto en color papel con el mismo resplandor, que lo hace más denso sin dibujar un trazo.
 */
@Composable
private fun GlowText(text: String, style: androidx.compose.ui.text.TextStyle, color: androidx.compose.ui.graphics.Color, maxLines: Int) {
    val paper = Cuaderno.colors.paper
    val blur = with(LocalDensity.current) { Sizes.textGlow.toPx() }
    val glow = style.copy(shadow = androidx.compose.ui.graphics.Shadow(paper, blurRadius = blur))
    Box(contentAlignment = Alignment.Center) {
        Text(text, style = glow, color = paper, textAlign = TextAlign.Center, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        Text(text, style = glow, color = color, textAlign = TextAlign.Center, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** Fecha de modificación: "Editado hoy", "Editado ayer", "Editado 3 dic" o "Editado 3 dic 2025". */
private fun modifiedLabel(time: Long): String {
    val now = Calendar.getInstance()
    val t = Calendar.getInstance().apply { timeInMillis = time }
    val locale = Locale("es", "CL")
    fun sameDay(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    val yesterday = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    return "Editado " + when {
        sameDay(now, t) -> "hoy"
        sameDay(yesterday, t) -> "ayer"
        now.get(Calendar.YEAR) == t.get(Calendar.YEAR) -> SimpleDateFormat("d MMM", locale).format(Date(time))
        else -> SimpleDateFormat("d MMM yyyy", locale).format(Date(time))
    }.replace(".", "")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NotebookCard(
    notebook: NotebookEntity,
    onOpen: () -> Unit,
    onPress: () -> Unit,
    onRename: () -> Unit,
    onCover: () -> Unit,
    onMove: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    coverMaxWidth: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Infinity,
    modifier: Modifier = Modifier,
) {
    val c = Cuaderno.colors
    var menu by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // Al presionar, el cuaderno sube 4 dp y su sombra se hace más fuerte (180 ms).
    val t by animateFloatAsState(if (pressed) 1f else 0f, androidx.compose.animation.core.tween(Motion.CARD, easing = Motion.standard), label = "elevar")
    val liftPx = with(LocalDensity.current) { Sizes.cardLift.toPx() }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.padding(bottom = Spacing.s)) {
        Box(
            Modifier
                .widthIn(max = coverMaxWidth)
                .fillMaxWidth()
                .aspectRatio(210f / 297f) // proporción A4
                .graphicsLayer { translationY = -liftPx * t }
                // Apenas el dedo toca la tapa se empieza a leer el cuaderno (~100 ms antes de
                // soltarlo). Se escucha el contacto directo: dentro de la grilla desplazable, el
                // estado "presionado" llega tarde o no llega en un toque rápido.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        onPress()
                    }
                }
                .combinedClickable(interaction, indication = null, onClick = onOpen, onLongClick = { menu = true }),
        ) {
            NotebookCover(notebook.cover(), Modifier.fillMaxSize(), shadow = Shadows.lerp(Shadows.notebook, Shadows.notebookPressed, t))
            // "Más" de vidrio de 28 dp a 10 dp de la esquina; zona táctil de 44 dp.
            Box(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 2.dp)) {
                GlassIconButton(Sym.moreHoriz, "Opciones de ${notebook.name}", { menu = true }, size = Sizes.iconButtonTiny, iconSize = Sizes.iconTiny)
                GlassMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    GlassMenuItem("Abrir", { menu = false; onOpen() }, Sym.menuBook)
                    GlassMenuItem("Renombrar", { menu = false; onRename() }, Sym.edit)
                    GlassMenuItem("Cambiar portada", { menu = false; onCover() }, Sym.palette)
                    GlassMenuItem("Mover a otra categoría", { menu = false; onMove() }, Sym.driveFileMove)
                    GlassMenuItem("Duplicar", { menu = false; onDuplicate() }, Sym.fileCopy)
                    GlassMenuItem("Eliminar", { menu = false; onDelete() }, Sym.delete, danger = true)
                }
            }
        }
        Spacer(Modifier.height(Spacing.s))
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().paperMist()) {
            GlowText(
                notebook.name,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
                color = c.ink,
                maxLines = 2,
            )
            GlowText(modifiedLabel(notebook.updatedAt), style = MaterialTheme.typography.labelMedium, color = c.inkMuted, maxLines = 1)
        }
    }
}

/** Sección "En tus notas" de la búsqueda: resultados dentro de la escritura y los textos. */
private fun androidx.compose.foundation.lazy.grid.LazyGridScope.contentResults(
    content: ContentSearchState,
    query: String,
    onOpen: (notebookId: Long, pageId: Long, query: String) -> Unit,
    onDownloadModel: () -> Unit,
) {
    item(key = "notes-header", span = { GridItemSpan(maxLineSpan) }) {
        val c = Cuaderno.colors
        Column(Modifier.padding(top = Spacing.xs)) {
            Text(
                if (content.searching) "En tus notas…" else "En tus notas (${content.results.size})",
                style = MaterialTheme.typography.titleLarge,
                color = c.ink,
            )
            if (content.pending > 0) {
                Text(
                    "Indexando ${content.pending} página(s) en segundo plano; los resultados pueden estar incompletos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.inkMuted,
                )
            }
            if (!content.modelReady) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        content.downloadError
                            ?: "Para buscar en tu escritura a mano hace falta el modelo de español (≈20 MB, una sola vez).",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (content.downloadError != null) c.danger else c.inkMuted,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(Spacing.s))
                    GlassPillButton(if (content.downloading) "Descargando…" else "Descargar", onDownloadModel, enabled = !content.downloading)
                }
            }
        }
    }
    items(content.results, key = { "hit-${it.pageId}" }, span = { GridItemSpan(maxLineSpan) }) { r ->
        val c = Cuaderno.colors
        Column(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .glass(RoundedCornerShape(Radii.card), elevation = Shadows.button)
                .clickable { onOpen(r.notebookId, r.pageId, query) }
                .padding(horizontal = Spacing.m, vertical = Spacing.m),
        ) {
            Text("${r.notebookName} · página ${r.pageNumber}", style = MaterialTheme.typography.labelLarge, color = c.accent)
            Text(r.snippet, style = MaterialTheme.typography.bodyMedium, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
