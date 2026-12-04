package cl.catalina.cuaderno.ink

import cl.catalina.cuaderno.ink.model.StickyShape
import cl.catalina.cuaderno.ink.model.StickyNoteElement
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import cl.catalina.cuaderno.ink.model.LineStyle
import cl.catalina.cuaderno.ink.model.ImageElement
import cl.catalina.cuaderno.ink.model.PageElement
import cl.catalina.cuaderno.ink.model.ShapeElement
import cl.catalina.cuaderno.ink.model.ShapeKind
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.TextElement
import cl.catalina.cuaderno.ink.model.TapeElement
import cl.catalina.cuaderno.ink.model.LinkElement

/** Dibuja figuras limpias y líneas divisorias, en coordenadas de página. */
object ShapeRenderer {

    /** Un Path por hilo: se puede dibujar en segundo plano (miniaturas, exportar). */
    private val tlPath = ThreadLocal.withInitial { Path() }
    private val path: Path get() = tlPath.get()!!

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
    /** Capa de dibujo: 0 = debajo de la tinta (destacador, imágenes), 1 = tinta, 2 = encima de todo. */
    fun layerOf(e: PageElement): Int = when {
        e is LinkElement -> 3 // solo en pantalla: no se exporta
        e is TapeElement -> 2
        e.underInk -> 0
        else -> 1
    }

    fun draw(canvas: Canvas, e: PageElement, paint: Paint) = when (e) {
        is Stroke -> StrokeRenderer.draw(canvas, e, paint)
        is ShapeElement -> ShapeRenderer.draw(canvas, e, paint)
        is TextElement -> FontCatalog.draw(canvas, e, paint)
        is ImageElement -> ImageCache.draw(canvas, e, paint)
        is TapeElement -> TapeRenderer.draw(canvas, e, paint)
        is LinkElement -> LinkRenderer.draw(canvas, e, paint)
        is StickyNoteElement -> StickyRenderer.draw(canvas, e, paint)
    }
}

/**
 * Post-it: papel de color con una sombra suave. El cuadrado y el rectángulo llevan la esquina
 * de abajo a la derecha apenas doblada; la estrella tiene 5 puntas y el círculo es una elipse
 * que llena el recuadro.
 */
object StickyRenderer {
    private val path = ThreadLocal.withInitial { android.graphics.Path() }
    private val fill = ThreadLocal.withInitial { Paint(Paint.ANTI_ALIAS_FLAG) }

    fun outline(n: StickyNoteElement, out: android.graphics.Path) {
        out.reset()
        val w = n.width
        val h = n.height
        when (n.shape) {
            StickyShape.SQUARE, StickyShape.RECTANGLE -> {
                val f = kotlin.math.min(w, h) * 0.12f // esquina doblada
                out.moveTo(0f, 0f); out.lineTo(w, 0f); out.lineTo(w, h - f); out.lineTo(w - f, h); out.lineTo(0f, h); out.close()
            }
            StickyShape.CIRCLE -> out.addOval(0f, 0f, w, h, android.graphics.Path.Direction.CW)
            StickyShape.STAR -> {
                val cx = w / 2f
                val cy = h * 0.53f
                for (i in 0 until 10) {
                    val outer = i % 2 == 0
                    val a = Math.toRadians(-90.0 + i * 36.0)
                    val rx = (if (outer) w / 2f else w * 0.21f)
                    val ry = (if (outer) h * 0.53f else h * 0.22f)
                    val px = cx + rx * kotlin.math.cos(a).toFloat()
                    val py = cy + ry * kotlin.math.sin(a).toFloat()
                    if (i == 0) out.moveTo(px, py) else out.lineTo(px, py)
                }
                out.close()
            }
        }
    }

