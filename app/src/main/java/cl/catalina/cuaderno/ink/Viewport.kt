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
    /** Tamaño de la página en puntos (A4 salvo páginas de PDF, que conservan su tamaño). */
    var pageW = PageGeometry.WIDTH
        private set
    var pageH = PageGeometry.HEIGHT
        private set
    private val side get() = 24f * density
    /** Espacio para la repisa de herramientas: arriba, o a la izquierda si está anclada ahí (px). */
    var chromeTop = 96f * density
    var chromeLeft = 0f
    private val top get() = chromeTop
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
        updateFitScale()
        fit()
    }

    /** Cambia el tamaño de la página (otra página con otro tamaño) y vuelve a "ajustar". */
    fun setPageSize(w: Float, h: Float) {
        pageW = w
        pageH = h
        if (viewW > 0f) {
            updateFitScale()
            fit()
        }
    }

    private fun updateFitScale() {
        fitScale = fitScaleFor(pageW, pageH)
    }

    /** Escala de "ajustar" que tendría una página de [w] × [h] puntos (para pre-renderizar). */
    fun fitScaleFor(w: Float, h: Float): Float = min((viewW - chromeLeft - 2 * side) / w, (viewH - top - side) / h)

    /** Dónde se ve (en pantalla) una página de [w] × [h] puntos con "ajustar" (para la vista previa al pasar página). */
    fun fitRectFor(w: Float, h: Float): android.graphics.RectF {
        val s = fitScaleFor(w, h)
        val left = chromeLeft + (viewW - chromeLeft - w * s) / 2f
        val ph = h * s
        val y0 = if (ph <= viewH - top - side) top + (viewH - top - side - ph) / 2f else top
        return android.graphics.RectF(left, y0, left + w * s, y0 + ph)
    }

    /** Recalcula "ajustar" y los límites sin cambiar el zoom actual (cambió el espacio de la repisa). */
    fun reclamp() {
        updateFitScale()
        clampPan()
        pageToView.invert(viewToPage)
    }

    fun fit() {
        // La escala de "ajustar" se recalcula siempre: el espacio de la repisa pudo cambiar desde
        // la última vez (antes quedaba la del valor provisional y la hoja real se veía más grande
        // que su vista previa al pasar de página, con un salto al terminar).
        updateFitScale()
        val left = chromeLeft + (viewW - chromeLeft - pageW * fitScale) / 2f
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
        val pageW = this.pageW * s
        val pageH = this.pageH * s
        var tx = values[Matrix.MTRANS_X]
        var ty = values[Matrix.MTRANS_Y]
        tx = if (pageW <= viewW - chromeLeft - 2 * side) chromeLeft + (viewW - chromeLeft - pageW) / 2f
        else tx.coerceIn(viewW - side - pageW, chromeLeft + side)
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
