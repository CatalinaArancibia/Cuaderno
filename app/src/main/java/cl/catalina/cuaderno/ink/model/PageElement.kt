package cl.catalina.cuaderno.ink.model

import android.graphics.RectF
import cl.catalina.cuaderno.data.Ids
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Todo lo que puede haber en una página. "sealed" significa que las únicas implementaciones
 * son las de este paquete, así un `when` sobre un PageElement sabe que cubrió todos los casos.
 * Implementaciones: Stroke, ShapeElement, TextElement e ImageElement.
 */
sealed interface PageElement {
    /** Id único y creciente; también define el orden de dibujo. */
    val id: Long
    /** Rectángulo que lo contiene, en coordenadas de página. */
    val bounds: RectF
    /** true = va en la capa de abajo, junto al destacador (debajo de la tinta). */
    val underInk: Boolean
}

enum class ShapeKind { LINE, ARROW, ELLIPSE, TRIANGLE, RECTANGLE }

enum class LineStyle(val label: String) { SOLID("Continua"), DOTTED("Punteada"), DASHED("Discontinua") }

/**
 * Figura limpia: línea divisoria, flecha, círculo/elipse, triángulo o rectángulo.
 *
 * [geometry] según [kind]:
 *  - LINE, ARROW: x1, y1, x2, y2 (la flecha apunta a x2, y2)
 *  - ELLIPSE: cx, cy, rx, ry, rotación en grados
 *  - TRIANGLE, RECTANGLE: vértices x0, y0, x1, y1, ...
 */
class ShapeElement(
    val kind: ShapeKind,
    val geometry: FloatArray,
    val color: Int,
    val width: Float,
    val lineStyle: LineStyle = LineStyle.SOLID,
    /** Dibujada como destacador: semitransparente y debajo de la tinta. */
    val highlighter: Boolean = false,
    /** Relleno opcional (se usará en la Fase 14). */
    val fillColor: Int? = null,
    override val id: Long = Ids.next(),
) : PageElement {

    override val underInk: Boolean get() = highlighter

    /**
     * El contorno como lista de segmentos [x1, y1, x2, y2, x1, y1, ...]. Sirve para borrar,
     * seleccionar con lazo y calcular el rectángulo que la contiene.
     */
    val segments: FloatArray by lazy { buildSegments() }

    override val bounds: RectF by lazy {
        val s = segments
        val r = RectF(s[0], s[1], s[0], s[1])
        var i = 0
        while (i < s.size) { r.union(s[i], s[i + 1]); i += 2 }
        r.inset(-width, -width)
        r
    }

    private fun buildSegments(): FloatArray {
        val g = geometry
        val out = ArrayList<Float>()
        fun seg(x1: Float, y1: Float, x2: Float, y2: Float) { out += x1; out += y1; out += x2; out += y2 }
        when (kind) {
            ShapeKind.LINE -> seg(g[0], g[1], g[2], g[3])
            ShapeKind.ARROW -> {
                seg(g[0], g[1], g[2], g[3])
                val h = arrowHead(g[0], g[1], g[2], g[3], width)
                seg(g[2], g[3], h[0], h[1])
                seg(g[2], g[3], h[2], h[3])
            }
            ShapeKind.ELLIPSE -> {
                val n = 48
                var px = 0f; var py = 0f
                for (i in 0..n) {
                    val t = (2 * Math.PI * i / n)
                    val (x, y) = ellipsePoint(g, t)
                    if (i > 0) seg(px, py, x, y)
                    px = x; py = y
                }
            }
            ShapeKind.TRIANGLE, ShapeKind.RECTANGLE -> {
                val n = g.size / 2
                for (i in 0 until n) {
                    val j = (i + 1) % n
                    seg(g[2 * i], g[2 * i + 1], g[2 * j], g[2 * j + 1])
                }
            }
        }
        return out.toFloatArray()
    }

    companion object {
        /** Punto de la elipse en el ángulo [t] (radianes), considerando su rotación. */
        fun ellipsePoint(g: FloatArray, t: Double): Pair<Float, Float> {
            val rot = Math.toRadians(g.getOrElse(4) { 0f }.toDouble())
            val ex = g[2] * cos(t)
            val ey = g[3] * sin(t)
            val x = g[0] + ex * cos(rot) - ey * sin(rot)
            val y = g[1] + ex * sin(rot) + ey * cos(rot)
            return x.toFloat() to y.toFloat()
        }

        /** Extremos de las dos "barbas" de la punta de flecha: [xa, ya, xb, yb]. */
        fun arrowHead(x1: Float, y1: Float, x2: Float, y2: Float, width: Float): FloatArray {
            val len = hypot(x2 - x1, y2 - y1).coerceAtLeast(0.001f)
            val head = min(len * 0.35f, 8f + width * 4f)
            val ux = (x2 - x1) / len
            val uy = (y2 - y1) / len
            val a = Math.toRadians(28.0)
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            // Vector hacia atrás rotado ±28°
            val bx = -ux; val by = -uy
            return floatArrayOf(
                x2 + head * (bx * c - by * s), y2 + head * (bx * s + by * c),
                x2 + head * (bx * c + by * s), y2 + head * (-bx * s + by * c),
            )
        }
    }
}
