package cl.catalina.cuaderno.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Slider fino del diseño (input.glass-range): pista de 5 dp rgba(28,28,24,.12) y botón blanco
 * de 18 dp con borde y sombra suave. Se toca y arrastra en una franja de 44 dp de alto.
 * [steps] = cantidad de valores intermedios (0 = continuo), como en el Slider de Material.
 */
@Composable
fun GlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    contentDescription: String? = null,
) {
    val c = Cuaderno.colors
    val change by rememberUpdatedState(onValueChange)
    val track = if (c.isDark) Color.White.copy(alpha = 0.16f) else Palette.inkLine(0.12f)
    val thumbBorder = Palette.inkLine(0.14f)
    val thumbShadow = Palette.inkLine(0.18f).toArgb()
    val min = valueRange.start
    val max = valueRange.endInclusive

    fun valueAt(x: Float, width: Float, thumb: Float): Float {
        val f = ((x - thumb / 2f) / (width - thumb)).coerceIn(0f, 1f)
        var v = min + f * (max - min)
        if (steps > 0) {
            val stepSize = (max - min) / (steps + 1)
            v = min + ((v - min) / stepSize).roundToInt() * stepSize
        }
        return v
    }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(Sizes.touch)
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
                progressBarRangeInfo = ProgressBarRangeInfo(value, valueRange, steps)
                setProgress { v -> change(v.coerceIn(min, max)); true }
            }
            .pointerInput(valueRange, steps) {
                val thumb = 18.dp.toPx()
                detectTapGestures { change(valueAt(it.x, size.width.toFloat(), thumb)) }
            }
            .pointerInput(valueRange, steps) {
                val thumb = 18.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { change(valueAt(it.x, size.width.toFloat(), thumb)) },
                ) { ch, _ ->
                    ch.consume()
                    change(valueAt(ch.position.x, size.width.toFloat(), thumb))
                }
            },
    ) {
        val thumb = 18.dp.toPx()
        val h = 5.dp.toPx()
        val cy = size.height / 2f
        drawRoundRect(track, Offset(0f, cy - h / 2f), Size(size.width, h), CornerRadius(h / 2f))
        val f = if (max > min) ((value - min) / (max - min)).coerceIn(0f, 1f) else 0f
        val cx = thumb / 2f + f * (size.width - thumb)
        // Sombra 0 2 6 rgba(28,28,24,.18) del botón.
        drawIntoCanvas { canvas ->
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                setShadowLayer(6.dp.toPx() * 0.866f, 0f, 2.dp.toPx(), thumbShadow)
            }
            canvas.nativeCanvas.drawCircle(cx, cy, thumb / 2f, p)
        }
        drawCircle(Color.White, thumb / 2f, Offset(cx, cy))
        drawCircle(thumbBorder, thumb / 2f - 0.5.dp.toPx(), Offset(cx, cy), style = Stroke(1.dp.toPx()))
    }
}
