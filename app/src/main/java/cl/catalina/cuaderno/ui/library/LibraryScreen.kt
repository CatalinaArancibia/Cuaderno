package cl.catalina.cuaderno.ui.library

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

/** Alto del título "Mis cuadernos" y de la fila del buscador (para fijar el buscador arriba al desplazar). */
private val TitleHeight = 104.dp
private val SearchRowHeight = 76.dp

/**
 * Biblioteca: título grande en serif, buscador de vidrio que queda fijo arriba al desplazar,
 * cuadernos en grilla agrupados en categorías plegables y botón flotante "Nuevo cuaderno".
 * El contenido que pasa por detrás del buscador y del botón se desenfoca (Haze, Android 12+).
 */
@Composable
fun LibraryScreen(
    onOpenNotebook: (Long) -> Unit,
    onOpenSearchResult: (notebookId: Long, pageId: Long, query: String) -> Unit,
    onOpenDiagnostics: () -> Unit,
    vm: LibraryViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()
    val content by vm.content.collectAsState()
    val pdfImport by vm.pdfImport.collectAsState()
    val backup by vm.backup.collectAsState()
    val dots by vm.paperDots.collectAsState()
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
                else maxOf(pinned, (topInset + TitleHeight).toPx() - grid.firstVisibleItemScrollOffset)
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().paperBackground(dots)) {
        val wide = maxWidth > 700.dp
        val side = if (wide) Spacing.xl else Spacing.l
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
            // Más columnas en horizontal, menos en vertical: el ancho mínimo decide cuántas caben.
            columns = GridCells.Adaptive(if (wide) 168.dp else 150.dp),
            contentPadding = PaddingValues(start = side, end = side, top = topInset, bottom = insets.calculateBottomPadding() + 120.dp),
            horizontalArrangement = Arrangement.spacedBy(if (wide) 36.dp else 28.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.xl),
            modifier = Modifier.fillMaxSize().haze(haze),
        ) {
            item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().height(TitleHeight), contentAlignment = Alignment.BottomStart) {
                    Text("Mis cuadernos", style = TitleSerif, color = c.ink, modifier = Modifier.padding(bottom = Spacing.s))
                }
            }
            // Hueco donde se dibuja el buscador (que flota encima).
            item(key = "search-space", span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(SearchRowHeight - Spacing.xl)) }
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
                    items(group.notebooks, key = { "nb-${it.id}" }) { nb ->
                        NotebookCard(
                            notebook = nb,
                            onOpen = { onOpenNotebook(nb.id) },
                            onRename = { dialog = LibraryDialog.RenameNotebook(nb) },
                            onCover = { dialog = LibraryDialog.ChangeCover(nb) },
                            onMove = { dialog = LibraryDialog.MoveNotebook(nb) },
                            onDuplicate = { vm.duplicateNotebook(nb.id) },
                            onDelete = { dialog = LibraryDialog.DeleteNotebook(nb) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }

        // Buscador y acciones: vidrio que desenfoca la grilla que pasa por detrás.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .offset { IntOffset(0, searchY.toInt()) }
                .fillMaxWidth()
                .padding(horizontal = side),
        ) {
            SearchPill(
                query = state.query,
                onQueryChange = vm::setQuery,
                haze = haze,
                modifier = Modifier.weight(1f, fill = !wide).widthIn(max = 560.dp).then(if (wide) Modifier.width(560.dp) else Modifier),
            )
            if (wide) Spacer(Modifier.weight(1f)) else Spacer(Modifier.width(Spacing.m))
            if (wide) {
                GlassPillButton("Importar PDF", { pdfPicker.launch(arrayOf("application/pdf")) }, symbol = Sym.pictureAsPdf, haze = haze)
                Spacer(Modifier.width(Spacing.s))
                GlassPillButton("Nueva categoría", { dialog = LibraryDialog.NewCategory }, symbol = Sym.createNewFolder, haze = haze)
            } else {
                GlassIconButton(Sym.pictureAsPdf, "Importar PDF", { pdfPicker.launch(arrayOf("application/pdf")) }, haze = haze)
                GlassIconButton(Sym.createNewFolder, "Nueva categoría", { dialog = LibraryDialog.NewCategory }, haze = haze)
            }
            Spacer(Modifier.width(Spacing.xs))
            Box {
                var topMenu by remember { mutableStateOf(false) }
                GlassIconButton(Sym.moreVert, "Más opciones", { topMenu = true }, haze = haze)
                GlassMenu(expanded = topMenu, onDismissRequest = { topMenu = false }) {
                    GlassMenuItem("Crear copia de seguridad", { topMenu = false; vm.createBackup() }, Sym.backup)
                    GlassMenuItem("Restaurar copia de seguridad…", { topMenu = false; confirmRestore = true }, Sym.restore)
                    GlassMenuItem(if (dots) "Fondo liso" else "Fondo con puntos", { topMenu = false; vm.togglePaperDots() }, Sym.texture)
                    GlassMenuItem("Diagnóstico del lápiz", { topMenu = false; onOpenDiagnostics() }, Sym.stylus)
                }
            }
        }

        // "Nuevo cuaderno": píldora de vidrio flotante abajo a la derecha.
        GlassPillButton(
            text = "Nuevo cuaderno",
            onClick = { dialog = LibraryDialog.NewNotebook(state.categories.firstOrNull()?.id) },
            symbol = Sym.add,
            haze = haze,
            height = Sizes.fabHeight,
            elevation = Shadows.popover,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = side, bottom = insets.calculateBottomPadding() + Spacing.l),
        )
    }

    if (confirmRestore) {
        ConfirmDialog(
            title = "¿Restaurar una copia de seguridad?",
            message = "Se REEMPLAZARÁ todo lo que hay ahora en la app (cuadernos, páginas, imágenes y PDFs) " +
                "por el contenido de la copia. Si quieres conservar lo actual, crea antes una copia de seguridad.",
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
            importImage = vm::importCoverImage,
            discardImages = vm::discardCoverImages,
            onCreate = { name, cat, cover, paper ->
                dismiss()
                vm.createNotebook(name, cat, cover, paper, onOpenNotebook)
            },
            onDismiss = dismiss,
        )
        is LibraryDialog.RenameNotebook -> TextInputDialog(
            title = "Renombrar cuaderno", initial = d.notebook.name, confirmLabel = "Guardar",
            onConfirm = { vm.renameNotebook(d.notebook.id, it); dismiss() }, onDismiss = dismiss,
        )
        is LibraryDialog.ChangeCover -> CoverDialog(
            initial = d.notebook.cover(),
            importImage = vm::importCoverImage,
            discardImages = vm::discardCoverImages,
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

/** Buscador tipo píldora de vidrio con la lupa. */
@Composable
private fun SearchPill(query: String, onQueryChange: (String) -> Unit, haze: HazeState, modifier: Modifier = Modifier) {
    val c = Cuaderno.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(Sizes.searchHeight)
            .glass(CircleShape, haze)
            .padding(start = Spacing.m, end = Spacing.xs),
    ) {
        SymbolIcon(Sym.search, null, tint = c.inkMuted)
        Spacer(Modifier.width(Spacing.m))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text("Buscar en cuadernos y en tus notas", style = MaterialTheme.typography.bodyLarge, color = c.inkFaint, maxLines = 1)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.ink),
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
    val arrow by animateFloatAsState(if (expanded) 0f else -90f, Motion.medium(), label = "flecha")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = Spacing.m, start = (group.depth * 24).dp)
            .clip(RoundedCornerShape(Radii.small))
            .clickable(onClick = onToggle)
            .padding(vertical = Spacing.xs),
    ) {
        Box(Modifier.width(Sizes.touch).height(Sizes.touch), contentAlignment = Alignment.Center) {
            SymbolIcon(Sym.expandMore, if (expanded) "Plegar" else "Desplegar", tint = c.inkMuted, modifier = Modifier.rotate(arrow))
        }
        Text(
            cat?.name ?: "Sin categoría",
            style = if (group.depth == 0) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
            color = c.ink,
        )
        Spacer(Modifier.width(Spacing.s))
        CountBadge(group.notebooks.size)
        Spacer(Modifier.weight(1f))
        if (cat != null) {
            Box {
                GlassIconButton(Sym.moreHoriz, "Opciones de la categoría", { menu = true }, size = Sizes.iconButtonSmall, iconSize = Sizes.iconSmall)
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

/** Fecha de modificación corta: "Hoy, 14:05", "Ayer", "3 dic" o "3 dic 2025". */
private fun modifiedLabel(time: Long): String {
    val now = Calendar.getInstance()
    val t = Calendar.getInstance().apply { timeInMillis = time }
    val locale = Locale("es", "CL")
    fun sameDay(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    val yesterday = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    return when {
        sameDay(now, t) -> "Hoy, " + SimpleDateFormat("HH:mm", locale).format(Date(time))
        sameDay(yesterday, t) -> "Ayer"
        now.get(Calendar.YEAR) == t.get(Calendar.YEAR) -> SimpleDateFormat("d MMM", locale).format(Date(time))
        else -> SimpleDateFormat("d MMM yyyy", locale).format(Date(time))
    }.replace(".", "")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NotebookCard(
    notebook: NotebookEntity,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onCover: () -> Unit,
    onMove: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Cuaderno.colors
    var menu by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // Al presionar, el cuaderno se eleva un poco y crece a 1,03.
    val scale by animateFloatAsState(if (pressed) 1.03f else 1f, Motion.short(), label = "escala")
    val lift by animateDpAsState(if (pressed) Shadows.cardPressed else Shadows.card, Motion.short(), label = "sombra")
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f / 1.414f) // proporción A4
                .scale(scale)
                .combinedClickable(interaction, indication = null, onClick = onOpen, onLongClick = { menu = true }),
        ) {
            NotebookCover(notebook.cover(), Modifier.fillMaxSize(), elevation = lift)
            Box(Modifier.align(Alignment.TopEnd).padding(Spacing.xs)) {
                GlassIconButton(Sym.moreHoriz, "Opciones del cuaderno", { menu = true }, size = Sizes.iconButtonSmall, iconSize = Sizes.iconSmall)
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
        Spacer(Modifier.height(Spacing.m))
        Text(
            notebook.name,
            style = MaterialTheme.typography.titleSmall,
            color = c.ink,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(modifiedLabel(notebook.updatedAt), style = MaterialTheme.typography.labelSmall, color = c.inkFaint)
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
