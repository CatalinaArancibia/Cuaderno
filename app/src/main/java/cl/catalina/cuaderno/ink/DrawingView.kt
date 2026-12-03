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
import android.view.ViewConfiguration
import cl.catalina.cuaderno.input.MultiFingerTapDetector
import cl.catalina.cuaderno.input.StylusInput
import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.StrokePoint
import cl.catalina.cuaderno.ink.model.StrokeStyle
import kotlin.math.hypot
import kotlin.math.min

/**
 * Lienzo de dibujo (una View clásica de Android, que Compose muestra con AndroidView).
 *
 * Capas, de abajo hacia arriba:
 *  1. [baseCache]: mesa + hoja + trazos de destacador.
 *  2. el trazo de destacador en curso.
 *  3. [inkCache]: el resto de la tinta (transparente donde no hay trazos).
 *  4. el trazo de tinta en curso.
 * Así el destacador siempre queda DEBAJO de la tinta, sin importar el orden en que se dibujó.
 *
 * Rendimiento: los trazos terminados se dibujan una vez en las cachés; en cada cuadro solo se
 * copian los Bitmaps y se dibuja el trazo en curso. Se leen los puntos históricos del MotionEvent.
 *
 * Coordenadas: los puntos se guardan en unidades de página; [pageToView] los lleva a píxeles.
 */
@SuppressLint("ViewConstructor")
class DrawingView(context: Context) : View(context) {

    /** Se llama al terminar un trazo, para que el ViewModel lo guarde. */
    var onStrokeFinished: ((Stroke) -> Unit)? = null

    /** Toque rápido con 2 dedos. */
    var onUndoGesture: (() -> Unit)? = null

    /** Toque rápido con 3 dedos. */
    var onRedoGesture: (() -> Unit)? = null

    /** Estilo con el que se dibujará el próximo trazo (herramienta, color, grosor). */
    var currentStyle: StrokeStyle = StrokeStyle(InkTool.BALLPOINT, Color.BLACK, 1.4f)

    /** Suavizado 0..[ToolDefaults.MAX_SMOOTHING]; 0 = desactivado. */
    var smoothing: Int = 0

    private val density = resources.displayMetrics.density

    private var strokes: List<Stroke> = emptyList()

    // --- Transformación página ↔ pantalla ---
    private val pageToView = Matrix()
    private val viewToPage = Matrix()
    private val pageRect = RectF(0f, 0f, PageGeometry.WIDTH, PageGeometry.HEIGHT)
    private val mapBuf = FloatArray(2)

