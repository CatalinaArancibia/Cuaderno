package cl.catalina.cuaderno.ink

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.os.Build
import android.view.SurfaceView
import androidx.annotation.RequiresApi
import androidx.graphics.lowlatency.CanvasFrontBufferedRenderer
import cl.catalina.cuaderno.ink.model.StrokePoint
import cl.catalina.cuaderno.ink.model.StrokeStyle

/**
 * Trazo de baja latencia (experimental) con androidx.graphics: el tramo nuevo del trazo se
 * dibuja en el "búfer frontal" de un SurfaceView transparente que está sobre la ventana, es
 * decir, directo en la pantalla sin esperar al siguiente cuadro de la interfaz.
 *
 * El lienzo normal (DrawingView) sigue dibujando el mismo trazo como siempre; esta capa solo
 * lo muestra antes. Al levantar el lápiz, cuando el lienzo ya pintó el trazo terminado, la
 * capa se borra. Se usa con el bolígrafo y la pluma opacos (los tramos se pueden sumar sin
 * oscurecer los solapes); el resto de las herramientas sigue el camino de siempre.
 *
 * Requiere Android 10+ (API 29). Todo lo que se pasa al hilo de dibujo son copias inmutables.
 */
@RequiresApi(Build.VERSION_CODES.Q)
class LowLatencyInk(surface: SurfaceView) {

    /** Un tramo: puntos nuevos (con el anterior para unir), estilo, matriz página→pantalla y recortes. */
    class Segment(
        val points: List<StrokePoint>,
        val style: StrokeStyle,
        val matrix: Matrix,
        val clip: RectF,
        val excluded: List<RectF>,
        val first: Boolean,
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val renderer = CanvasFrontBufferedRenderer(surface, object : CanvasFrontBufferedRenderer.Callback<Segment> {
        override fun onDrawFrontBufferedLayer(canvas: Canvas, bufferWidth: Int, bufferHeight: Int, param: Segment) {
            if (param.first) canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            canvas.save()
            // No se dibuja sobre la repisa ni los paneles (el lienzo normal queda debajo de ellos).
            for (r in param.excluded) canvas.clipOutRect(r)
            canvas.concat(param.matrix)
            canvas.clipRect(param.clip)
            StrokeRenderer.drawPoints(canvas, param.points, param.style, paint)
            canvas.restore()
        }

        override fun onDrawMultiBufferedLayer(canvas: Canvas, bufferWidth: Int, bufferHeight: Int, params: Collection<Segment>) {
            // La capa de varios búferes queda transparente: el lienzo normal muestra lo terminado.
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        }
    })

    private var strokeToken = 0
    private var active = false

    fun render(segment: Segment) {
        if (segment.first) strokeToken++
        active = true
        renderer.renderFrontBufferedLayer(segment)
    }

    /**
     * Termina el trazo: se borra la capa cuando el lienzo ya pintó el trazo terminado (dos
     * cuadros después), salvo que para entonces haya empezado otro trazo.
     */
    fun endStroke(host: android.view.View) {
        if (!active) return
        active = false
        val token = strokeToken
        host.postOnAnimation {
            host.postOnAnimation {
                if (token == strokeToken && !active && renderer.isValid()) renderer.clear()
            }
        }
    }

    /** Borra la capa al instante (p. ej., al cancelar un trazo o al ocultar el lienzo). */
    fun clearNow() {
        active = false
        strokeToken++
        if (renderer.isValid()) renderer.clear()
    }

    fun release() {
        renderer.release(true)
    }
}
