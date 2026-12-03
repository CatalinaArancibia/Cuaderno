package cl.catalina.cuaderno.ui.canvas

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/**
 * Selector de color personalizado HSV hecho a mano (sin librerías):
 * un cuadro de saturación/brillo y una barra de tono. Toca o arrastra en cualquiera de los dos.
 */
@Composable
fun HsvColorPicker(initialColor: Int, onColorChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val hsv = remember { FloatArray(3).also { AndroidColor.colorToHSV(initialColor, it) } }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }

    fun emit() = onColorChange(AndroidColor.HSVToColor(floatArrayOf(hue, sat, value)))

    val shape = RoundedCornerShape(8.dp)
    Column(modifier) {
        // Cuadro saturación (horizontal) × brillo (vertical)
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(shape)
                .border(1.dp, Color(0x22000000), shape)
                .pointerInput(Unit) {
                    fun update(o: Offset) {
                        sat = (o.x / size.width).coerceIn(0f, 1f)
                        value = 1f - (o.y / size.height).coerceIn(0f, 1f)
                        emit()
                    }
                    detectTapGestures { update(it) }
                }
                .pointerInput(Unit) {
                    detectDragGestures(onDragStart = { o ->
                        sat = (o.x / size.width).coerceIn(0f, 1f)
                        value = 1f - (o.y / size.height).coerceIn(0f, 1f)
                        emit()
                    }) { change, _ ->
                        sat = (change.position.x / size.width).coerceIn(0f, 1f)
                        value = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                        emit()
                    }
                },
        ) {
            drawRect(Color.hsv(hue, 1f, 1f))
            drawRect(Brush.horizontalGradient(listOf(Color.White, Color.Transparent)))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val c = Offset(sat * size.width, (1f - value) * size.height)
            drawCircle(Color.White, 8.dp.toPx(), c, style = Stroke(3.dp.toPx()))
            drawCircle(Color.Black, 9.5f.dp.toPx(), c, style = Stroke(1.dp.toPx()))
        }
        Spacer(Modifier.height(10.dp))
        // Barra de tono
        val hues = remember { List(7) { Color.hsv(it * 60f % 360f, 1f, 1f) } }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(24.dp)
                .clip(shape)
                .pointerInput(Unit) {
                    detectTapGestures { o -> hue = (o.x / size.width).coerceIn(0f, 1f) * 359.9f; emit() }
                }
                .pointerInput(Unit) {
                    detectDragGestures(onDragStart = { o ->
                        hue = (o.x / size.width).coerceIn(0f, 1f) * 359.9f; emit()
                    }) { change, _ ->
                        hue = (change.position.x / size.width).coerceIn(0f, 1f) * 359.9f
                        emit()
                    }
                },
        ) {
            drawRect(Brush.horizontalGradient(hues))
            val x = hue / 360f * size.width
            drawRect(
                Color.White,
                topLeft = Offset(x - 2.dp.toPx(), 0f),
                size = androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height),
                style = Stroke(2.dp.toPx()),
            )
        }
    }
}
