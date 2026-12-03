package cl.catalina.cuaderno.ink.model

import android.graphics.RectF
import cl.catalina.cuaderno.data.Ids

/**
 * Hipervínculo (Fase 16): una zona de la página que lleva a otra página del cuaderno
 * ([targetPageId]) o a una dirección web ([url]). Se crea con el lazo sobre lo que quieras
 * enlazar; en pantalla se ve como un recuadro punteado con un ícono de cadena.
 * Se sigue tocándolo con un dedo. No aparece al exportar.
 */
class LinkElement(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val targetPageId: Long?,
    val url: String?,
    override val id: Long = Ids.next(),
) : PageElement {

    override val underInk: Boolean get() = false

    override val bounds: RectF by lazy { RectF(x, y, x + width, y + height) }

    val corners: FloatArray by lazy { floatArrayOf(x, y, x + width, y, x + width, y + height, x, y + height) }

    fun copy(
        x: Float = this.x,
        y: Float = this.y,
        width: Float = this.width,
        height: Float = this.height,
        id: Long = this.id,
    ) = LinkElement(x, y, width, height, targetPageId, url, id)
}
