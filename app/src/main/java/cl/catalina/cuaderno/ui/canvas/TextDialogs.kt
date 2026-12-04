package cl.catalina.cuaderno.ui.canvas

import cl.catalina.cuaderno.ui.theme.GlassSlider
import cl.catalina.cuaderno.ui.theme.GlassDialog
import cl.catalina.cuaderno.ui.theme.DialogButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cl.catalina.cuaderno.ink.AppFont
import cl.catalina.cuaderno.ink.FontGroup
import cl.catalina.cuaderno.ui.theme.Cuaderno
import cl.catalina.cuaderno.ui.theme.Palette
import cl.catalina.cuaderno.ui.theme.Radii
import cl.catalina.cuaderno.ui.theme.Sizes
import cl.catalina.cuaderno.ui.theme.Spacing
import cl.catalina.cuaderno.ui.theme.Sym
import cl.catalina.cuaderno.ui.theme.SymbolIcon
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import cl.catalina.cuaderno.ink.FontCatalog
import cl.catalina.cuaderno.ink.ToolDefaults
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** La fuente como FontFamily de Compose (para mostrar los textos con su fuente). */
fun fontFamilyOf(key: String): FontFamily = FontFamily(FontCatalog.typeface(key))

/**
 * Selector de fuentes: cada una escrita con su propia letra, agrupadas en Favoritas,
 * Manuscritas, Caligráficas, Simples y Mis fuentes. La estrella marca o quita una favorita.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FontChooser(selected: String, onSelect: (String) -> Unit) {
    val c = Cuaderno.colors
    val favorites = FontCatalog.favorites
    val all = FontCatalog.fonts
    val sections = buildList {
        val fav = all.filter { it.key in favorites }
        if (fav.isNotEmpty()) add("Favoritas" to fav)
        for (g in FontGroup.entries) {
            val list = all.filter { it.group == g && it.key !in favorites }
            if (list.isNotEmpty()) add(g.label to list)
        }
    }
    Column {
        for ((title, list) in sections) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = c.inkMuted, modifier = Modifier.padding(top = Spacing.s, bottom = Spacing.xs))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                for (f in list) FontItem(f, f.key == selected, f.key in favorites, { onSelect(f.key) }, { FontCatalog.toggleFavorite(f.key) })
            }
        }
    }
}

@Composable
private fun FontItem(font: AppFont, selected: Boolean, favorite: Boolean, onClick: () -> Unit, onToggleFavorite: () -> Unit) {
    val c = Cuaderno.colors
    val shape = RoundedCornerShape(Radii.small)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .heightIn(min = Sizes.touch)
            .clip(shape)
            .background(if (selected) c.accentSoft else c.glass)
            .border(Sizes.border, if (selected) c.accent else c.divider, shape)
            .clickable(onClickLabel = "Usar ${font.displayName}", onClick = onClick)
            .padding(start = Spacing.m),
    ) {
        Text(font.displayName, fontFamily = fontFamilyOf(font.key), fontSize = 20.sp, color = c.ink, maxLines = 1)
        Box(
            Modifier
                .size(Sizes.touch)
                .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onToggleFavorite),
            contentAlignment = Alignment.Center,
        ) {
            SymbolIcon(
                Sym.star,
                if (favorite) "Quitar ${font.displayName} de favoritas" else "Marcar ${font.displayName} como favorita",
                size = Sizes.iconSmall,
                tint = if (favorite) Palette.bookmarkTerracotta else c.inkFaint,
                filled = favorite,
            )
        }
    }
}

/** Elegir entre las alternativas de reconocimiento, corregir el texto y elegir la fuente. */
@Composable
fun ConvertTextDialog(
    alternatives: List<String>,
    initialFont: String,
    onConfirm: (text: String, font: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(alternatives.first()) }
    var font by remember { mutableStateOf(initialFont) }
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("Convertir a texto") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Alternativas", style = MaterialTheme.typography.labelLarge)
                for (alt in alternatives) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { text = alt },
                    ) {
                        RadioButton(selected = text == alt, onClick = { text = alt })
                        Text(alt, fontFamily = fontFamilyOf(font), fontSize = 22.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Texto (puedes corregirlo)") },
                    textStyle = TextStyle(fontFamily = fontFamilyOf(font), fontSize = 22.sp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Text("Fuente", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                FontChooser(font) { font = it }
            }
        },
        confirmButton = {
            DialogButton(enabled = text.isNotBlank(), onClick = { onConfirm(text, font) }) { Text("Reemplazar") }
        },
        dismissButton = { DialogButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Editar un bloque de texto: contenido, fuente, tamaño y color. Vaciarlo lo elimina. */
@Composable
fun TextEditDialog(
    /** true = texto nuevo escrito con el teclado (cambia el título y el aviso). */
    isNew: Boolean = false,
    initialText: String,
    initialFont: String,
    initialSize: Float,
    initialColor: Int,
    onSave: (text: String, font: String, size: Float, color: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initialText) }
    var font by remember { mutableStateOf(initialFont) }
    var size by remember { mutableStateOf(initialSize.coerceIn(TEXT_SIZE_RANGE)) }
    var color by remember { mutableStateOf(initialColor) }
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Nuevo texto" else "Editar texto") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val focus = remember { FocusRequester() }
                // Al crear un texto, el teclado se abre de inmediato.
                if (isNew) LaunchedEffect(Unit) { focus.requestFocus() }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = if (isNew) ({ Text("Escribe aquí") }) else null,
                    textStyle = TextStyle(fontFamily = fontFamilyOf(font), fontSize = 22.sp, color = Color(color)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 96.dp)
                        .focusRequester(focus),
                )
                Spacer(Modifier.height(12.dp))
                Text("Fuente", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                FontChooser(font) { font = it }
                Spacer(Modifier.height(12.dp))
                Text("Tamaño: ${size.roundToInt()} pt", style = MaterialTheme.typography.labelLarge)
                GlassSlider(value = size, onValueChange = { size = it }, valueRange = TEXT_SIZE_RANGE)
                Text("Color", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                for (row in ToolDefaults.linePalette.chunked(5)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                        for (c in row) ColorSwatch(color = c, selected = c == color, onClick = { color = c }, size = 30.dp)
                    }
                }
                if (!isNew) Text(
                    "Si dejas el texto vacío, el bloque se elimina.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            DialogButton(enabled = !isNew || text.isNotBlank(), onClick = { onSave(text, font, size, color) }) {
                Text(if (isNew) "Agregar" else "Guardar")
            }
        },
        dismissButton = { DialogButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

private val TEXT_SIZE_RANGE = 6f..96f

/** Aviso antes de descargar el modelo de español, con barra de progreso mientras baja. */
@Composable
fun ModelDownloadDialog(
    downloading: Boolean,
    error: String?,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    GlassDialog(
        onDismissRequest = { if (!downloading) onDismiss() },
        title = { Text("Reconocimiento de escritura") },
        text = {
            Column {
                Text(
                    "Para convertir tu letra en texto, la app necesita descargar una sola vez el modelo de " +
                        "español de ML Kit (unos 20 MB). Después funciona sin internet y tu escritura nunca sale de la tablet.",
                )
                if (downloading) {
                    Spacer(Modifier.height(16.dp))
                    Text("Descargando…", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    // ML Kit no informa el porcentaje: la barra es indeterminada.
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                if (error != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(error, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            DialogButton(enabled = !downloading, onClick = onDownload) {
                Text(if (error != null) "Reintentar" else "Descargar")
            }
        },
        dismissButton = { DialogButton(enabled = !downloading, onClick = onDismiss) { Text("Ahora no") } },
    )
}

/** Indicador "Reconociendo…" mientras ML Kit trabaja. */
@Composable
fun BusyPill(label: String, modifier: Modifier = Modifier) {
    GlassPanel("aviso-ocupado", modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.width(18.dp).height(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(label)
        }
    }
}

/** Mensaje breve que desaparece solo. */
@Composable
fun MessagePill(message: String, onTimeout: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(message) {
        delay(2500)
        onTimeout()
    }
    GlassPanel("aviso", modifier) {
        Text(message, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
    }
}
