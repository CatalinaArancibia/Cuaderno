package cl.catalina.cuaderno.ink

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.view.MotionEvent
import android.view.View
import cl.catalina.cuaderno.input.StylusInput
import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.StrokePoint
import kotlin.math.hypot
import kotlin.math.min

/**
 * Lienzo de dibujo (una View clásica de Android, que Compose muestra con AndroidView).
 *
 * Rendimiento:
 *  - Los trazos terminados se dibujan UNA vez en [cache] (un Bitmap del tamaño de la vista).
 *    En cada cuadro solo se copia ese Bitmap y se dibuja encima el trazo en curso.
 *  - Se leen los puntos históricos de cada MotionEvent: el lápiz reporta más muestras por
 *    segundo que los cuadros de pantalla, y sin ellos las curvas se verían poligonales.
 *
 * Coordenadas: los puntos se guardan en unidades de página; [pageToView] los lleva a píxeles.
 */
@SuppressLint("ViewConstructor")
class DrawingView(context: Context) : View(context) {

    /** Se llama al terminar un trazo, para que el ViewModel lo guarde. */
    var onStrokeFinished: ((Stroke) -> Unit)? = null

    var penColor: Int = 0xFF1B1F3B.toInt()
    var penWidth: Float = 1.4f // en puntos de página

    private val density = resources.displayMetrics.density

    private var strokes: List<Stroke> = emptyList()

    // --- Transformación página ↔ pantalla ---
    private val pageToView = Matrix()
    private val viewToPage = Matrix()
    private val pageRect = RectF(0f, 0f, PageGeometry.WIDTH, PageGeometry.HEIGHT)
    private val mapBuf = FloatArray(2)

