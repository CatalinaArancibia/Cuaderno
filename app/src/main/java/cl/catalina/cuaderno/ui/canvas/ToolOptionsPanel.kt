package cl.catalina.cuaderno.ui.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.ink.ToolDefaults
import cl.catalina.cuaderno.ink.model.InkTool
import java.util.Locale
import kotlin.math.roundToInt

/** Panel de la herramienta de tinta actual (con el ángulo de la punta para la pluma). */
@Composable
fun ToolOptionsPanel(
    tools: ToolState,
    onWidthChange: (Float) -> Unit,
    onColorChange: (Int) -> Unit,
    onPinFavorite: (Int) -> Unit,
    onNibAngleChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tool = tools.currentTool
    StyleOptionsPanel(
        title = ToolDefaults.displayName(tool),
        preview = { m -> StrokePreview(style = tools.currentStrokeStyle, modifier = m) },
        style = tools.styleOf(tool),
        widthRange = ToolDefaults.widthRange(tool),
        palette = ToolDefaults.palette(tool),
        favorites = tools.favorites,
        onWidthChange = onWidthChange,
        onColorChange = onColorChange,
        onPinFavorite = onPinFavorite,
        modifier = modifier,
    ) {
        if (tool == InkTool.FOUNTAIN) {
            Text(
                "Ángulo de la punta: ${tools.nibAngleDeg.roundToInt()}°",
                style = MaterialTheme.typography.labelLarge,
            )
            Slider(
                value = tools.nibAngleDeg,
                onValueChange = onNibAngleChange,
                valueRange = 0f..180f,
            )
        }
    }
}

/**
 * Panel genérico de estilo: vista previa, grosor, opciones extra, paleta, favoritos y color
 * personalizado. Lo usan la tinta y la línea divisoria.
 */
@Composable
fun StyleOptionsPanel(
    title: String,
    preview: @Composable (Modifier) -> Unit,
    style: ToolStyle,
    widthRange: ClosedFloatingPointRange<Float>,
    palette: List<Int>,
    favorites: List<Int>,
    onWidthChange: (Float) -> Unit,
    onColorChange: (Int) -> Unit,
    onPinFavorite: (Int) -> Unit,
    modifier: Modifier = Modifier,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    var showCustom by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.width(340.dp),
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            preview(
                Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .border(1.dp, Color(0x1F000000), RoundedCornerShape(12.dp)),
            )

            Spacer(Modifier.height(12.dp))
            Text(
                String.format(Locale.getDefault(), "Grosor: %.1f pt", style.width),
                style = MaterialTheme.typography.labelLarge,
            )
            Slider(value = style.width, onValueChange = onWidthChange, valueRange = widthRange)

            extra()

            Spacer(Modifier.height(4.dp))
            Text("Colores", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            for (row in palette.chunked(5)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                    for (c in row) {
                        ColorSwatch(color = c, selected = c == style.color, onClick = { onColorChange(c) })
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Text("Favoritos", style = MaterialTheme.typography.labelLarge)
            Text(
                "Toca para usar · mantén presionado para fijar el color actual",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                favorites.forEachIndexed { slot, c ->
                    ColorSwatch(
                        color = c,
                        selected = c == style.color,
                        onClick = { onColorChange(c) },
                        onLongClick = { onPinFavorite(slot) },
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            TextButton(onClick = { showCustom = !showCustom }) {
                Text(if (showCustom) "Ocultar color personalizado" else "Color personalizado…")
            }
            if (showCustom) {
                HsvColorPicker(initialColor = style.color, onColorChange = onColorChange)
            }
        }
    }
}

/** Círculo de color. Con [onLongClick] admite mantener presionado. */
@Composable
fun ColorSwatch(
    color: Int,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    size: Dp = 34.dp,
) {
    val ring = if (selected) MaterialTheme.colorScheme.primary else Color(0x33000000)
    Box(
        Modifier
            .size(size)
            .border(if (selected) 3.dp else 1.dp, ring, CircleShape)
            .padding(if (selected) 5.dp else 2.dp)
            .clip(CircleShape)
            .background(Color(color))
            .pointerInput(onClick, onLongClick) {
                detectTapGestures(
                    onTap = { onClick() },
                    onLongPress = onLongClick?.let { { _ -> it() } },
                )
            },
        contentAlignment = Alignment.Center,
    ) {}
}
