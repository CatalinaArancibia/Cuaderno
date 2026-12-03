package cl.catalina.cuaderno.ink

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import cl.catalina.cuaderno.ink.model.LineStyle
import cl.catalina.cuaderno.ink.model.PageElement
import cl.catalina.cuaderno.ink.model.ShapeElement
import cl.catalina.cuaderno.ink.model.ShapeKind
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.TextElement

/** Dibuja figuras limpias y líneas divisorias, en coordenadas de página. */
object ShapeRenderer {

    private val path = Path()

    fun draw(canvas: Canvas, s: ShapeElement, paint: Paint) {
        buildPath(s)
        paint.reset()
        paint.isAntiAlias = true
        s.fillColor?.let {
            paint.style = Paint.Style.FILL
            paint.color = it
            canvas.drawPath(path, paint)
        }
        paint.color = s.color
        if (s.highlighter) paint.alpha = (ToolDefaults.HIGHLIGHTER_ALPHA * 255).toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s.width
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeCap = if (s.highlighter) Paint.Cap.SQUARE else Paint.Cap.ROUND
        paint.pathEffect = when (s.lineStyle) {
            LineStyle.SOLID -> null
            // Trazos de largo 0 con extremo redondo = puntos perfectos.
            LineStyle.DOTTED -> DashPathEffect(floatArrayOf(0f, s.width * 2.4f), 0f)
            LineStyle.DASHED -> DashPathEffect(floatArrayOf(s.width * 4f, s.width * 2.8f), 0f)
        }
        canvas.drawPath(path, paint)
    }

    private fun buildPath(s: ShapeElement) {
        val g = s.geometry
        path.reset()
        when (s.kind) {
            ShapeKind.LINE -> {
                path.moveTo(g[0], g[1]); path.lineTo(g[2], g[3])
            }
            ShapeKind.ARROW -> {
                path.moveTo(g[0], g[1]); path.lineTo(g[2], g[3])
                val h = ShapeElement.arrowHead(g[0], g[1], g[2], g[3], s.width)
                path.moveTo(h[0], h[1]); path.lineTo(g[2], g[3]); path.lineTo(h[2], h[3])
            }
            ShapeKind.ELLIPSE -> {
                val n = 72
                for (i in 0..n) {
                    val (x, y) = ShapeElement.ellipsePoint(g, 2 * Math.PI * i / n)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }
            ShapeKind.TRIANGLE, ShapeKind.RECTANGLE -> {
                path.moveTo(g[0], g[1])
                var i = 2
                while (i < g.size) { path.lineTo(g[i], g[i + 1]); i += 2 }
                path.close()
            }
        }
    }
}

/** Dibuja cualquier elemento de página eligiendo el renderizador adecuado. */
object ElementRenderer {
    fun draw(canvas: Canvas, e: PageElement, paint: Paint) = when (e) {
        is Stroke -> StrokeRenderer.draw(canvas, e, paint)
        is ShapeElement -> ShapeRenderer.draw(canvas, e, paint)
        is TextElement -> FontCatalog.draw(canvas, e, paint)
    }
}
