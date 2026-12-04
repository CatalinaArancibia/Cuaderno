package cl.catalina.cuaderno.ink.model

import android.graphics.RectF
import cl.catalina.cuaderno.data.Ids
import kotlin.math.cos
import kotlin.math.sin

/** Formas de post-it. El cuadrado y el rectángulo solo cambian la proporción con que se crean. */
enum class StickyShape(val label: String, val aspect: Float) {
    SQUARE("Cuadrado", 1f),
    RECTANGLE("Rectángulo", 1.5f),
    STAR("Estrella", 1f),
    CIRCLE("Círculo", 1f),
}

/**
 * Post-it: una nota de papel de color con forma (cuadrado, rectángulo, estrella o círculo).
 *
 * Igual que la imagen: (x, y) es la esquina superior izquierda, [width] × [height] su tamaño en
 * puntos y gira [rotation] grados alrededor de esa esquina. Va en la capa de abajo, así todo lo
 * que se escriba encima se ve. El borrador circular no lo borra (se borraría al corregir lo
 * escrito sobre él); se elimina con el lazo o con el borrador de lazo.
 */
class StickyNoteElement(
    val shape: StickyShape,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val color: Int,
    val rotation: Float = 0f,
    override val id: Long = Ids.next(),
) : PageElement {

    override val underInk: Boolean get() = true

    /** Las 4 esquinas del recuadro ya giradas: x0, y0, ..., x3, y3. */
    val corners: FloatArray by lazy {
        val r = Math.toRadians(rotation.toDouble())
        val c = cos(r).toFloat()
        val s = sin(r).toFloat()
        val local = floatArrayOf(0f, 0f, width, 0f, width, height, 0f, height)
        FloatArray(8).also { out ->
            for (i in 0 until 4) {
                val lx = local[2 * i]
                val ly = local[2 * i + 1]
                out[2 * i] = x + lx * c - ly * s
                out[2 * i + 1] = y + lx * s + ly * c
            }
        }
    }

    override val bounds: RectF by lazy {
        val k = corners
        val r = RectF(k[0], k[1], k[0], k[1])
        for (i in 1 until 4) r.union(k[2 * i], k[2 * i + 1])
        r
    }

    fun copy(
        x: Float = this.x,
        y: Float = this.y,
        width: Float = this.width,
        height: Float = this.height,
        color: Int = this.color,
        rotation: Float = this.rotation,
        id: Long = this.id,
    ) = StickyNoteElement(shape, x, y, width, height, color, rotation, id)
}
