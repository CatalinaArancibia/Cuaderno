package cl.catalina.cuaderno.ink.model

import android.graphics.RectF
import cl.catalina.cuaderno.data.Ids
import kotlin.math.cos
import kotlin.math.sin

/**
 * Bloque de texto (de convertir la escritura o del teclado).
 *
 * (x, y) es la esquina superior izquierda del bloque, en coordenadas de página; el bloque gira
 * [rotation] grados (horario) alrededor de ese punto. [size] es el tamaño de letra en pt.
 * [font] es la clave de la fuente en FontCatalog (p. ej. "caveat").
 */
class TextElement(
    val text: String,
    val font: String,
    val size: Float,
    val color: Int,
    val x: Float,
    val y: Float,
    val rotation: Float = 0f,
    override val id: Long = Ids.next(),
) : PageElement {

    override val underInk: Boolean get() = false

    /** Ancho y alto del bloque sin girar (los mide FontCatalog con la fuente real). */
    val measuredSize: FloatArray by lazy { TextMetrics.measurer(text, font, size) }

    /** Las 4 esquinas del bloque ya girado: x0, y0, ..., x3, y3 (sentido horario desde arriba a la izquierda). */
    val corners: FloatArray by lazy {
        val (w, h) = measuredSize.let { it[0] to it[1] }
        val r = Math.toRadians(rotation.toDouble())
        val c = cos(r).toFloat()
        val s = sin(r).toFloat()
        val local = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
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
        text: String = this.text,
        font: String = this.font,
        size: Float = this.size,
        color: Int = this.color,
        x: Float = this.x,
        y: Float = this.y,
        rotation: Float = this.rotation,
        id: Long = this.id,
    ) = TextElement(text, font, size, color, x, y, rotation, id)
}

/**
 * Cómo se mide un texto. Por defecto una estimación simple (sirve en pruebas sin Android);
 * FontCatalog la reemplaza al iniciar la app por la medición real con la fuente.
 */
object TextMetrics {
    var measurer: (text: String, font: String, size: Float) -> FloatArray = { text, _, size ->
        val lines = text.split('\n')
        floatArrayOf((lines.maxOf { it.length } * size * 0.55f).coerceAtLeast(size * 0.5f), lines.size * size * 1.3f)
    }
}