    fun draw(canvas: Canvas, n: StickyNoteElement, @Suppress("UNUSED_PARAMETER") paint: Paint) {
        val p = path.get()!!
        val f = fill.get()!!
        outline(n, p)
        canvas.save()
        canvas.translate(n.x, n.y)
        canvas.rotate(n.rotation)
        val unit = kotlin.math.min(n.width, n.height)
        // Sombra cálida bajo el papel.
        f.shader = null
        f.style = Paint.Style.FILL
        f.color = n.color or 0xFF000000.toInt()
        f.setShadowLayer(unit * 0.05f, unit * 0.01f, unit * 0.03f, 0x38000000)
        canvas.drawPath(p, f)
        f.clearShadowLayer()
        // Luz suave de arriba hacia abajo, como papel.
        f.shader = android.graphics.LinearGradient(
            0f, 0f, 0f, n.height, 0x1AFFFFFF, 0x0A000000, android.graphics.Shader.TileMode.CLAMP,
        )
        canvas.drawPath(p, f)
        f.shader = null
        if (n.shape == StickyShape.SQUARE || n.shape == StickyShape.RECTANGLE) {
            val c = unit * 0.12f
            p.reset()
            p.moveTo(n.width, n.height - c); p.lineTo(n.width - c, n.height - c); p.lineTo(n.width - c, n.height); p.close()
            f.color = darker(n.color)
            canvas.drawPath(p, f)
        }
        canvas.restore()
    }

    private fun darker(c: Int): Int {
        fun ch(sh: Int) = (((c shr sh) and 0xFF) * 0.82f).toInt()
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}

/** Hipervínculo: recuadro punteado azul y un pequeño ícono de cadena en la esquina. */
object LinkRenderer {
    fun draw(canvas: Canvas, l: LinkElement, paint: Paint) {
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = 0x101E88E5
        canvas.drawRoundRect(l.x, l.y, l.x + l.width, l.y + l.height, 3f, 3f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.8f
        paint.color = 0xAA1E88E5.toInt()
        paint.pathEffect = DashPathEffect(floatArrayOf(3f, 2f), 0f)
        canvas.drawRoundRect(l.x, l.y, l.x + l.width, l.y + l.height, 3f, 3f, paint)
        // Ícono: dos eslabones en la esquina superior derecha.
        paint.pathEffect = null
        paint.strokeWidth = 1.2f
        paint.color = 0xFF1E88E5.toInt()
        val cx = l.x + l.width
        val cy = l.y
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(-45f)
        canvas.drawRoundRect(-6f, -2f, 0.5f, 2f, 2f, 2f, paint)
        canvas.drawRoundRect(-0.5f, -2f, 6f, 2f, 2f, 2f, paint)
        canvas.restore()
    }
}

/** Dibuja la cinta adhesiva: tapada (opaca, con rayitas) o destapada (solo un contorno suave). */
object TapeRenderer {
    fun draw(canvas: Canvas, t: TapeElement, paint: Paint) {
        val len = t.length
        if (len < 0.5f) return
        val angle = Math.toDegrees(kotlin.math.atan2((t.y2 - t.y1).toDouble(), (t.x2 - t.x1).toDouble())).toFloat()
        val h = t.width / 2f
        val r = minOf(h * 0.35f, 4f)
        canvas.save()
        canvas.translate(t.x1, t.y1)
        canvas.rotate(angle)
        paint.reset()
        paint.isAntiAlias = true
        if (t.hidden) {
            paint.style = Paint.Style.FILL
            paint.color = t.color or 0xFF000000.toInt()
            canvas.drawRoundRect(0f, -h, len, h, r, r, paint)
            // Rayas diagonales claras, como la textura de una cinta de papel.
            canvas.clipRect(0f, -h, len, h)
            paint.color = 0x2EFFFFFF
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.2f
            var x = -t.width
            while (x < len) {
                canvas.drawLine(x, h, x + t.width, -h, paint)
                x += 9f
            }
        } else {
            paint.style = Paint.Style.FILL
            paint.color = (t.color and 0x00FFFFFF) or 0x22000000
            canvas.drawRoundRect(0f, -h, len, h, r, r, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 0.8f
            paint.color = (t.color and 0x00FFFFFF) or 0x99000000.toInt()
            paint.pathEffect = DashPathEffect(floatArrayOf(4f, 3f), 0f)
            canvas.drawRoundRect(0f, -h, len, h, r, r, paint)
        }
        canvas.restore()
    }
}
