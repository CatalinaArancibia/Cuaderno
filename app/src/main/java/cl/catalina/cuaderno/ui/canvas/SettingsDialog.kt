package cl.catalina.cuaderno.ui.canvas

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.ink.ToolDefaults
import kotlin.math.roundToInt

/** Ajustes de escritura. Más adelante se convertirá en una pantalla de ajustes completa. */
@Composable
fun SettingsDialog(
    tools: ToolState,
    onSmoothingChange: (Int) -> Unit,
    onAllowFingerChange: (Boolean) -> Unit,
    onShapesChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajustes") },
        text = {
            Column {
                Text(
                    "Suavizado del trazo: " + if (tools.smoothing == 0) "desactivado" else "${tools.smoothing}",
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = tools.smoothing.toFloat(),
                    onValueChange = { onSmoothingChange(it.roundToInt()) },
                    valueRange = 0f..ToolDefaults.MAX_SMOOTHING.toFloat(),
                    steps = ToolDefaults.MAX_SMOOTHING - 1,
                )
                Text(
                    "Redondea pequeños temblores. Valores altos hacen que la tinta siga al lápiz con un leve retraso.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Permitir dibujar con el dedo", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "Para usar la app sin lápiz. Cuando el lápiz está cerca, los dedos se siguen ignorando.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = tools.allowFingerDrawing, onCheckedChange = onAllowFingerChange)
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Figuras perfectas", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "Dibuja un círculo, rectángulo, triángulo, línea o flecha y mantén el lápiz quieto medio segundo al final.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = tools.shapesEnabled, onCheckedChange = onShapesChange)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Listo") } },
    )
}
