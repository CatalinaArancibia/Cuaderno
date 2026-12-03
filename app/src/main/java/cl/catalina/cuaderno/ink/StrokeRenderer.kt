package cl.catalina.cuaderno.ink

import android.graphics.Canvas
import android.graphics.Paint
import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.StrokePoint

/**
 * Dibuja trazos sobre un Canvas que ya tiene aplicada la transformación página → pantalla.
 * La misma función se usa para el trazo en curso y para la caché, así se ven idénticos.
 */
object StrokeRenderer {

    /** Bolígrafo: grosor casi constante, entre 80 % y 120 % del base según la presión. */
    private fun ballpointWidth(base: Float, pressure: Float) = base * (0.8f + 0.4f * pressure)

    fun draw(canvas: Canvas, stroke: Stroke, paint: Paint) =
        drawPoints(canvas, stroke.points, stroke.tool, stroke.color, stroke.baseWidth, paint)

    fun drawPoints(
        canvas: Canvas,
        points: List<StrokePoint>,
        tool: InkTool,
        color: Int,
        baseWidth: Float,
        paint: Paint,
    ) {
        if (points.isEmpty()) return
        paint.color = color
        paint.isAntiAlias = true
        when (tool) {
            InkTool.BALLPOINT -> {
                if (points.size == 1) {
                    val p = points[0]
                    paint.style = Paint.Style.FILL
                    canvas.drawCircle(p.x, p.y, ballpointWidth(baseWidth, p.pressure) / 2f, paint)
                    return
                }
                // Cada segmento es una línea con extremos redondos; al solaparse forman un trazo
                // continuo cuyo grosor sigue la presión punto a punto.
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                var prev = points[0]
                var prevW = ballpointWidth(baseWidth, prev.pressure)
                for (i in 1 until points.size) {
                    val p = points[i]
                    val w = ballpointWidth(baseWidth, p.pressure)
                    paint.strokeWidth = (prevW + w) / 2f
                    canvas.drawLine(prev.x, prev.y, p.x, p.y, paint)
                    prev = p
                    prevW = w
                }
            }
        }
    }
}
