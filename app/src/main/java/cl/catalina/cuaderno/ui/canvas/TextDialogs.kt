package cl.catalina.cuaderno.ui.canvas

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Slider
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
import cl.catalina.cuaderno.ink.FontCatalog
import cl.catalina.cuaderno.ink.ToolDefaults
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** La fuente de la app como FontFamily de Compose (para mostrar los textos con su fuente). */
private val familyCache = HashMap<String, FontFamily>()
fun fontFamilyOf(key: String): FontFamily {
    val f: AppFont = FontCatalog.byKey(key)
    return familyCache.getOrPut(f.key) { FontFamily(Font(f.resId)) }
}

/** Fila deslizable de fuentes, cada una escrita con su propia letra. */
@Composable
fun FontChooser(selected: String, onSelect: (String) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        for (f in FontCatalog.fonts) {
            FilterChip(
                selected = f.key == selected,
                onClick = { onSelect(f.key) },
                label = { Text(f.displayName, fontFamily = fontFamilyOf(f.key), fontSize = 18.sp) },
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
    AlertDialog(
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
            TextButton(enabled = text.isNotBlank(), onClick = { onConfirm(text, font) }) { Text("Reemplazar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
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
    AlertDialog(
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
                Slider(value = size, onValueChange = { size = it }, valueRange = TEXT_SIZE_RANGE)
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
            TextButton(enabled = !isNew || text.isNotBlank(), onClick = { onSave(text, font, size, color) }) {
                Text(if (isNew) "Agregar" else "Guardar")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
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
    AlertDialog(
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
            TextButton(enabled = !downloading, onClick = onDownload) {
                Text(if (error != null) "Reintentar" else "Descargar")
            }
        },
        dismissButton = { TextButton(enabled = !downloading, onClick = onDismiss) { Text("Ahora no") } },
    )
}

/** Indicador "Reconociendo…" mientras ML Kit trabaja. */
@Composable
fun BusyPill(label: String, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(20.dp), tonalElevation = 3.dp, shadowElevation = 6.dp, modifier = modifier) {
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
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 6.dp,
        modifier = modifier,
    ) {
        Text(message, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
    }
}