    // --- Cachés de trazos terminados ---
    private var baseCache: Bitmap? = null
    private var inkCache: Bitmap? = null
    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val deskColor = 0xFFE6E2DA.toInt()
    private val pagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(6f * density, 0f, 2f * density, 0x40000000)
    }

    // --- Trazo en curso ---
    private var activePointerId = NO_POINTER
    private var activeIsStylus = false
    private var activeStyle = currentStyle
    private var strokeStartTime = 0L
    private val livePoints = ArrayList<StrokePoint>(512)
    private var lastViewX = 0f
    private var lastViewY = 0f
    private var smoothX = 0f
    private var smoothY = 0f
    private var rawLastX = 0f
    private var rawLastY = 0f
    private var rawLastPressure = 0f
    private var rawLastTime = 0L

    private val tapDetector = MultiFingerTapDetector(
        slopPx = ViewConfiguration.get(context).scaledTouchSlop * 1.5f,
    ) { fingers ->
        if (fingers == 2) onUndoGesture?.invoke() else onRedoGesture?.invoke()
    }

    /** Recibe la lista de trazos del ViewModel. Solo redibuja las cachés si realmente cambió. */
    fun setStrokes(list: List<Stroke>) {
        if (sameStrokes(list, strokes)) {
            strokes = list
            return
        }
        strokes = list
        rebuildCaches()
        invalidate()
    }

    private fun sameStrokes(a: List<Stroke>, b: List<Stroke>): Boolean {
        if (a === b) return true
        if (a.size != b.size) return false
        for (i in a.indices) if (a[i] !== b[i]) return false
        return true
    }

    // ------------------------------------------------------------------ diseño y cachés

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w <= 0 || h <= 0) return
        computeLayout(w, h)
        baseCache?.recycle()
        inkCache?.recycle()
        baseCache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        inkCache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        rebuildCaches()
    }

    /** Ajusta la página completa dentro de la vista (en la Fase 3 llegan zoom y desplazamiento). */
    private fun computeLayout(w: Int, h: Int) {
        val side = 24f * density
        val top = 80f * density // espacio para la barra de herramientas flotante
        val scale = min((w - 2 * side) / PageGeometry.WIDTH, (h - top - side) / PageGeometry.HEIGHT)
        val left = (w - PageGeometry.WIDTH * scale) / 2f
        pageToView.setScale(scale, scale)
        pageToView.postTranslate(left, top)
        pageToView.invert(viewToPage)
    }

    private fun rebuildCaches() {
        val base = baseCache ?: return
        val ink = inkCache ?: return
        Canvas(base).apply {
            drawColor(deskColor)
            concat(pageToView)
            drawRect(pageRect, pagePaint)
            clipRect(pageRect)
            for (s in strokes) if (s.style.tool == InkTool.HIGHLIGHTER) StrokeRenderer.draw(this, s, inkPaint)
        }
        ink.eraseColor(Color.TRANSPARENT)
        Canvas(ink).apply {
            concat(pageToView)
            clipRect(pageRect)
            for (s in strokes) if (s.style.tool != InkTool.HIGHLIGHTER) StrokeRenderer.draw(this, s, inkPaint)
        }
    }

    private fun drawIntoCache(stroke: Stroke) {
        val target = (if (stroke.style.tool == InkTool.HIGHLIGHTER) baseCache else inkCache) ?: return
        Canvas(target).apply {
            concat(pageToView)
            clipRect(pageRect)
            StrokeRenderer.draw(this, stroke, inkPaint)
        }
    }

    override fun onDraw(canvas: Canvas) {
        baseCache?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        val liveIsHighlighter = activeStyle.tool == InkTool.HIGHLIGHTER
        if (livePoints.isNotEmpty() && liveIsHighlighter) drawLive(canvas)
        inkCache?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        if (livePoints.isNotEmpty() && !liveIsHighlighter) drawLive(canvas)
    }

    private fun drawLive(canvas: Canvas) {
        canvas.save()
        canvas.concat(pageToView)
        canvas.clipRect(pageRect)
        StrokeRenderer.drawPoints(canvas, livePoints, activeStyle, inkPaint)
        canvas.restore()
    }

    // ------------------------------------------------------------------ entrada táctil

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val palm = StylusInput.palmRejection
        tapDetector.onTouchEvent(ev, palm.fingersBlocked(ev.eventTime))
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
        activeStyle = currentStyle
        strokeStartTime = ev.eventTime
        livePoints.clear()
        addPoint(ev.getX(idx), ev.getY(idx), pressureOf(ev, idx, isStylus), ev.eventTime,
            ev.getAxisValue(MotionEvent.AXIS_TILT, idx), ev.getAxisValue(MotionEvent.AXIS_ORIENTATION, idx), first = true)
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

    private fun addPoint(
        vx: Float, vy: Float, pressure: Float, time: Long, tilt: Float, orientation: Float,
        first: Boolean = false,
    ) {
        mapBuf[0] = vx
        mapBuf[1] = vy
        viewToPage.mapPoints(mapBuf)
        rawLastX = mapBuf[0]
        rawLastY = mapBuf[1]
        rawLastPressure = pressure
        rawLastTime = time
        // Suavizado exponencial: cada punto se acerca solo una fracción hacia la posición real.
        // Con smoothing = 0 la fracción es 1 (sin suavizado); con 10 es 0,4.
        if (first) {
            smoothX = rawLastX
            smoothY = rawLastY
        } else {
            val k = 1f - smoothing.coerceIn(0, ToolDefaults.MAX_SMOOTHING) * 0.06f
            smoothX += k * (rawLastX - smoothX)
            smoothY += k * (rawLastY - smoothY)
        }
        // Descarta muestras casi idénticas (< medio píxel) para no inflar el trazo.
        if (!first && livePoints.isNotEmpty() && hypot(vx - lastViewX, vy - lastViewY) < 0.5f) return
        lastViewX = vx
        lastViewY = vy
        livePoints += StrokePoint(smoothX, smoothY, pressure, time - strokeStartTime, tilt, orientation)
    }

    private fun finishStroke() {
        if (livePoints.isNotEmpty()) {
            // Con suavizado el trazo queda un poco atrás del lápiz: se cierra en la posición real.
            if (smoothing > 0 && livePoints.size > 1) {
                val last = livePoints.last()
                if (last.x != rawLastX || last.y != rawLastY) {
                    livePoints += last.copy(x = rawLastX, y = rawLastY, pressure = rawLastPressure,
                        timeMs = rawLastTime - strokeStartTime)
                }
            }
            val stroke = Stroke(activeStyle, ArrayList(livePoints))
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
