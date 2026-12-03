package cl.catalina.cuaderno.ink.model

import android.graphics.RectF
import cl.catalina.cuaderno.data.Ids
import kotlin.math.cos
import kotlin.math.sin

/**
 * Imagen pegada en la página (de la galería o del portapapeles).
 *
 * [file] es el nombre del archivo en files/images/ (la imagen se copia ahí al insertarla).
 * (x, y) es la esquina superior izquierda en coordenadas de página; [width] × [height] su tamaño
 * en puntos; gira [rotation] grados (horario) alrededor de esa esquina, igual que el texto.
 *
 * Va en la capa de abajo (como el destacador): así lo que escribas encima de una imagen siempre
 * se ve, aunque la imagen se haya insertado después.
 */
class ImageElement(
    val file: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotation: Float = 0f,
    override val id: Long = Ids.next(),
) : PageElement {

    override val underInk: Boolean get() = true

    /** Las 4 esquinas ya giradas: x0, y0, ..., x3, y3 (horario desde arriba a la izquierda). */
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
        rotation: Float = this.rotation,
        id: Long = this.id,
    ) = ImageElement(file, x, y, width, height, rotation, id)
}
