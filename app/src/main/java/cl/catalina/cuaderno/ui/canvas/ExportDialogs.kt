package cl.catalina.cuaderno.ui.canvas

import cl.catalina.cuaderno.ui.theme.GlassDialog
import cl.catalina.cuaderno.ui.theme.DialogButton
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

private enum class PdfRange { ALL, CURRENT, CUSTOM }

/** Elegir qué páginas exportar a PDF: todas, la actual o un rango. */
@Composable
fun ExportPdfDialog(pageCount: Int, currentIndex: Int, onExport: (from: Int, to: Int) -> Unit, onDismiss: () -> Unit) {
    var range by remember { mutableStateOf(PdfRange.ALL) }
    var from by remember { mutableStateOf("1") }
    var to by remember { mutableStateOf(pageCount.toString()) }
    val f = from.toIntOrNull()
    val t = to.toIntOrNull()
    val customOk = f != null && t != null && f in 1..pageCount && t in f..pageCount
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exportar a PDF") },
        text = {
            Column {
                RangeOption("Todo el cuaderno ($pageCount páginas)", range == PdfRange.ALL) { range = PdfRange.ALL }
                RangeOption("Solo esta página (${currentIndex + 1})", range == PdfRange.CURRENT) { range = PdfRange.CURRENT }
                RangeOption("Rango de páginas", range == PdfRange.CUSTOM) { range = PdfRange.CUSTOM }
                if (range == PdfRange.CUSTOM) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NumberField(from, { from = it }, "Desde", Modifier.width(110.dp))
                        Spacer(Modifier.width(12.dp))
                        NumberField(to, { to = it }, "Hasta", Modifier.width(110.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Se guarda en Descargas/Cuaderno.")
            }
        },
        confirmButton = {
            DialogButton(
                enabled = range != PdfRange.CUSTOM || customOk,
                onClick = {
                    when (range) {
                        PdfRange.ALL -> onExport(0, pageCount - 1)
                        PdfRange.CURRENT -> onExport(currentIndex, currentIndex)
                        PdfRange.CUSTOM -> onExport(f!! - 1, t!! - 1)
                    }
                },
            ) { Text("Exportar") }
        },
        dismissButton = { DialogButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun RangeOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, onClick = onClick),
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label)
    }
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).take(5)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

/** Barra de progreso mientras se exporta, y el aviso de dónde quedó el archivo. */
@Composable
fun ExportStatus(state: ExportUi, onDismiss: () -> Unit) {
    when {
        state.running -> GlassDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("Exportando…") },
            text = {
                Column {
                    if (state.total > 0) {
                        LinearProgressIndicator(progress = { state.done.toFloat() / state.total }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        Text("Página ${state.done} de ${state.total}")
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            },
        )
        state.result != null || state.error != null -> GlassDialog(
            onDismissRequest = onDismiss,
            confirmButton = { DialogButton(onClick = onDismiss) { Text("Aceptar") } },
            title = { Text(if (state.error != null) "No se pudo exportar" else "Listo") },
            text = { Text(state.error ?: state.result.orEmpty()) },
        )
    }
}
