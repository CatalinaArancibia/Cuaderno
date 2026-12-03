package cl.catalina.cuaderno.ink

import android.graphics.Matrix
import kotlin.math.min

/**
 * Zoom y desplazamiento de la página. Mantiene la matriz página → pantalla y su inversa.
 *
 * "Ajustar" muestra la página completa (zoom 1×); se puede acercar hasta [MAX_ZOOM]× y alejar
 * hasta [MIN_ZOOM]×. El desplazamiento se limita para que la página no se pierda de vista.
 */
class Viewport(private val density: Float) {

    val pageToView = Matrix()
    val viewToPage = Matrix()

    /** Escala (px por punto de página) con la que la página completa cabe en pantalla. */
    var fitScale = 1f
        private set

    private var viewW = 0f
    private var viewH = 0f
    private val side get() = 24f * density
    private val top get() = 80f * density // espacio para la barra flotante
    private val values = FloatArray(9)

    /** Escala actual en px por punto de página. */
    val scale: Float
        get() {
            pageToView.getValues(values)
            return values[Matrix.MSCALE_X]
        }

    fun setViewSize(w: Int, h: Int) {
        viewW = w.toFloat()
        viewH = h.toFloat()
        fitScale = min((viewW - 2 * side) / PageGeometry.WIDTH, (viewH - top - side) / PageGeometry.HEIGHT)
        fit()
    }

    fun fit() {
        val left = (viewW - PageGeometry.WIDTH * fitScale) / 2f
        pageToView.setScale(fitScale, fitScale)
        pageToView.postTranslate(left, top)
        clampPan()
        pageToView.invert(viewToPage)
    }

    /**
     * Aplica un paso de pellizco: escala [factor] alrededor de (focusX, focusY) y desplaza (dx, dy).
     */
    fun transform(focusX: Float, focusY: Float, factor: Float, dx: Float, dy: Float) {
        val current = scale
        val target = (current * factor).coerceIn(fitScale * MIN_ZOOM, fitScale * MAX_ZOOM)
        val f = target / current
        pageToView.postScale(f, f, focusX, focusY)
        pageToView.postTranslate(dx, dy)
        clampPan()
        pageToView.invert(viewToPage)
    }

    private fun clampPan() {
        pageToView.getValues(values)
        val s = values[Matrix.MSCALE_X]
        val pageW = PageGeometry.WIDTH * s
        val pageH = PageGeometry.HEIGHT * s
        var tx = values[Matrix.MTRANS_X]
        var ty = values[Matrix.MTRANS_Y]
        tx = if (pageW <= viewW - 2 * side) (viewW - pageW) / 2f
        else tx.coerceIn(viewW - side - pageW, side)
        ty = if (pageH <= viewH - top - side) top + (viewH - top - side - pageH) / 2f
        else ty.coerceIn(viewH - side - pageH, top)
        values[Matrix.MTRANS_X] = tx
        values[Matrix.MTRANS_Y] = ty
        pageToView.setValues(values)
    }

    companion object {
        const val MIN_ZOOM = 0.6f
        const val MAX_ZOOM = 6f
    }
}