    // --- Caché de trazos terminados ---
    private var cache: Bitmap? = null
    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val deskColor = 0xFFE6E2DA.toInt()
    private val pagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(6f * density, 0f, 2f * density, 0x40000000)
    }

    // --- Trazo en curso ---
    private var activePointerId = NO_POINTER
    private var activeIsStylus = false
    private var strokeStartTime = 0L
    private val livePoints = ArrayList<StrokePoint>(512)
    private var lastViewX = 0f
    private var lastViewY = 0f

    /** Recibe la lista de trazos del ViewModel. Solo redibuja la caché si realmente cambió. */
    fun setStrokes(list: List<Stroke>) {
        if (sameStrokes(list, strokes)) {
            strokes = list
            return
        }
        strokes = list
        rebuildCache()
        invalidate()
    }

    private fun sameStrokes(a: List<Stroke>, b: List<Stroke>): Boolean {
        if (a === b) return true
        if (a.size != b.size) return false
        for (i in a.indices) if (a[i] !== b[i]) return false
        return true
    }

    // ------------------------------------------------------------------ diseño y caché

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w <= 0 || h <= 0) return
        computeLayout(w, h)
        cache?.recycle()
        cache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        rebuildCache()
    }

    /** Ajusta la página completa dentro de la vista (en la Fase 3 llegan zoom y desplazamiento). */
    private fun computeLayout(w: Int, h: Int) {
        val side = 24f * density
        val top = 72f * density // espacio para la barra de herramientas flotante
        val scale = min((w - 2 * side) / PageGeometry.WIDTH, (h - top - side) / PageGeometry.HEIGHT)
        val left = (w - PageGeometry.WIDTH * scale) / 2f
        pageToView.setScale(scale, scale)
        pageToView.postTranslate(left, top)
        pageToView.invert(viewToPage)
    }

    private fun rebuildCache() {
        val bmp = cache ?: return
        val c = Canvas(bmp)
        c.drawColor(deskColor)
        c.save()
        c.concat(pageToView)
        c.drawRect(pageRect, pagePaint)
        c.clipRect(pageRect)
        for (s in strokes) StrokeRenderer.draw(c, s, inkPaint)
        c.restore()
    }

    private fun drawIntoCache(stroke: Stroke) {
        val bmp = cache ?: return
        val c = Canvas(bmp)
        c.concat(pageToView)
        c.clipRect(pageRect)
        StrokeRenderer.draw(c, stroke, inkPaint)
    }

    override fun onDraw(canvas: Canvas) {
        cache?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        if (livePoints.isNotEmpty()) {
            canvas.save()
            canvas.concat(pageToView)
            canvas.clipRect(pageRect)
            StrokeRenderer.drawPoints(canvas, livePoints, InkTool.BALLPOINT, penColor, penWidth, inkPaint)
            canvas.restore()
        }
    }

    // ------------------------------------------------------------------ entrada táctil

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val palm = StylusInput.palmRejection
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = ev.actionIndex
                when (ev.getToolType(idx)) {
                    MotionEvent.TOOL_TYPE_STYLUS -> {
                        // El lápiz siempre gana: si un dedo estaba dibujando, era la palma.
                        if (activePointerId != NO_POINTER) cancelStroke()
                        startStroke(ev, idx, isStylus = true)
                    }
                    MotionEvent.TOOL_TYPE_ERASER -> {
                        // El borrador llega en la Fase 3; por ahora solo anula un trazo de dedo.
                        if (activePointerId != NO_POINTER && !activeIsStylus) cancelStroke()
                    }
                    else -> { // dedo, mouse o desconocido
                        if (activePointerId != NO_POINTER && !activeIsStylus) {
                            cancelStroke() // un segundo dedo = gesto, no escritura
                        } else if (activePointerId == NO_POINTER &&
                            palm.allowFingerDrawing &&
                            ev.pointerCount == 1 &&
                            !palm.fingersBlocked(ev.eventTime)
                        ) {
                            startStroke(ev, idx, isStylus = false)
                        }
                    }
                }
            }

            MotionEvent.ACTION_MOVE -> if (activePointerId != NO_POINTER) {
                if (!activeIsStylus && palm.fingersBlocked(ev.eventTime)) {
                    cancelStroke() // apareció el lápiz mientras "dibujaba" un dedo
                } else {
                    val idx = ev.findPointerIndex(activePointerId)
                    if (idx >= 0) {
                        addSamples(ev, idx)
                        invalidate()
                    }
                }
            }

            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                val idx = ev.actionIndex
                if (ev.getPointerId(idx) == activePointerId) {
                    // Desde Android 13 el sistema marca con FLAG_CANCELED los toques que detecta como palma.
                    val canceled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        (ev.flags and MotionEvent.FLAG_CANCELED) != 0
                    if (canceled) cancelStroke() else {
                        addSamples(ev, idx)
                        finishStroke()
                    }
                }
            }

            MotionEvent.ACTION_CANCEL -> cancelStroke()
        }
        return true
    }

    private fun startStroke(ev: MotionEvent, idx: Int, isStylus: Boolean) {
        activePointerId = ev.getPointerId(idx)
        activeIsStylus = isStylus
        strokeStartTime = ev.eventTime
        livePoints.clear()
        addPoint(ev.getX(idx), ev.getY(idx), pressureOf(ev, idx, isStylus), ev.eventTime,
            ev.getAxisValue(MotionEvent.AXIS_TILT, idx), ev.getAxisValue(MotionEvent.AXIS_ORIENTATION, idx), force = true)
        invalidate()
    }

    /** Agrega primero los puntos históricos (muestras intermedias) y luego el actual. */
    private fun addSamples(ev: MotionEvent, idx: Int) {
        for (h in 0 until ev.historySize) {
            addPoint(
                ev.getHistoricalX(idx, h), ev.getHistoricalY(idx, h),
                if (activeIsStylus) ev.getHistoricalPressure(idx, h).coerceIn(0f, 1f) else FINGER_PRESSURE,
                ev.getHistoricalEventTime(h),
                ev.getHistoricalAxisValue(MotionEvent.AXIS_TILT, idx, h),
                ev.getHistoricalAxisValue(MotionEvent.AXIS_ORIENTATION, idx, h),
            )
        }
        addPoint(ev.getX(idx), ev.getY(idx), pressureOf(ev, idx, activeIsStylus), ev.eventTime,
            ev.getAxisValue(MotionEvent.AXIS_TILT, idx), ev.getAxisValue(MotionEvent.AXIS_ORIENTATION, idx))
    }

    private fun pressureOf(ev: MotionEvent, idx: Int, isStylus: Boolean) =
        if (isStylus) ev.getPressure(idx).coerceIn(0f, 1f) else FINGER_PRESSURE

    private fun addPoint(vx: Float, vy: Float, pressure: Float, time: Long, tilt: Float, orientation: Float, force: Boolean = false) {
        // Descarta muestras casi idénticas (< medio píxel) para no inflar el trazo.
        if (!force && livePoints.isNotEmpty() && hypot(vx - lastViewX, vy - lastViewY) < 0.5f) return
        lastViewX = vx
        lastViewY = vy
        mapBuf[0] = vx
        mapBuf[1] = vy
        viewToPage.mapPoints(mapBuf)
        livePoints += StrokePoint(mapBuf[0], mapBuf[1], pressure, time - strokeStartTime, tilt, orientation)
    }

    private fun finishStroke() {
        if (livePoints.isNotEmpty()) {
            val stroke = Stroke(InkTool.BALLPOINT, penColor, penWidth, ArrayList(livePoints))
            drawIntoCache(stroke)
            strokes = strokes + stroke
            onStrokeFinished?.invoke(stroke)
        }
        resetActive()
    }

    private fun cancelStroke() = resetActive()

    private fun resetActive() {
        activePointerId = NO_POINTER
        livePoints.clear()
        invalidate()
    }

    private companion object {
        const val NO_POINTER = -1
        const val FINGER_PRESSURE = 0.5f
    }
}
