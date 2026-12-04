package cl.catalina.cuaderno.ui.canvas

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.ink.ShapeRenderer
import cl.catalina.cuaderno.ink.ToolDefaults
import cl.catalina.cuaderno.ink.model.LineStyle
import cl.catalina.cuaderno.ink.model.ShapeElement
import cl.catalina.cuaderno.ink.model.ShapeKind

/** Panel de la herramienta "línea divisoria": estilo, grosor y color. */
@Composable
fun LineOptionsPanel(
    tools: ToolState,
    onWidthChange: (Float) -> Unit,
    onColorChange: (Int) -> Unit,
    onPinFavorite: (Int) -> Unit,
    onStyleChange: (LineStyle) -> Unit,
    modifier: Modifier = Modifier,
    onAddFavorite: (() -> Unit)? = null,
) {
    StyleOptionsPanel(
        title = "Línea divisoria",
        preview = { m -> LinePreview(tools.line, tools.lineStyle, m) },
        style = tools.line,
        widthRange = ToolDefaults.lineWidthRange,
        palette = ToolDefaults.linePalette,
        favorites = tools.favorites,
        onWidthChange = onWidthChange,
        onColorChange = onColorChange,
        onPinFavorite = onPinFavorite,
        onAddFavorite = onAddFavorite,
        modifier = modifier,
    ) {
        Text("Estilo", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        val styles = LineStyle.entries
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            styles.forEachIndexed { i, st ->
                SegmentedButton(
                    selected = tools.lineStyle == st,
                    onClick = { onStyleChange(st) },
                    shape = SegmentedButtonDefaults.itemShape(i, styles.size),
                ) { Text(st.label) }
            }
        }
        Text(
            "Arrastra para trazar una línea recta; se endereza sola cerca de horizontal o vertical.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun LinePreview(style: ToolStyle, lineStyle: LineStyle, modifier: Modifier) {
    val paint = remember { Paint() }
    Canvas(modifier) {
        val unit = 1.5f * density
        val w = size.width / unit
        val h = size.height / unit
        val line = ShapeElement(ShapeKind.LINE, floatArrayOf(12f, h / 2, w - 12f, h / 2), style.color, style.width, lineStyle)
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            nc.save()
            nc.scale(unit, unit)
            ShapeRenderer.draw(nc, line, paint)
            nc.restore()
        }
    }
}
