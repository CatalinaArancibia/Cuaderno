package cl.catalina.cuaderno.ui.canvas

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import cl.catalina.cuaderno.ink.ToolDefaults
import cl.catalina.cuaderno.ui.theme.Spacing

/**
 * Selección de color común a toda la app: los colores dados, la fila de pasteles
 * ([ToolDefaults.pastelPalette]) y al final el círculo arcoíris, que abre debajo el selector
 * de color personalizado. Se usa en los paneles de herramientas, el menú de selección,
 * los textos, los marcadores y las portadas.
 *
 * @param selected color actual (se compara sin el alfa), o null si no hay uno elegido.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorChoices(
    colors: List<Int>,
    selected: Int?,
    onColor: (Int) -> Unit,
    modifier: Modifier = Modifier,
    pastels: Boolean = true,
) {
    var custom by remember { mutableStateOf(false) }
    val all = remember(colors, pastels) {
        (colors + if (pastels) ToolDefaults.pastelPalette else emptyList()).distinctBy { it and 0xFFFFFF }
    }
    Column(modifier) {
        FlowRow(Modifier.fillMaxWidth()) {
            for (col in all) {
                FavoriteDot(
                    color = Color(col),
                    selected = selected != null && (col and 0xFFFFFF) == (selected and 0xFFFFFF),
                    description = "Color",
                    onClick = { onColor(col) },
                    onLongClick = {},
                )
            }
            RainbowDot { custom = !custom }
        }
        AnimatedVisibility(custom) {
            Column {
                Spacer(Modifier.height(Spacing.s))
                // Al abrirse parte del color actual; cada cambio se aplica al instante.
                HsvColorPicker(initialColor = selected ?: all.first(), onColorChange = onColor)
            }
        }
    }
}
