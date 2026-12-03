package cl.catalina.cuaderno.ui.canvas

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import cl.catalina.cuaderno.ink.StrokeRenderer
import cl.catalina.cuaderno.ink.model.StrokePoint
import cl.catalina.cuaderno.ink.model.StrokeStyle
import kotlin.math.PI
import kotlin.math.sin

/**
 * Vista previa de un trazo de ejemplo (una "S" con presión variable), dibujada con el mismo
 * StrokeRenderer que el lienzo. Se usa junto al slider de grosor.
 */
@Composable
fun StrokePreview(style: StrokeStyle, modifier: Modifier = Modifier) {
    val paint = remember { Paint() }
    Canvas(modifier) {
        val unit = 1.5f * density // píxeles por punto de página (aprox. el zoom normal en la tablet)
        val w = size.width / unit
        val h = size.height / unit
        val margin = style.width.coerceAtLeast(4f)
        val n = 60
        val points = List(n) { i ->
            val t = i / (n - 1f)
            StrokePoint(
                x = margin + t * (w - 2 * margin),
                y = h / 2f + sin(t * 2 * PI).toFloat() * (h / 2f - margin) * 0.7f,
                pressure = 0.25f + 0.75f * sin(t * PI).toFloat(),
                timeMs = i * 8L,
                tilt = 0f,
                orientation = 0f,
            )
        }
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            nc.save()
            nc.scale(unit, unit)
            StrokeRenderer.drawPoints(nc, points, style, paint)
            nc.restore()
        }
    }
}
