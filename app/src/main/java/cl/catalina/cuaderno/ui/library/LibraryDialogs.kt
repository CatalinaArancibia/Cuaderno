package cl.catalina.cuaderno.ui.library

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.SegmentedButton
import cl.catalina.cuaderno.ink.PaperColor
import cl.catalina.cuaderno.ink.AgendaLayout
import cl.catalina.cuaderno.data.AgendaGenerator
import cl.catalina.cuaderno.data.AgendaOptions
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

/** Imágenes propias de portada: importar con el Photo Picker y la galería "Mis imágenes". */
interface CoverImages {
    suspend fun import(uri: Uri): String?
    suspend fun saved(): List<String>
    /** Quita una imagen de la galería; false si algún cuaderno la usa. */
    suspend fun forget(name: String): Boolean
}

/** Selector de portada: vista previa, colores, patrones e imagen propia. */
@OptIn(ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CoverPicker(
    cover: Cover,
    onChange: (Cover) -> Unit,
    images: CoverImages,
) {
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    // Galería "Mis imágenes": todas las imágenes propias usadas alguna vez como portada.
    var saved by remember { mutableStateOf(emptyList<String>()) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) { saved = images.saved() }
    var forgetting by remember { mutableStateOf<String?>(null) }
    var inUse by remember { mutableStateOf(false) }
    // Photo Picker del sistema: no requiere permisos de almacenamiento.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                val name = images.import(uri)
                importing = false
                if (name != null) {
                    onChange(cover.copy(imageFile = name))
                    reload++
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
            // Colores lisos, pasteles y el arcoíris para un color propio.
            cl.catalina.cuaderno.ui.canvas.ColorChoices(
                colors = Cover.presetColors,
                selected = if (!cover.isImage && cover.pattern.classic) cover.color else null,
                onColor = { c ->
                    val p = if (cover.pattern.classic) cover.pattern else CoverPattern.NONE
                    onChange(Cover(c, p))
                },
            )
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
            Spacer(Modifier.height(10.dp))
            Text("Mis imágenes", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            if (saved.isEmpty()) {
                Text("Las imágenes que uses de portada quedan guardadas aquí.", style = MaterialTheme.typography.bodySmall, color = cl.catalina.cuaderno.ui.theme.Cuaderno.colors.inkMuted)
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (name in saved) {
                        val selected = cover.imageFile == name
                        Box(
                            Modifier
                                .size(width = 44.dp, height = 58.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .border(if (selected) 2.dp else 0.dp, if (selected) ring else Color.Transparent, RoundedCornerShape(6.dp))
                                .combinedClickable(
                                    onClickLabel = "Usar esta imagen",
                                    onLongClickLabel = "Quitar de mis imágenes",
                                    onLongClick = { forgetting = name; inUse = false },
                                ) { onChange(cover.copy(imageFile = name)) }
                                .padding(4.dp),
                        ) {
                            NotebookCover(cover.copy(imageFile = name), Modifier.fillMaxSize(), shadow = cl.catalina.cuaderno.ui.theme.Shadows.small)
                        }
                    }
                }
                Text("Mantén presionada una imagen para quitarla.", style = MaterialTheme.typography.bodySmall, color = cl.catalina.cuaderno.ui.theme.Cuaderno.colors.inkMuted)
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
    forgetting?.let { name ->
        GlassDialog(
            onDismissRequest = { forgetting = null },
            title = { Text("¿Quitar esta imagen?") },
            text = {
                Text(
                    if (inUse) "No se puede quitar: la usa un cuaderno como portada. Cámbiale la portada primero."
                    else "Se borra de \"Mis imágenes\". Ningún cuaderno la está usando.",
                )
            },
            confirmButton = {
                if (!inUse) DialogButton(onClick = {
                    scope.launch {
                        if (images.forget(name)) {
                            if (cover.imageFile == name) onChange(Cover.default)
                            forgetting = null
                            reload++
                        } else inUse = true
                    }
                }) { Text("Quitar") }
            },
            dismissButton = { DialogButton(onClick = { forgetting = null }) { Text(if (inUse) "Entendido" else "Cancelar") } },
        )
    }
}

/** Crear cuaderno: nombre, categoría y portada. */
@Composable
fun NewNotebookDialog(
    categories: List<CategoryEntity>,
    initialCategoryId: Long?,
    coverImages: CoverImages,
    onCreate: (name: String, categoryId: Long?, cover: Cover, paper: PaperSpec) -> Unit,
    onCreateAgenda: (name: String, categoryId: Long?, cover: Cover, paperColor: String, options: AgendaOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var agenda by remember { mutableStateOf(false) }
    val today = remember { java.time.LocalDate.now() }
    var options by remember { mutableStateOf(AgendaOptions(year = today.year, startMonth = today.monthValue)) }
    var categoryId by remember { mutableStateOf(initialCategoryId) }
    var cover by remember { mutableStateOf(Cover.default) }
    var paper by remember { mutableStateOf(PaperSpec()) }
    var categoryMenu by remember { mutableStateOf(false) }

    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nuevo cuaderno") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                androidx.compose.material3.SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("Cuaderno", "Agenda").forEachIndexed { i, label ->
                        SegmentedButton(
                            selected = agenda == (i == 1),
                            onClick = { agenda = i == 1 },
                            shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(i, 2),
                        ) { Text(label) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (agenda) "Nombre (opcional)" else "Nombre") },
                    placeholder = if (agenda) ({ Text("Agenda ${options.year}") }) else null,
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
                CoverPicker(cover, { cover = it }, coverImages)
                Spacer(Modifier.height(16.dp))
                if (agenda) {
                    AgendaOptionsPicker(options, { options = it }, paper.color) { paper = paper.copy(color = it) }
                } else {
                    Text("Hoja por defecto", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    PaperPicker(paper) { paper = it }
                }
            }
        },
        confirmButton = {
            DialogButton(
                enabled = if (agenda) options.anySection else name.isNotBlank(),
                onClick = {
                    if (agenda) onCreateAgenda(name.trim().ifEmpty { "Agenda ${options.year}" }, categoryId, cover, paper.color.name, options)
                    else onCreate(name.trim(), categoryId, cover, paper)
                },
            ) { Text("Crear") }
        },
        dismissButton = {
            DialogButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

/**
 * Opciones de la agenda: año, mes de inicio (cubre 12 meses), secciones, columna de horas,
 * acento de color por mes y color del papel.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AgendaOptionsPicker(
    o: AgendaOptions,
    onChange: (AgendaOptions) -> Unit,
    paperColor: PaperColor,
    onPaperColor: (PaperColor) -> Unit,
) {
    var monthMenu by remember { mutableStateOf(false) }
    Text("Año y mes de inicio", style = MaterialTheme.typography.titleSmall)
    Row(verticalAlignment = Alignment.CenterVertically) {
        cl.catalina.cuaderno.ui.theme.GlassIconButton(cl.catalina.cuaderno.ui.theme.Sym.chevronLeft, "Año anterior", { onChange(o.copy(year = o.year - 1)) })
        Text("${o.year}", style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
        cl.catalina.cuaderno.ui.theme.GlassIconButton(cl.catalina.cuaderno.ui.theme.Sym.chevronRight, "Año siguiente", { onChange(o.copy(year = o.year + 1)) })
        Spacer(Modifier.width(12.dp))
        Box {
            OutlinedButton(onClick = { monthMenu = true }) { Text(AgendaLayout.monthName(o.startMonth)) }
            DropdownMenu(expanded = monthMenu, onDismissRequest = { monthMenu = false }) {
                for (m in 1..12) DropdownMenuItem(text = { Text(AgendaLayout.monthName(m)) }, onClick = { onChange(o.copy(startMonth = m)); monthMenu = false })
            }
        }
    }
    val endMonth = (o.startMonth + 10) % 12 + 1
    val endYear = if (o.startMonth == 1) o.year else o.year + 1
    Text(
        "12 meses: de ${AgendaLayout.monthName(o.startMonth).lowercase()} ${o.year} a ${AgendaLayout.monthName(endMonth).lowercase()} $endYear.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(12.dp))
    Text("Secciones", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(o.yearly, { onChange(o.copy(yearly = !o.yearly)) }, { Text("Índice anual") })
        FilterChip(o.monthly, { onChange(o.copy(monthly = !o.monthly)) }, { Text("Mensual") })
        FilterChip(o.weekly, { onChange(o.copy(weekly = !o.weekly)) }, { Text("Semanal") })
        FilterChip(o.daily, { onChange(o.copy(daily = !o.daily)) }, { Text("Diaria") })
    }
    if (!o.anySection) {
        Text("Elige al menos una sección.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    Spacer(Modifier.height(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(o.hours, { onChange(o.copy(hours = !o.hours)) }, { Text("Columna de horas") }, enabled = o.daily)
        FilterChip(o.accents, { onChange(o.copy(accents = !o.accents)) }, { Text("Color por mes") })
    }
    Spacer(Modifier.height(8.dp))
    Text("Papel", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (c in PaperColor.entries) FilterChip(paperColor == c, { onPaperColor(c) }, { Text(c.label) })
    }
    val pages = remember(o) { AgendaGenerator.pages(0, o, 0).size }
    Text(
        "Se crearán $pages páginas, con un marcador por mes. Tocar un día del mes lleva a su página; \"‹ Mes\" vuelve.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Cambiar la portada de un cuaderno existente. */
@Composable
fun CoverDialog(
    initial: Cover,
    coverImages: CoverImages,
    onSave: (Cover) -> Unit,
    onDismiss: () -> Unit,
) {
    var cover by remember { mutableStateOf(initial) }
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("Portada") },
        text = { CoverPicker(cover, { cover = it }, coverImages) },
        confirmButton = {
            DialogButton(onClick = { onSave(cover) }) { Text("Guardar") }
        },
        dismissButton = {
            DialogButton(onClick = onDismiss) { Text("Cancelar") }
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
