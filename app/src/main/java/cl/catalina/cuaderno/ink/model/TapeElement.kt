package cl.catalina.cuaderno.ink.model

import android.graphics.RectF
import cl.catalina.cuaderno.data.Ids
import kotlin.math.hypot

/**
 * Cinta adhesiva para estudiar (Fase 14): una tira de color que tapa lo que hay debajo.
 * Tocarla la muestra u oculta ([hidden]). Siempre se dibuja ENCIMA de todo lo demás.
 *
 * La tira va de (x1, y1) a (x2, y2) por su línea central y tiene [width] puntos de alto.
 */
class TapeElement(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val width: Float,
    val color: Int,
    val hidden: Boolean = true,
    override val id: Long = Ids.next(),
) : PageElement {

    override val underInk: Boolean get() = false

    val length: Float get() = hypot(x2 - x1, y2 - y1)

    /** Las 4 esquinas de la tira: x0, y0, ..., x3, y3. */
    val corners: FloatArray by lazy {
        val len = length.coerceAtLeast(0.001f)
        // Vector perpendicular a la tira, de largo width/2.
        val nx = -(y2 - y1) / len * width / 2f
        val ny = (x2 - x1) / len * width / 2f
        floatArrayOf(x1 + nx, y1 + ny, x2 + nx, y2 + ny, x2 - nx, y2 - ny, x1 - nx, y1 - ny)
    }

    override val bounds: RectF by lazy {
        val k = corners
        val r = RectF(k[0], k[1], k[0], k[1])
        for (i in 1 until 4) r.union(k[2 * i], k[2 * i + 1])
        r
    }

    fun copy(
        x1: Float = this.x1,
        y1: Float = this.y1,
        x2: Float = this.x2,
        y2: Float = this.y2,
        width: Float = this.width,
        color: Int = this.color,
        hidden: Boolean = this.hidden,
        id: Long = this.id,
    ) = TapeElement(x1, y1, x2, y2, width, color, hidden, id)
}
