package cl.catalina.cuaderno.ui.canvas

import cl.catalina.cuaderno.ui.theme.Shadows
import cl.catalina.cuaderno.ui.theme.GlassDialog
import cl.catalina.cuaderno.ui.theme.DialogButton
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import cl.catalina.cuaderno.CuadernoApplication
import cl.catalina.cuaderno.data.db.NotebookEntity
import cl.catalina.cuaderno.data.db.PageEntity
import cl.catalina.cuaderno.ink.Thumbnails

/**
 * Captura todos los toques de esta zona para que no lleguen al lienzo que está debajo
 * (el lienzo es una View nativa bajo la capa de Compose; ver MainActivity).
 */
fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent() }
}

/** Colores de los marcadores / pestañas. */
val BookmarkColors = listOf(
    0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047, 0xFF00ACC1, 0xFF1E88E5, 0xFF8E24AA, 0xFF6D4C41,
).map { it.toInt() }

/**
 * Vista de miniaturas de todas las páginas.
 * - Tocar = ir a esa página. Mantener presionado y arrastrar = reordenar.
 * - "Seleccionar" = marcar varias para duplicar, eliminar o moverlas a otra posición.
 * - "Solo marcadores" = la lista de páginas con marcador, para saltar rápido.
 */
@Composable
fun PagesScreen(
    notebook: NotebookEntity,
    pages: List<PageEntity>,
    currentIndex: Int,
    onGoTo: (Long) -> Unit,
    onMove: (ids: List<Long>, toIndex: Int) -> Unit,
    onDuplicate: (Set<Long>) -> Unit,
    onDelete: (Set<Long>) -> Unit,
    onClose: () -> Unit,
) {
    val order = remember { mutableStateListOf<PageEntity>() }
    var dragId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var selecting by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<Long>() }
    var onlyBookmarks by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var askMove by remember { mutableStateOf(false) }
    val grid = rememberLazyGridState(initialFirstVisibleItemIndex = currentIndex.coerceAtLeast(0))

    // La lista local sigue a la base de datos, salvo mientras se arrastra (para no "saltar").
    LaunchedEffect(pages) {
        if (dragId == null) {
            order.clear()
            order.addAll(pages)
            selected.retainAll(pages.map { it.id }.toSet())
        }
    }
    val numberOf = remember(pages) { pages.withIndex().associate { (i, p) -> p.id to i + 1 } }
    val shown = if (onlyBookmarks) order.filter { it.bookmarkName != null } else order

    cl.catalina.cuaderno.ui.theme.GlassSurface(
        shape = androidx.compose.ui.graphics.RectangleShape,
        strong = true,
        elevation = Shadows.none,
        modifier = Modifier.fillMaxSize().blockTouches(),
    ) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).horizontalScroll(rememberScrollState()),
            ) {
                cl.catalina.cuaderno.ui.theme.GlassIconButton(cl.catalina.cuaderno.ui.theme.Sym.arrowBack, "Volver a la página", onClose)
                Text(
                    if (selecting) "${selected.size} seleccionada(s)" else "Páginas (${pages.size})",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(end = 16.dp),
                )
                FilterChip(
                    selected = onlyBookmarks,
                    onClick = { onlyBookmarks = !onlyBookmarks },
                    label = { Text("Solo marcadores") },
                )
                Spacer(Modifier.width(8.dp))
                if (selecting) {
                    DialogButton(enabled = selected.isNotEmpty(), onClick = { onDuplicate(selected.toSet()); selected.clear(); selecting = false }) { Text("Duplicar") }
                    DialogButton(enabled = selected.isNotEmpty(), onClick = { askMove = true }) { Text("Mover a…") }
                    DialogButton(
                        enabled = selected.isNotEmpty() && selected.size < pages.size,
                        onClick = { confirmDelete = true },
                    ) { Text("Eliminar", color = if (selected.isNotEmpty() && selected.size < pages.size) MaterialTheme.colorScheme.error else Color.Unspecified) }
                    DialogButton(onClick = { selected.clear(); selected.addAll(pages.map { it.id }) }) { Text("Todas") }
                    DialogButton(onClick = { selecting = false; selected.clear() }) { Text("Listo") }
                } else {
                    DialogButton(onClick = { selecting = true }) { Text("Seleccionar") }
                }
            }
            if (!selecting && !onlyBookmarks) {
                Text(
                    "Toca una página para abrirla. Mantén presionada y arrastra para cambiar su lugar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            if (onlyBookmarks && shown.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "No hay marcadores. En una página, usa ⋮ → \"Marcador…\".",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            LazyVerticalGrid(
                state = grid,
                columns = GridCells.Adaptive(150.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(shown, key = { _, p -> p.id }) { _, page ->
                    val dragging = dragId == page.id
                    val canDrag = !selecting && !onlyBookmarks
                    PageCell(
                        notebook = notebook,
                        page = page,
                        number = numberOf[page.id] ?: 0,
                        current = (numberOf[page.id] ?: 0) == currentIndex + 1,
                        selecting = selecting,
                        selected = page.id in selected,
                        modifier = Modifier
                            .zIndex(if (dragging) 1f else 0f)
                            .graphicsLayer {
                                if (dragging) {
                                    translationX = dragOffset.x
                                    translationY = dragOffset.y
                                    scaleX = 1.05f
                                    scaleY = 1.05f
                                    shadowElevation = 16f
                                }
                            }
                            .pointerInput(page.id, selecting, onlyBookmarks) {
                                detectTapGestures {
                                    if (selecting) {
                                        if (page.id in selected) selected.remove(page.id) else selected.add(page.id)
                                    } else onGoTo(page.id)
                                }
                            }
                            .then(
                                if (!canDrag) Modifier else Modifier.pointerInput(page.id) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { dragId = page.id; dragOffset = Offset.Zero },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragOffset += amount
                                            val info = grid.layoutInfo.visibleItemsInfo
                                            val cur = info.firstOrNull { it.key == page.id } ?: return@detectDragGesturesAfterLongPress
                                            val cx = cur.offset.x + cur.size.width / 2f + dragOffset.x
                                            val cy = cur.offset.y + cur.size.height / 2f + dragOffset.y
                                            val target = info.firstOrNull {
                                                it.key != page.id && cx >= it.offset.x && cx <= it.offset.x + it.size.width &&
                                                    cy >= it.offset.y && cy <= it.offset.y + it.size.height
                                            } ?: return@detectDragGesturesAfterLongPress
                                            val from = order.indexOfFirst { it.id == page.id }
                                            val to = order.indexOfFirst { it.id == target.key }
                                            if (from < 0 || to < 0) return@detectDragGesturesAfterLongPress
                                            order.add(to, order.removeAt(from))
                                            // La celda pasa a otro lugar: el desplazamiento se mide desde ahí.
                                            dragOffset -= Offset(
                                                (target.offset.x - cur.offset.x).toFloat(),
                                                (target.offset.y - cur.offset.y).toFloat(),
                                            )
                                        },
                                        onDragEnd = {
                                            val to = order.indexOfFirst { it.id == page.id }
                                            val from = pages.indexOfFirst { it.id == page.id }
                                            dragId = null
                                            dragOffset = Offset.Zero
                                            if (to >= 0 && to != from) onMove(listOf(page.id), to)
                                        },
                                        onDragCancel = {
                                            dragId = null
                                            dragOffset = Offset.Zero
                                            order.clear(); order.addAll(pages)
                                        },
                                    )
                                },
                            ),
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        GlassDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Eliminar ${selected.size} página(s)?") },
            text = { Text("Se eliminarán con todo su contenido. Esta acción no se puede deshacer.") },
            confirmButton = {
                DialogButton(onClick = {
                    onDelete(selected.toSet())
                    selected.clear()
                    selecting = false
                    confirmDelete = false
                }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { DialogButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }
    if (askMove) {
        var text by remember { mutableStateOf("1") }
        val n = text.toIntOrNull()
        val max = pages.size - selected.size + 1
        GlassDialog(
            onDismissRequest = { askMove = false },
            title = { Text("Mover ${selected.size} página(s)") },
            text = {
                Column {
                    Text("Quedarán juntas desde la posición (1 a $max):")
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.filter(Char::isDigit).take(5) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
            },
            confirmButton = {
                DialogButton(enabled = n != null && n in 1..max, onClick = {
                    val ids = pages.filter { it.id in selected }.map { it.id }
                    onMove(ids, n!! - 1)
                    selected.clear()
                    selecting = false
                    askMove = false
                }) { Text("Mover") }
            },
            dismissButton = { DialogButton(onClick = { askMove = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun PageCell(
    notebook: NotebookEntity,
    page: PageEntity,
    number: Int,
    current: Boolean,
    selecting: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Box {
            PageThumbnail(
                notebook = notebook,
                page = page,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (current || selected) 3.dp else 1.dp,
                        color = when {
                            selected -> MaterialTheme.colorScheme.primary
                            current -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
            )
            page.bookmarkColor?.let { c ->
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 10.dp)
                        .size(width = 14.dp, height = 26.dp)
                        .background(Color(c), RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp)),
                )
            }
            if (selecting) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.85f))
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) cl.catalina.cuaderno.ui.theme.SymbolIcon(cl.catalina.cuaderno.ui.theme.Sym.check, null, tint = MaterialTheme.colorScheme.onPrimary, size = 18.dp)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (page.bookmarkName != null) "$number · ${page.bookmarkName}" else "$number",
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Miniatura de una página (se dibuja en segundo plano; mientras tanto, un recuadro del color del papel). */
@Composable
fun PageThumbnail(notebook: NotebookEntity, page: PageEntity, modifier: Modifier = Modifier, widthPx: Int = 300) {
    val repo = (LocalContext.current.applicationContext as CuadernoApplication).repository
    val bmp by produceState<Bitmap?>(Thumbnails.cached(page, notebook, widthPx), page, notebook, widthPx) {
        value = Thumbnails.load(repo, page, notebook, widthPx)
    }
    val ratio = (page.width / page.height).coerceIn(0.3f, 3f)
    Box(modifier.aspectRatio(ratio).background(Color.White)) {
        bmp?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }
    }
}

/**
 * Pestañas de los marcadores en el borde derecho de la pantalla. Tocar una salta a su página;
 * la de la página actual sobresale un poco más.
 */
@Composable
fun BookmarkTabs(pages: List<PageEntity>, currentPageId: Long?, onGoTo: (Long) -> Unit, modifier: Modifier = Modifier) {
    val marked = pages.filter { it.bookmarkName != null }
    if (marked.isEmpty()) return
    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier,
    ) {
        for (p in marked.take(MAX_TABS)) {
            val current = p.id == currentPageId
            Surface(
                color = Color(p.bookmarkColor ?: BookmarkColors[0]),
                contentColor = Color.White,
                shape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp),
                shadowElevation = if (current) 6.dp else 2.dp,
                modifier = Modifier
                    .width(if (current) 120.dp else 104.dp)
                    .clickable { onGoTo(p.id) },
            ) {
                Text(
                    p.bookmarkName.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                )
            }
        }
        if (marked.size > MAX_TABS) {
            Text("+${marked.size - MAX_TABS}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(end = 8.dp))
        }
    }
}

private const val MAX_TABS = 10

/** Crear, renombrar, cambiar de color o quitar el marcador de la página actual. */
@Composable
fun BookmarkDialog(
    initialName: String?,
    initialColor: Int?,
    onSave: (name: String, color: Int) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName.orEmpty()) }
    var color by remember { mutableStateOf(initialColor ?: BookmarkColors[0]) }
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialName == null) "Nuevo marcador" else "Marcador") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    singleLine = true,
                    placeholder = { Text("Ej.: Unidad 2") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in BookmarkColors) ColorSwatch(color = c, selected = c == color, onClick = { color = c }, size = 30.dp)
                }
            }
        },
        confirmButton = { DialogButton(enabled = name.isNotBlank(), onClick = { onSave(name, color) }) { Text("Guardar") } },
        dismissButton = {
            Row {
                if (initialName != null) DialogButton(onClick = onRemove) { Text("Quitar", color = MaterialTheme.colorScheme.error) }
                DialogButton(onClick = onDismiss) { Text("Cancelar") }
            }
        },
    )
}
