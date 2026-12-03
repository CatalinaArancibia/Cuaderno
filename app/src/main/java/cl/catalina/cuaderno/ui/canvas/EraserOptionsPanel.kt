package cl.catalina.cuaderno.ui.canvas

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.ink.EraserMode
import cl.catalina.cuaderno.ink.ToolDefaults
import kotlin.math.roundToInt

/** Panel del borrador: modo (círculo o lazo) y tamaño del círculo con vista previa. */
@Composable
fun EraserOptionsPanel(
    tools: ToolState,
    onModeChange: (EraserMode) -> Unit,
    onSizeChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.width(320.dp),
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Borrador", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            val modes = listOf(EraserMode.CIRCLE to "Círculo", EraserMode.LASSO to "Lazo")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                modes.forEachIndexed { i, (mode, label) ->
                    SegmentedButton(
                        selected = tools.eraserMode == mode,
                        onClick = { onModeChange(mode) },
                        shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                    ) { Text(label) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (tools.eraserMode == EraserMode.CIRCLE)
                    "Borra completo todo trazo que toque el círculo."
                else
                    "Dibuja un contorno: se borra lo que quede dentro al levantar el lápiz.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (tools.eraserMode == EraserMode.CIRCLE) {
                Spacer(Modifier.height(12.dp))
                Text("Tamaño: ${tools.eraserSizeDp.roundToInt()} dp", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = tools.eraserSizeDp,
                    onValueChange = onSizeChange,
                    valueRange = ToolDefaults.eraserSizeRange,
                )
                Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(tools.eraserSizeDp.dp)
                            .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    )
                }
            }
            Text(
                "Atajo: mantén el botón lateral del lápiz para borrar sin cambiar de herramienta.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
