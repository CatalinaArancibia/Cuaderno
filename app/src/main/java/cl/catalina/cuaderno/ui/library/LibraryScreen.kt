package cl.catalina.cuaderno.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import cl.catalina.cuaderno.data.db.CategoryEntity
import cl.catalina.cuaderno.data.db.NotebookEntity

/** Diálogos posibles de la biblioteca (solo uno abierto a la vez). */
private sealed interface LibraryDialog {
    data object NewCategory : LibraryDialog
    data class RenameCategory(val category: CategoryEntity) : LibraryDialog
    data class DeleteCategory(val category: CategoryEntity, val count: Int) : LibraryDialog
    data class NewNotebook(val categoryId: Long?) : LibraryDialog
    data class RenameNotebook(val notebook: NotebookEntity) : LibraryDialog
    data class ChangeCover(val notebook: NotebookEntity) : LibraryDialog
    data class MoveNotebook(val notebook: NotebookEntity) : LibraryDialog
    data class DeleteNotebook(val notebook: NotebookEntity) : LibraryDialog
}

/** Biblioteca: cuadernos en grilla agrupados en categorías plegables, con búsqueda por nombre. */
@OptIn(ExperimentalMaterial3Api::class)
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
    // Selector de documentos del sistema: no necesita permisos de almacenamiento.
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importPdf(uri, onOpenNotebook)
    }
    var dialog by remember { mutableStateOf<LibraryDialog?>(null) }
    val searching = state.query.isNotBlank()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Mis cuadernos") },
                actions = {
                    TextButton(onClick = { pdfPicker.launch(arrayOf("application/pdf")) }) { Text("Importar PDF") }
                    TextButton(onClick = { dialog = LibraryDialog.NewCategory }) { Text("Nueva categoría") }
                    IconButton(onClick = onOpenDiagnostics) { Icon(Icons.Filled.Info, "Diagnóstico del lápiz") }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { dialog = LibraryDialog.NewNotebook(state.categories.firstOrNull()?.id) },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Nuevo cuaderno") },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            OutlinedTextField(
                value = state.query,
                onValueChange = vm::setQuery,
                singleLine = true,
                placeholder = { Text("Buscar en cuadernos y en tus notas") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (searching) IconButton(onClick = { vm.setQuery("") }) { Icon(Icons.Filled.Clear, "Limpiar") }
                },
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(),
            )

            if (state.loaded && state.groups.isEmpty() && !(searching && (content.results.isNotEmpty() || content.searching))) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (searching) "No se encontró \"${state.query.trim()}\" en tus cuadernos ni en tus notas." else "Crea una categoría o un cuaderno para empezar.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (searching) contentResults(content, state.query, onOpenSearchResult, vm::downloadModel)
                for ((gi, group) in state.groups.withIndex()) {
                    val c = group.category
                    item(key = "cat-${c?.id ?: "none"}", span = { GridItemSpan(maxLineSpan) }) {
                        CategoryHeader(
                            group = group,
                            expanded = searching || c == null || !c.collapsed,
                            canMoveUp = c != null && gi > 0,
                            canMoveDown = c != null && gi < state.categories.size - 1,
                            onToggle = { if (c != null && !searching) vm.toggleCollapsed(c) },
                            onNewNotebook = { dialog = LibraryDialog.NewNotebook(c?.id) },
                            onRename = { c?.let { dialog = LibraryDialog.RenameCategory(it) } },
                            onMove = { delta -> c?.let { vm.moveCategory(it.id, delta) } },
                            onDelete = { c?.let { dialog = LibraryDialog.DeleteCategory(it, group.notebooks.size) } },
                        )
                    }
                    val expanded = searching || c == null || !c.collapsed
                    if (expanded) {
                        if (group.notebooks.isEmpty()) {
                            item(key = "empty-${c?.id}", span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    "Sin cuadernos todavía",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 40.dp, bottom = 8.dp),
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
                            )
                        }
                    }
                }
            }
        }
    }

    if (pdfImport.importing) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("Importando PDF…") },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
        )
    }
    pdfImport.error?.let { msg ->
        AlertDialog(
            onDismissRequest = vm::dismissPdfError,
            confirmButton = { TextButton(onClick = vm::dismissPdfError) { Text("Aceptar") } },
            title = { Text("No se pudo importar") },
            text = { Text(msg) },
        )
    }

    val dismiss = { dialog = null }
    when (val d = dialog) {
        null -> {}
        LibraryDialog.NewCategory -> TextInputDialog(
            title = "Nueva categoría", initial = "", confirmLabel = "Crear", placeholder = "Ej.: Semestre 7",
            onConfirm = { vm.createCategory(it); dismiss() }, onDismiss = dismiss,
        )
        is LibraryDialog.RenameCategory -> TextInputDialog(
            title = "Renombrar categoría", initial = d.category.name, confirmLabel = "Guardar",
            onConfirm = { vm.renameCategory(d.category.id, it); dismiss() }, onDismiss = dismiss,
        )
        is LibraryDialog.DeleteCategory -> ConfirmDialog(
            title = "¿Eliminar \"${d.category.name}\"?",
            message = if (d.count == 0) "La categoría está vacía."
            else "Sus ${d.count} cuaderno(s) NO se borran: quedarán en \"Sin categoría\".",
            confirmLabel = "Eliminar",
            onConfirm = { vm.deleteCategory(d.category.id); dismiss() }, onDismiss = dismiss,
        )
        is LibraryDialog.NewNotebook -> NewNotebookDialog(
            categories = state.categories,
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
            categories = state.categories,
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

@Composable
private fun CategoryHeader(
    group: CategoryGroup,
    expanded: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggle: () -> Unit,
    onNewNotebook: () -> Unit,
    onRename: () -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
) {
    val c = group.category
    var menu by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onToggle),
    ) {
        Icon(
            if (expanded) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = if (expanded) "Plegar" else "Desplegar",
            modifier = Modifier.padding(8.dp),
        )
        Text(c?.name ?: "Sin categoría", style = MaterialTheme.typography.titleMedium)
        Text(
            "  ${group.notebooks.size}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        if (c != null) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Opciones de la categoría") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Nuevo cuaderno aquí") }, onClick = { menu = false; onNewNotebook() })
                    DropdownMenuItem(text = { Text("Renombrar") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text("Subir") }, enabled = canMoveUp, onClick = { menu = false; onMove(-1) })
                    DropdownMenuItem(text = { Text("Bajar") }, enabled = canMoveDown, onClick = { menu = false; onMove(1) })
                    DropdownMenuItem(text = { Text("Eliminar") }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}

@Composable
private fun NotebookCard(
    notebook: NotebookEntity,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onCover: () -> Unit,
    onMove: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.75f)
                .pointerInput(notebook.id) {
                    detectTapGestures(onTap = { onOpen() }, onLongPress = { menu = true })
                },
        ) {
            NotebookCover(notebook.cover(), Modifier.fillMaxSize())
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.25f),
                contentColor = Color.White,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(32.dp),
            ) {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Opciones del cuaderno") }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Abrir") }, onClick = { menu = false; onOpen() })
                DropdownMenuItem(text = { Text("Renombrar") }, onClick = { menu = false; onRename() })
                DropdownMenuItem(text = { Text("Cambiar portada") }, onClick = { menu = false; onCover() })
                DropdownMenuItem(text = { Text("Mover a otra categoría") }, onClick = { menu = false; onMove() })
                DropdownMenuItem(text = { Text("Duplicar") }, onClick = { menu = false; onDuplicate() })
                DropdownMenuItem(text = { Text("Eliminar") }, onClick = { menu = false; onDelete() })
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            notebook.name,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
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
        Column(Modifier.padding(top = 4.dp)) {
            Text(
                if (content.searching) "En tus notas…" else "En tus notas (${content.results.size})",
                style = MaterialTheme.typography.titleMedium,
            )
            if (content.pending > 0) {
                Text(
                    "Indexando ${content.pending} página(s) en segundo plano; los resultados pueden estar incompletos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!content.modelReady) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        content.downloadError
                            ?: "Para buscar en tu escritura a mano hace falta el modelo de español (≈20 MB, una sola vez).",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (content.downloadError != null) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    TextButton(enabled = !content.downloading, onClick = onDownloadModel) {
                        Text(if (content.downloading) "Descargando…" else "Descargar")
                    }
                }
            }
        }
    }
    items(content.results, key = { "hit-${it.pageId}" }, span = { GridItemSpan(maxLineSpan) }) { r ->
        Surface(
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            tonalElevation = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .clickable { onOpen(r.notebookId, r.pageId, query) },
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(
                    "${r.notebookName} · página ${r.pageNumber}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(r.snippet, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    item(key = "notes-gap", span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(8.dp)) }
}
