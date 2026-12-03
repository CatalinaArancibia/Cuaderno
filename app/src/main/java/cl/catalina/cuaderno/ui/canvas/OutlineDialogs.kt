package cl.catalina.cuaderno.ui.canvas

import cl.catalina.cuaderno.ui.theme.GlassDialog
import cl.catalina.cuaderno.ui.theme.DialogButton
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.data.db.OutlineEntity

/**
 * Panel lateral con el esquema (índice) del cuaderno: títulos de 3 niveles que llevan a su página.
 * Tocar un título salta a la página; mantenerlo abre opciones (editar, subir/bajar nivel, borrar).
 */
@Composable
fun OutlinePanel(
    items: List<OutlineEntity>,
    pageNumberOf: (Long) -> Int?,
    onGoTo: (Long) -> Unit,
    onAdd: () -> Unit,
    onEdit: (OutlineEntity) -> Unit,
    onUpdate: (OutlineEntity) -> Unit,
    onDelete: (Long) -> Unit,
    onClose: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .blockTouches()
            .background(Color(0x33000000))
            .clickable(onClick = onClose),
    ) {
        cl.catalina.cuaderno.ui.theme.GlassSurface(
            shape = androidx.compose.foundation.shape.RoundedCornerShape(topEnd = cl.catalina.cuaderno.ui.theme.Radii.dialog, bottomEnd = cl.catalina.cuaderno.ui.theme.Radii.dialog),
            strong = true,
            elevation = cl.catalina.cuaderno.ui.theme.Shadows.glassRaised,
            modifier = Modifier
                .fillMaxHeight()
                .width(340.dp)
                .clickable(enabled = false) {},
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Esquema", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    DialogButton(onClick = onAdd) { Text("+ Título") }
                    DialogButton(onClick = onClose) { Text("Cerrar") }
                }
                Text(
                    "Toca un título para ir a su página. Para crear uno desde tu escritura, selecciónala con el lazo → Título.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                if (items.isEmpty()) {
                    Text("Todavía no hay títulos.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(items, key = { it.id }) { item ->
                        OutlineRow(item, pageNumberOf(item.pageId), onGoTo, onEdit, onUpdate, onDelete)
                    }
                }
            }
        }
    }
}

@Composable
private fun OutlineRow(
    item: OutlineEntity,
    pageNumber: Int?,
    onGoTo: (Long) -> Unit,
    onEdit: (OutlineEntity) -> Unit,
    onUpdate: (OutlineEntity) -> Unit,
    onDelete: (Long) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onGoTo(item.pageId) }
                .padding(start = ((item.level - 1) * 20).dp, top = 8.dp, bottom = 8.dp),
        ) {
            Text(
                item.title,
                style = when (item.level) {
                    1 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    2 -> MaterialTheme.typography.bodyLarge
                    else -> MaterialTheme.typography.bodyMedium
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(pageNumber?.toString() ?: "—", color = MaterialTheme.colorScheme.onSurfaceVariant)
            DialogButton(onClick = { menu = true }) { Text("⋮") }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Editar…") }, onClick = { menu = false; onEdit(item) })
            if (item.level > 1) DropdownMenuItem(text = { Text("Subir nivel") }, onClick = { menu = false; onUpdate(item.copy(level = item.level - 1)) })
            if (item.level < 3) DropdownMenuItem(text = { Text("Bajar nivel") }, onClick = { menu = false; onUpdate(item.copy(level = item.level + 1)) })
            DropdownMenuItem(text = { Text("Eliminar", color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; onDelete(item.id) })
        }
    }
}

/** Crear o editar un título del esquema: texto, nivel y página. */
@Composable
fun OutlineTitleDialog(
    initialTitle: String,
    initialLevel: Int,
    initialPage: Int,
    pageCount: Int,
    editing: Boolean,
    onSave: (title: String, level: Int, page: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(initialTitle) }
    var level by remember { mutableStateOf(initialLevel) }
    var page by remember { mutableStateOf(initialPage.toString()) }
    val p = page.toIntOrNull()
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing) "Editar título" else "Nuevo título") },
        text = {
            Column {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                Text("Nivel", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (l in 1..3) FilterChip(selected = level == l, onClick = { level = l }, label = { Text("$l") })
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = page,
                    onValueChange = { page = it.filter(Char::isDigit).take(5) },
                    label = { Text("Página (1–$pageCount)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        },
        confirmButton = {
            DialogButton(enabled = title.isNotBlank() && p != null && p in 1..pageCount, onClick = { onSave(title.trim(), level, p!!) }) {
                Text("Guardar")
            }
        },
        dismissButton = { DialogButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Enlazar la selección a una página del cuaderno o a una dirección web. */
@Composable
fun LinkDialog(pageCount: Int, currentPage: Int, onCreate: (page: Int?, url: String?) -> Unit, onDismiss: () -> Unit) {
    var toPage by remember { mutableStateOf(true) }
    var page by remember { mutableStateOf((if (currentPage < pageCount) currentPage + 1 else 1).toString()) }
    var url by remember { mutableStateOf("") }
    val p = page.toIntOrNull()
    val ok = if (toPage) p != null && p in 1..pageCount else url.isNotBlank()
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("Crear enlace") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.selectable(toPage, onClick = { toPage = true })) {
                    RadioButton(selected = toPage, onClick = { toPage = true }); Text("A una página de este cuaderno")
                }
                if (toPage) OutlinedTextField(
                    value = page,
                    onValueChange = { page = it.filter(Char::isDigit).take(5) },
                    label = { Text("Página (1–$pageCount)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.selectable(!toPage, onClick = { toPage = false })) {
                    RadioButton(selected = !toPage, onClick = { toPage = false }); Text("A una dirección web")
                }
                if (!toPage) OutlinedTextField(
                    value = url,
                    onValueChange = { url = it.trim() },
                    label = { Text("https://…") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text("El enlace se sigue tocándolo con un dedo.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            DialogButton(enabled = ok, onClick = { if (toPage) onCreate(p, null) else onCreate(null, url) }) { Text("Crear") }
        },
        dismissButton = { DialogButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
