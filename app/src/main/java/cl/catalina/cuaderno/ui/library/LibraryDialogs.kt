package cl.catalina.cuaderno.ui.library

import cl.catalina.cuaderno.ui.theme.GlassDialog
import cl.catalina.cuaderno.ui.theme.DialogButton
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.data.Cover
import cl.catalina.cuaderno.data.CoverPattern
import cl.catalina.cuaderno.data.db.CategoryEntity
import cl.catalina.cuaderno.ink.PaperSpec
import cl.catalina.cuaderno.ui.canvas.PaperPicker
import kotlinx.coroutines.launch

/** Diálogo con un campo de texto (crear/renombrar). */
@Composable
fun TextInputDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    placeholder: String = "",
) {
    var text by remember { mutableStateOf(initial) }
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                placeholder = { Text(placeholder) },
            )
        },
        confirmButton = {
            DialogButton(enabled = text.isNotBlank(), onClick = { onConfirm(text.trim()) }) { Text(confirmLabel) }
        },
        dismissButton = { DialogButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun ConfirmDialog(title: String, message: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { DialogButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { DialogButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/**
 * Lleva la cuenta de las imágenes que se importan mientras el diálogo está abierto, para borrar
 * las que al final no se usan.
 */
private class CoverImageSession {
    val imported = mutableStateListOf<String>()
    fun unused(chosen: Cover) = imported.filter { it != chosen.imageFile }
}

/** Selector de portada: vista previa, colores, patrones e imagen propia. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CoverPicker(
    cover: Cover,
    onChange: (Cover) -> Unit,
    session: CoverImageSession,
    importImage: suspend (Uri) -> String?,
) {
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    // Photo Picker del sistema: no requiere permisos de almacenamiento.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                val name = importImage(uri)
                importing = false
                if (name != null) {
                    session.imported += name
                    onChange(cover.copy(imageFile = name))
                }
            }
        }
    }
    val ring = cl.catalina.cuaderno.ui.theme.Cuaderno.colors.ink
    Row {
        NotebookCover(cover, Modifier.size(width = 96.dp, height = 136.dp))
        Spacer(Modifier.width(16.dp))
        Column {
            Text("Diseños", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (d in Cover.designs) {
                    val selected = !cover.isImage && d.color == cover.color && d.pattern == cover.pattern
                    Box(
                        Modifier
                            .size(width = 44.dp, height = 58.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .border(if (selected) 2.dp else 0.dp, if (selected) ring else Color.Transparent, RoundedCornerShape(6.dp))
                            .clickable(onClickLabel = "Usar esta portada") { onChange(d) }
                            .padding(4.dp),
                    ) {
                        NotebookCover(d, Modifier.fillMaxSize(), shadow = cl.catalina.cuaderno.ui.theme.Shadows.small)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Clásicas", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in Cover.presetColors) {
                    val selected = !cover.isImage && c == cover.color && cover.pattern.classic
                    Box(
                        Modifier
                            .size(30.dp)
                            .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, CircleShape)
                            .padding(if (selected) 4.dp else 0.dp)
                            .clip(CircleShape)
                            .background(Color(c))
                            .clickable {
                                val p = if (cover.pattern.classic) cover.pattern else CoverPattern.NONE
                                onChange(Cover(c, p))
                            },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (p in CoverPattern.entries.filter { it.classic }) {
                    FilterChip(
                        selected = !cover.isImage && cover.pattern == p,
                        onClick = { onChange(cover.copy(pattern = p, imageFile = null)) },
                        label = { Text(p.label) },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            OutlinedButton(
                enabled = !importing,
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            ) {
                Text(if (importing) "Copiando imagen…" else "Usar una imagen propia…")
            }
        }
    }
}

/** Crear cuaderno: nombre, categoría y portada. */
@Composable
fun NewNotebookDialog(
    categories: List<CategoryEntity>,
    initialCategoryId: Long?,
    importImage: suspend (Uri) -> String?,
    discardImages: (Collection<String>) -> Unit,
    onCreate: (name: String, categoryId: Long?, cover: Cover, paper: PaperSpec) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var categoryId by remember { mutableStateOf(initialCategoryId) }
    var cover by remember { mutableStateOf(Cover.default) }
    var paper by remember { mutableStateOf(PaperSpec()) }
    val session = remember { CoverImageSession() }
    var categoryMenu by remember { mutableStateOf(false) }

    GlassDialog(
        onDismissRequest = { discardImages(session.imported); onDismiss() },
        title = { Text("Nuevo cuaderno") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Text("Categoría", style = MaterialTheme.typography.labelLarge)
                Box {
                    OutlinedButton(onClick = { categoryMenu = true }) {
                        Text(categories.firstOrNull { it.id == categoryId }?.name ?: "Sin categoría")
                    }
                    DropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                        for (c in categories) {
                            DropdownMenuItem(text = { Text(c.name) }, onClick = { categoryId = c.id; categoryMenu = false })
                        }
                        DropdownMenuItem(text = { Text("Sin categoría") }, onClick = { categoryId = null; categoryMenu = false })
                    }
                }
                Spacer(Modifier.height(12.dp))
                CoverPicker(cover, { cover = it }, session, importImage)
                Spacer(Modifier.height(16.dp))
                Text("Hoja por defecto", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                PaperPicker(paper) { paper = it }
            }
        },
        confirmButton = {
            DialogButton(
                enabled = name.isNotBlank(),
                onClick = {
                    discardImages(session.unused(cover))
                    onCreate(name.trim(), categoryId, cover, paper)
                },
            ) { Text("Crear") }
        },
        dismissButton = {
            DialogButton(onClick = { discardImages(session.imported); onDismiss() }) { Text("Cancelar") }
        },
    )
}

/** Cambiar la portada de un cuaderno existente. */
@Composable
fun CoverDialog(
    initial: Cover,
    importImage: suspend (Uri) -> String?,
    discardImages: (Collection<String>) -> Unit,
    onSave: (Cover) -> Unit,
    onDismiss: () -> Unit,
) {
    var cover by remember { mutableStateOf(initial) }
    val session = remember { CoverImageSession() }
    GlassDialog(
        onDismissRequest = { discardImages(session.imported); onDismiss() },
        title = { Text("Portada") },
        text = { CoverPicker(cover, { cover = it }, session, importImage) },
        confirmButton = {
            DialogButton(onClick = { discardImages(session.unused(cover)); onSave(cover) }) { Text("Guardar") }
        },
        dismissButton = {
            DialogButton(onClick = { discardImages(session.imported); onDismiss() }) { Text("Cancelar") }
        },
    )
}

/** Mover un cuaderno a otra categoría. */
@Composable
fun MoveNotebookDialog(
    categories: List<CategoryEntity>,
    currentCategoryId: Long?,
    onMove: (Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember { mutableStateOf(currentCategoryId) }
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mover a…") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val options = categories.map { it.id as Long? to it.name } + (null to "Sin categoría")
                for ((id, label) in options) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = id },
                    ) {
                        RadioButton(selected = selected == id, onClick = { selected = id })
                        Text(label)
                    }
                }
            }
        },
        confirmButton = { DialogButton(onClick = { onMove(selected) }) { Text("Mover") } },
        dismissButton = { DialogButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
