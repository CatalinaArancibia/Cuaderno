package cl.catalina.cuaderno.ui.canvas

import cl.catalina.cuaderno.ui.theme.GlassDialog
import cl.catalina.cuaderno.ui.theme.DialogButton
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.data.db.StickerEntity
import cl.catalina.cuaderno.data.db.TemplateEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Carga una miniatura PNG del disco en segundo plano. */
@Composable
private fun rememberFileImage(file: File): ImageBitmap? {
    val img by produceState<ImageBitmap?>(null, file.path) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path)?.asImageBitmap() }
    }
    return img
}

/** Pide un nombre (para guardar un sticker o una plantilla). */
@Composable
fun NameDialog(title: String, initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre") }, singleLine = true) },
        confirmButton = { DialogButton(onClick = { onSave(name.trim()) }) { Text("Guardar") } },
        dismissButton = { DialogButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/**
 * Biblioteca de stickers: tocar = insertar en la página; ★ = favorito (van primero);
 * mantener = eliminar. "Importar PNG" agrega una imagen como sticker.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StickerLibraryDialog(
    stickers: List<StickerEntity>,
    thumbOf: (StickerEntity) -> File,
    onInsert: (Long) -> Unit,
    onFavorite: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    onImport: (android.net.Uri) -> Unit,
    onDismiss: () -> Unit,
) {
    var onlyFavorites by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) onImport(uri) }
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("Stickers") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = onlyFavorites, onClick = { onlyFavorites = !onlyFavorites }, label = { Text("★ Favoritos") })
                    Spacer(Modifier.weight(1f))
                    DialogButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Text("Importar PNG")
                    }
                }
                val shown = if (onlyFavorites) stickers.filter { it.favorite } else stickers
                if (shown.isEmpty()) {
                    Text(
                        if (stickers.isEmpty()) "Aún no tienes stickers. Selecciona algo con el lazo → Sticker, o importa un PNG."
                        else "No hay favoritos.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(96.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 420.dp),
                ) {
                    items(shown, key = { it.id }) { s ->
                        var menu by remember { mutableStateOf(false) }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .combinedClickable(onClick = { onInsert(s.id) }, onLongClick = { menu = true }),
                                contentAlignment = Alignment.Center,
                            ) {
                                rememberFileImage(thumbOf(s))?.let { Image(it, contentDescription = s.name, modifier = Modifier.padding(6.dp)) }
                                DialogButton(onClick = { onFavorite(s.id, !s.favorite) }, modifier = Modifier.align(Alignment.TopEnd).size(36.dp)) {
                                    Text(if (s.favorite) "★" else "☆")
                                }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text("Eliminar sticker") }, onClick = { menu = false; onDelete(s.id) })
                                }
                            }
                            Text(s.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = { DialogButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

/** Elegir una plantilla propia para crear una página nueva (mantener = eliminarla). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TemplatePickerDialog(
    templates: List<TemplateEntity>,
    thumbOf: (TemplateEntity) -> File,
    onPick: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nueva página desde plantilla") },
        text = {
            Column {
                if (templates.isEmpty()) {
                    Text("No tienes plantillas. Usa ⋮ → \"Guardar página como plantilla…\" en una página que quieras reutilizar.")
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(110.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.heightIn(max = 460.dp),
                ) {
                    items(templates, key = { it.id }) { t ->
                        var menu by remember { mutableStateOf(false) }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(t.width / t.height)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    .combinedClickable(onClick = { onPick(t.id) }, onLongClick = { menu = true }),
                            ) {
                                rememberFileImage(thumbOf(t))?.let { Image(it, contentDescription = t.name) }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text("Eliminar plantilla") }, onClick = { menu = false; onDelete(t.id) })
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(t.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = { DialogButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

/**
 * Resultado de "Extraer texto" (OCR, Fase 18): texto editable para copiar todo o una parte,
 * o agregarlo a la página como bloque de texto.
 */
@Composable
fun OcrDialog(
    state: EditorViewModel.OcrUi,
    onCopy: (String) -> Unit,
    onInsert: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(state.text) { mutableStateOf(state.text) }
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("Texto extraído") },
        text = {
            Column {
                if (state.busy) {
                    androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("Buscando texto…")
                } else if (state.text.isBlank()) {
                    Text("No se encontró texto.")
                } else {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 420.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Puedes corregirlo antes de copiarlo. El texto también se incluye en la búsqueda.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            if (!state.busy && state.text.isNotBlank()) {
                Row {
                    DialogButton(onClick = { onInsert(text) }) { Text("Agregar a la página") }
                    DialogButton(onClick = { onCopy(text) }) { Text("Copiar") }
                }
            }
        },
        dismissButton = { DialogButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}
