package cl.catalina.cuaderno.editor

import cl.catalina.cuaderno.data.Ids
import cl.catalina.cuaderno.ink.model.PageElement
import cl.catalina.cuaderno.ink.model.ShapeElement
import cl.catalina.cuaderno.ink.model.ShapeKind
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.TextElement
import kotlin.math.cos
import kotlin.math.sin

/**
 * Transformación afín 2D: x' = a·x + c·y + tx ;  y' = b·x + d·y + ty.
 * Es la misma idea que android.graphics.Matrix, pero en Kotlin puro (se puede probar sin Android).
 * [scale] y [rotationDeg] guardan cuánto escala y gira, para ajustar grosores y ángulos.
 */
data class Affine(
    val a: Float = 1f, val b: Float = 0f,
    val c: Float = 0f, val d: Float = 1f,
    val tx: Float = 0f, val ty: Float = 0f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
) {
    fun mapX(x: Float, y: Float) = a * x + c * y + tx
    fun mapY(x: Float, y: Float) = b * x + d * y + ty

    val isIdentity: Boolean
        get() = a == 1f && b == 0f && c == 0f && d == 1f && tx == 0f && ty == 0f

    /** Valores en el orden de android.graphics.Matrix.setValues. */
    fun toMatrixValues() = floatArrayOf(a, c, tx, b, d, ty, 0f, 0f, 1f)

    companion object {
        val IDENTITY = Affine()

        fun translate(dx: Float, dy: Float) = Affine(tx = dx, ty = dy)

        /** Escala uniforme [s] alrededor del punto (px, py). */
        fun scale(s: Float, px: Float, py: Float) =
            Affine(a = s, d = s, tx = px - s * px, ty = py - s * py, scale = s)

        /** Giro de [deg] grados (horario en pantalla, porque la Y crece hacia abajo) alrededor de (px, py). */
        fun rotate(deg: Float, px: Float, py: Float): Affine {
            val r = Math.toRadians(deg.toDouble())
            val cs = cos(r).toFloat()
            val sn = sin(r).toFloat()
            return Affine(
                a = cs, b = sn, c = -sn, d = cs,
                tx = px - cs * px + sn * py,
                ty = py - sn * px - cs * py,
                rotationDeg = deg,
            )
        }
    }
}

/** Crea versiones transformadas, recoloreadas o copiadas de los elementos (siempre objetos nuevos). */
object ElementTransform {

    /** Aplica [t] conservando el id (es "el mismo" elemento, movido/escalado/girado). */
    fun apply(e: PageElement, t: Affine): PageElement = transformed(e, t, e.id)

    /** Copia desplazada con id nuevo (para duplicar y pegar). */
    fun copy(e: PageElement, dx: Float, dy: Float): PageElement = transformed(e, Affine.translate(dx, dy), Ids.next())

    fun recolor(e: PageElement, color: Int): PageElement = when (e) {
        is Stroke -> Stroke(e.style.copy(color = color), e.points, e.id)
        is ShapeElement -> ShapeElement(e.kind, e.geometry, color, e.width, e.lineStyle, e.highlighter, e.fillColor, e.id)
        is TextElement -> e.copy(color = color)
    }

    private fun transformed(e: PageElement, t: Affine, id: Long): PageElement = when (e) {
        is Stroke -> Stroke(
            // La punta de la pluma gira con el trazo; el ángulo de la punta va en sentido antihorario.
            style = e.style.copy(width = e.style.width * t.scale, nibAngleDeg = e.style.nibAngleDeg - t.rotationDeg),
            points = e.points.map { p -> p.copy(x = t.mapX(p.x, p.y), y = t.mapY(p.x, p.y)) },
            id = id,
        )
        is ShapeElement -> {
            val g = e.geometry
            val ng = if (e.kind == ShapeKind.ELLIPSE) {
                floatArrayOf(t.mapX(g[0], g[1]), t.mapY(g[0], g[1]), g[2] * t.scale, g[3] * t.scale, g[4] + t.rotationDeg)
            } else {
                FloatArray(g.size).also { out ->
                    var i = 0
                    while (i < g.size) {
                        out[i] = t.mapX(g[i], g[i + 1])
                        out[i + 1] = t.mapY(g[i], g[i + 1])
                        i += 2
                    }
                }
            }
            ShapeElement(e.kind, ng, e.color, e.width * t.scale, e.lineStyle, e.highlighter, e.fillColor, id)
        }
        // El texto gira alrededor de su esquina superior izquierda: basta mover esa esquina.
        is TextElement -> e.copy(
            x = t.mapX(e.x, e.y), y = t.mapY(e.x, e.y),
            size = e.size * t.scale, rotation = e.rotation + t.rotationDeg, id = id,
        )
    }
}

/**
 * Portapapeles interno de la app: guarda copias de elementos y funciona entre páginas y
 * cuadernos mientras la app esté abierta. (No usa el portapapeles del sistema.)
 */
object ElementClipboard {
    private val _content = kotlinx.coroutines.flow.MutableStateFlow<List<PageElement>>(emptyList())
    val content: kotlinx.coroutines.flow.StateFlow<List<PageElement>> = _content

    /** Página de donde se copió, y si fue "cortar" (para decidir cuánto desplazar al pegar). */
    var sourcePageId: Long? = null
        private set
    var wasCut = false
        private set
    /** Cuántas veces se pegó desde la última copia (cada pegado se corre un poco más). */
    var pasteCount = 0

    fun set(elements: List<PageElement>, sourcePageId: Long?, cut: Boolean) {
        _content.value = elements
        this.sourcePageId = sourcePageId
        wasCut = cut
        pasteCount = 0
    }
}
