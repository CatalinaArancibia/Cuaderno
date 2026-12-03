package cl.catalina.cuaderno.ink

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import cl.catalina.cuaderno.editor.Geometry
import cl.catalina.cuaderno.input.MultiFingerTapDetector
import cl.catalina.cuaderno.input.PalmRejection
import cl.catalina.cuaderno.input.StylusInput
import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.StrokePoint
import cl.catalina.cuaderno.ink.model.StrokeStyle
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.ceil
import kotlin.math.hypot

/**
 * Lienzo de dibujo (una View clásica de Android, que Compose muestra con AndroidView).
 *
 * Capas, de abajo hacia arriba:
 *  1. [baseCache]: mesa + hoja + trazos de destacador.
 *  2. el trazo de destacador en curso.
 *  3. [inkCache]: el resto de la tinta (transparente donde no hay trazos).
 *  4. el trazo de tinta en curso, el cursor del borrador y el lazo.
 * Así el destacador siempre queda DEBAJO de la tinta, sin importar el orden en que se dibujó.
 *
 * Rendimiento:
 *  - Los trazos terminados se dibujan una vez en las cachés (del tamaño de la pantalla).
 *  - Al borrar solo se repinta el rectángulo afectado ([renderRegion]).
 *  - Durante el pellizco NO se redibujan trazos: se estiran las cachés actuales y, para las zonas
 *    que van apareciendo, una miniatura de la página completa ([overview]). Al soltar los dedos
 *    se regeneran las cachés con nitidez para el nuevo zoom.
 */
@SuppressLint("ViewConstructor")
class DrawingView(context: Context) : View(context) {

    // ------------------------------------------------------------------ API para Compose / ViewModel

    var onStrokeFinished: ((Stroke) -> Unit)? = null
    /** Trazos borrados en un gesto (se registra como un solo paso de deshacer). */
    var onStrokesErased: ((Set<Stroke>) -> Unit)? = null
    var onUndoGesture: (() -> Unit)? = null
    var onRedoGesture: (() -> Unit)? = null

    var currentStyle: StrokeStyle = StrokeStyle(InkTool.BALLPOINT, Color.BLACK, 1.4f)
    var smoothing: Int = 0

    /** ¿Está elegido el borrador en la barra? (El botón lateral lo activa temporalmente igual.) */
    var eraserSelected: Boolean = false
    var eraserMode: EraserMode = EraserMode.CIRCLE
    /** Diámetro del círculo del borrador en dp de pantalla. */
    var eraserSizeDp: Float = ToolDefaults.DEFAULT_ERASER_SIZE

    /** false mientras la página se carga: se ignoran los toques para no perder trazos. */
    var inputEnabled: Boolean = true

    fun resetZoom() {
        viewport.fit()
        rebuildCaches()
        invalidate()
    }

    fun setStrokes(list: List<Stroke>) {
        if (sameStrokes(list, strokes)) {
            strokes = list
            return
        }
        strokes = list
        rebuildCaches()
        renderOverview(null)
        invalidate()
    }

    // ------------------------------------------------------------------ estado

    private val density = resources.displayMetrics.density
    private val viewport = Viewport(density)
    private var strokes: List<Stroke> = emptyList()

    private val pageRect = RectF(0f, 0f, PageGeometry.WIDTH, PageGeometry.HEIGHT)
    private val mapBuf = FloatArray(2)
    private val tmpMatrix = Matrix()
    private val tmpRectF = RectF()
    private val tmpRect = Rect()

    // Cachés
    private var baseCache: Bitmap? = null
    private var inkCache: Bitmap? = null
    /** Matriz con la que se generaron las cachés (difiere de la actual solo durante el pellizco). */
    private val cacheMatrix = Matrix()
    /** Miniatura de la página completa (a la escala de "ajustar"), para el pellizco. */
    private var overview: Bitmap? = null
    private val overviewMatrix = Matrix()

    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val deskColor = 0xFFE6E2DA.toInt()
    private val pagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(6f * density, 0f, 2f * density, 0x40000000)
    }
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = 0xFF5F6368.toInt()
    }
    private val cursorFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x22FFFFFF }
    private val lassoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = 0xFFD32F2F.toInt()
        pathEffect = DashPathEffect(floatArrayOf(8f * density, 6f * density), 0f)
    }
    private val lassoFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x14D32F2F }
    private val lassoPath = Path()

    // Gesto en curso
    private enum class Mode { NONE, INK, ERASE, TRANSFORM }
    private var mode = Mode.NONE
    private var activePointerId = NO_POINTER
    private var activeIsStylus = false
    private var activeStyle = currentStyle

    // Trazo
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

    // Borrador
    private var activeEraserMode = EraserMode.CIRCLE
    private var eraseLastX = 0f // en coordenadas de página
    private var eraseLastY = 0f
    private val erasedInGesture: MutableSet<Stroke> = Collections.newSetFromMap(IdentityHashMap())
    private val lassoPoints = ArrayList<Float>(512) // x,y alternados, en página
    /** Posición del cursor circular en pantalla (tocando o en hover); NaN = oculto. */
    private var cursorX = Float.NaN
    private var cursorY = Float.NaN

    // Pellizco (zoom/desplazamiento)
    private var pinchCandidate = false
    private var pinchId1 = NO_POINTER
    private var pinchId2 = NO_POINTER
    private var pinchStartCx = 0f
    private var pinchStartCy = 0f
    private var pinchStartSpan = 0f
    private var pinchPrevCx = 0f
    private var pinchPrevCy = 0f
    private var pinchPrevSpan = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    private val tapDetector = MultiFingerTapDetector(slopPx = touchSlop * 1.5f) { fingers ->
        if (fingers == 2) onUndoGesture?.invoke() else onRedoGesture?.invoke()
    }

    // Eventos de hover (llegan por StylusInput, ver MainActivity) para mostrar el cursor del borrador.
    private val locationInWindow = IntArray(2)
    private val hoverListener: (MotionEvent) -> Unit = listener@{ ev ->
        val a = ev.actionMasked
        if (a != MotionEvent.ACTION_HOVER_ENTER && a != MotionEvent.ACTION_HOVER_MOVE &&
            a != MotionEvent.ACTION_HOVER_EXIT
        ) return@listener
        if (!PalmRejection.isStylusTool(ev.getToolType(0))) return@listener
        if (mode != Mode.NONE) return@listener
        val show = a != MotionEvent.ACTION_HOVER_EXIT && wantsEraser(ev, 0) && eraserMode == EraserMode.CIRCLE
        getLocationInWindow(locationInWindow)
        if (show) {
            cursorX = ev.getX(0) - locationInWindow[0]
            cursorY = ev.getY(0) - locationInWindow[1]
        } else {
            cursorX = Float.NaN
        }
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        StylusInput.addListener(hoverListener)
    }

    override fun onDetachedFromWindow() {
        StylusInput.removeListener(hoverListener)
        super.onDetachedFromWindow()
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
        viewport.setViewSize(w, h)
        baseCache?.recycle()
        inkCache?.recycle()
        overview?.recycle()
        baseCache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        inkCache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val s = viewport.fitScale
        overview = Bitmap.createBitmap(
            ceil(PageGeometry.WIDTH * s).toInt().coerceAtLeast(1),
            ceil(PageGeometry.HEIGHT * s).toInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
        overviewMatrix.setScale(s, s)
        rebuildCaches()
        renderOverview(null)
    }

    private enum class Layer { BASE, INK }

    /** Regenera las cachés completas para la matriz actual. */
    private fun rebuildCaches() {
        cacheMatrix.set(viewport.pageToView)
        renderLayer(Layer.BASE, null)
        renderLayer(Layer.INK, null)
    }

    /** Repinta solo [region] (coordenadas de página) en todas las cachés. */
    private fun renderRegion(region: RectF) {
        renderLayer(Layer.BASE, region)
        renderLayer(Layer.INK, region)
        renderOverview(region)
    }

    private fun renderLayer(layer: Layer, region: RectF?) {
        val bmp = (if (layer == Layer.BASE) baseCache else inkCache) ?: return
        val c = Canvas(bmp)
        if (region != null) {
            tmpRectF.set(region)
            cacheMatrix.mapRect(tmpRectF)
            tmpRectF.roundOut(tmpRect)
            tmpRect.inset(-2, -2)
            c.clipRect(tmpRect)
        }
        if (layer == Layer.BASE) c.drawColor(deskColor) else c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        c.concat(cacheMatrix)
        if (layer == Layer.BASE) c.drawRect(pageRect, pagePaint)
        c.clipRect(pageRect)
        val wantHighlighter = layer == Layer.BASE
        for (s in strokes) {
            if ((s.style.tool == InkTool.HIGHLIGHTER) != wantHighlighter) continue
            if (region != null && !RectF.intersects(s.bounds, region)) continue
            StrokeRenderer.draw(c, s, inkPaint)
        }
    }

    private fun renderOverview(region: RectF?) {
        val bmp = overview ?: return
        val c = Canvas(bmp)
        c.concat(overviewMatrix)
        if (region != null) c.clipRect(region)
        c.drawColor(Color.WHITE)
        for (pass in 0..1) {
            for (s in strokes) {
                if ((s.style.tool == InkTool.HIGHLIGHTER) != (pass == 0)) continue
                if (region != null && !RectF.intersects(s.bounds, region)) continue
                StrokeRenderer.draw(c, s, inkPaint)
            }
        }
    }

    /** Agrega un trazo nuevo a las cachés sin repintar todo. */
    private fun drawIntoCaches(stroke: Stroke) {
        val target = (if (stroke.style.tool == InkTool.HIGHLIGHTER) baseCache else inkCache) ?: return
        Canvas(target).apply {
            concat(cacheMatrix)
            clipRect(pageRect)
            StrokeRenderer.draw(this, stroke, inkPaint)
        }
        // En la miniatura todo va en una capa: un destacador nuevo debe quedar bajo la tinta.
        if (stroke.style.tool == InkTool.HIGHLIGHTER) renderOverview(stroke.bounds)
        else overview?.let { Canvas(it).apply { concat(overviewMatrix); StrokeRenderer.draw(this, stroke, inkPaint) } }
    }

    // ------------------------------------------------------------------ dibujo en pantalla

    override fun onDraw(canvas: Canvas) {
        if (mode == Mode.TRANSFORM) {
            drawDuringTransform(canvas)
            return
        }
        baseCache?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        val liveIsHighlighter = activeStyle.tool == InkTool.HIGHLIGHTER
        if (mode == Mode.INK && liveIsHighlighter) drawLive(canvas)
        inkCache?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        if (mode == Mode.INK && !liveIsHighlighter) drawLive(canvas)

        if (mode == Mode.ERASE && activeEraserMode == EraserMode.LASSO) drawLasso(canvas)
        if (!cursorX.isNaN()) {
            val r = eraserSizeDp * density / 2f
            canvas.drawCircle(cursorX, cursorY, r, cursorFill)
            canvas.drawCircle(cursorX, cursorY, r, cursorPaint)
        }
    }

    /** Durante el pellizco: miniatura de fondo + cachés estiradas con la nueva matriz. */
    private fun drawDuringTransform(canvas: Canvas) {
        canvas.drawColor(deskColor)
        overview?.let {
            // miniatura (px) → página → pantalla
            overviewMatrix.invert(tmpMatrix)
            tmpMatrix.postConcat(viewport.pageToView)
            canvas.drawBitmap(it, tmpMatrix, bitmapPaint)
        }
        // caché (px antiguos) → página → pantalla nueva
        cacheMatrix.invert(tmpMatrix)
        tmpMatrix.postConcat(viewport.pageToView)
        canvas.save()
        canvas.concat(tmpMatrix)
        // La caché base incluye la "mesa"; se recorta a la hoja para no tapar la miniatura.
        tmpRectF.set(pageRect)
        cacheMatrix.mapRect(tmpRectF)
        canvas.clipRect(tmpRectF)
        baseCache?.let { canvas.drawBitmap(it, 0f, 0f, bitmapPaint) }
        inkCache?.let { canvas.drawBitmap(it, 0f, 0f, bitmapPaint) }
        canvas.restore()
    }

    private fun drawLive(canvas: Canvas) {
        if (livePoints.isEmpty()) return
        canvas.save()
        canvas.concat(viewport.pageToView)
        canvas.clipRect(pageRect)
        StrokeRenderer.drawPoints(canvas, livePoints, activeStyle, inkPaint)
        canvas.restore()
    }

    private fun drawLasso(canvas: Canvas) {
        if (lassoPoints.size < 4) return
        lassoPath.reset()
        for (i in 0 until lassoPoints.size / 2) {
            mapBuf[0] = lassoPoints[2 * i]
            mapBuf[1] = lassoPoints[2 * i + 1]
            viewport.pageToView.mapPoints(mapBuf)
            if (i == 0) lassoPath.moveTo(mapBuf[0], mapBuf[1]) else lassoPath.lineTo(mapBuf[0], mapBuf[1])
        }
        lassoPath.close()
        canvas.drawPath(lassoPath, lassoFill)
        canvas.drawPath(lassoPath, lassoPaint)
    }

    // ------------------------------------------------------------------ entrada táctil

    /**
     * ¿Este puntero debe borrar? Sí si es la punta "borrador" del lápiz, si se mantiene el
     * botón lateral, o si el borrador está elegido en la barra.
     */
    private fun wantsEraser(ev: MotionEvent, idx: Int): Boolean {
        val tool = ev.getToolType(idx)
        if (tool == MotionEvent.TOOL_TYPE_ERASER) return true
        if (tool == MotionEvent.TOOL_TYPE_STYLUS && sideButtonPressed(ev)) return true
        return eraserSelected
    }

    private fun sideButtonPressed(ev: MotionEvent) =
        ev.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_STYLUS_SECONDARY or
            MotionEvent.BUTTON_SECONDARY) != 0

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!inputEnabled && mode == Mode.NONE) return true
        val palm = StylusInput.palmRejection
        val blocked = palm.fingersBlocked(ev.eventTime)
        tapDetector.onTouchEvent(ev, blocked)

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = ev.actionIndex
                if (PalmRejection.isStylusTool(ev.getToolType(idx))) {
                    // El lápiz siempre gana sobre cualquier gesto de dedos.
                    abortFingerGestures()
                    if (mode == Mode.NONE) beginPointer(ev, idx, isStylus = true)
                } else {
                    onFingerDown(ev, idx, blocked)
                }
            }

            MotionEvent.ACTION_MOVE -> when (mode) {
                Mode.INK, Mode.ERASE -> {
                    if (!activeIsStylus && blocked) {
                        cancelActive() // apareció el lápiz mientras "dibujaba" un dedo: era la palma
                    } else {
                        val idx = ev.findPointerIndex(activePointerId)
                        if (idx >= 0) {
                            // Botón lateral presionado a mitad de un trazo: se termina y empieza a borrar.
                            if (mode == Mode.INK && activeIsStylus && sideButtonPressed(ev)) {
                                finishActive()
                                beginPointer(ev, idx, isStylus = true)
                            } else if (mode == Mode.INK) {
                                addSamples(ev, idx)
                            } else {
                                eraseSamples(ev, idx)
                            }
                            invalidate()
                        }
                    }
                }
                Mode.TRANSFORM -> if (blocked) endTransform() else updatePinch(ev)
                Mode.NONE -> if (pinchCandidate) {
                    if (blocked) pinchCandidate = false else maybeStartTransform(ev)
                }
            }

            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                val idx = ev.actionIndex
                val id = ev.getPointerId(idx)
                when {
                    (mode == Mode.INK || mode == Mode.ERASE) && id == activePointerId -> {
                        // Desde Android 13 el sistema marca con FLAG_CANCELED los toques que detecta como palma.
                        val canceled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            (ev.flags and MotionEvent.FLAG_CANCELED) != 0
                        if (canceled && mode == Mode.INK) cancelActive() else {
                            if (mode == Mode.INK) addSamples(ev, idx) else eraseSamples(ev, idx)
                            finishActive()
                        }
                    }
                    id == pinchId1 || id == pinchId2 -> {
                        if (mode == Mode.TRANSFORM) endTransform()
                        pinchCandidate = false
                        pinchId1 = NO_POINTER
                        pinchId2 = NO_POINTER
                    }
                }
                if (ev.actionMasked == MotionEvent.ACTION_UP) {
                    if (mode == Mode.TRANSFORM) endTransform()
                    pinchCandidate = false
                    cursorX = Float.NaN // si el lápiz sigue en hover, el listener lo vuelve a mostrar
                    invalidate()
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelActive()
                if (mode == Mode.TRANSFORM) endTransform()
                pinchCandidate = false
                cursorX = Float.NaN
                invalidate()
            }
        }
        return true
    }

    private fun onFingerDown(ev: MotionEvent, idx: Int, blocked: Boolean) {
        val palm = StylusInput.palmRejection
        val fingers = fingerIndices(ev)
        if (fingers.size >= 2) {
            // Un segundo dedo convierte el gesto en pellizco: se descarta lo que hacía el primero.
            if ((mode == Mode.INK || mode == Mode.ERASE) && !activeIsStylus) cancelActive()
            if (mode == Mode.NONE && !blocked) {
                pinchCandidate = true
                pinchId1 = ev.getPointerId(fingers[0])
                pinchId2 = ev.getPointerId(fingers[1])
                pinchStartCx = centroidX(ev); pinchStartCy = centroidY(ev); pinchStartSpan = span(ev)
                pinchPrevCx = pinchStartCx; pinchPrevCy = pinchStartCy; pinchPrevSpan = pinchStartSpan
            }
        } else if (mode == Mode.NONE && palm.allowFingerDrawing && ev.pointerCount == 1 && !blocked) {
            beginPointer(ev, idx, isStylus = false)
        }
    }

    private fun fingerIndices(ev: MotionEvent): List<Int> {
        val out = ArrayList<Int>(ev.pointerCount)
        for (i in 0 until ev.pointerCount) {
            if (ev.actionMasked == MotionEvent.ACTION_POINTER_UP && i == ev.actionIndex) continue
            if (!PalmRejection.isStylusTool(ev.getToolType(i))) out += i
        }
        return out
    }

    /** Empieza un trazo o un borrado, según la herramienta y el botón lateral. */
    private fun beginPointer(ev: MotionEvent, idx: Int, isStylus: Boolean) {
        activePointerId = ev.getPointerId(idx)
        activeIsStylus = isStylus
        if (wantsEraser(ev, idx)) {
            mode = Mode.ERASE
            activeEraserMode = eraserMode
            erasedInGesture.clear()
            lassoPoints.clear()
            toPage(ev.getX(idx), ev.getY(idx))
            eraseLastX = mapBuf[0]
            eraseLastY = mapBuf[1]
            if (activeEraserMode == EraserMode.LASSO) {
                lassoPoints += eraseLastX; lassoPoints += eraseLastY
                cursorX = Float.NaN
            } else {
                cursorX = ev.getX(idx); cursorY = ev.getY(idx)
                eraseAlong(eraseLastX, eraseLastY)
            }
        } else {
            mode = Mode.INK
            cursorX = Float.NaN
            activeStyle = currentStyle
            strokeStartTime = ev.eventTime
            livePoints.clear()
            addPoint(ev.getX(idx), ev.getY(idx), pressureOf(ev, idx, isStylus), ev.eventTime,
                ev.getAxisValue(MotionEvent.AXIS_TILT, idx), ev.getAxisValue(MotionEvent.AXIS_ORIENTATION, idx),
                first = true)
        }
        invalidate()
    }

    private fun finishActive() {
        when (mode) {
            Mode.INK -> finishStroke()
            Mode.ERASE -> finishErase()
            else -> {}
        }
        mode = Mode.NONE
        activePointerId = NO_POINTER
        livePoints.clear()
        invalidate()
    }

    private fun cancelActive() {
        if (mode == Mode.ERASE) {
            lassoPoints.clear() // un lazo anulado no borra nada
            finishErase() // lo que el círculo ya borró se queda borrado (y se puede deshacer)
        }
        if (mode == Mode.INK || mode == Mode.ERASE) mode = Mode.NONE
        activePointerId = NO_POINTER
        livePoints.clear()
        lassoPoints.clear()
        invalidate()
    }

    private fun abortFingerGestures() {
        if ((mode == Mode.INK || mode == Mode.ERASE) && !activeIsStylus) cancelActive()
        if (mode == Mode.TRANSFORM) endTransform()
        pinchCandidate = false
    }

    private fun toPage(vx: Float, vy: Float) {
        mapBuf[0] = vx
        mapBuf[1] = vy
        viewport.viewToPage.mapPoints(mapBuf)
    }

    // ------------------------------------------------------------------ trazo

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
        toPage(vx, vy)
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
        if (livePoints.isEmpty()) return
        // Con suavizado el trazo queda un poco atrás del lápiz: se cierra en la posición real.
        if (smoothing > 0 && livePoints.size > 1) {
            val last = livePoints.last()
            if (last.x != rawLastX || last.y != rawLastY) {
                livePoints += last.copy(x = rawLastX, y = rawLastY, pressure = rawLastPressure,
                    timeMs = rawLastTime - strokeStartTime)
            }
        }
        val stroke = Stroke(activeStyle, ArrayList(livePoints))
        drawIntoCaches(stroke)
        strokes = strokes + stroke
        onStrokeFinished?.invoke(stroke)
    }

    // ------------------------------------------------------------------ borrador

    private fun eraseSamples(ev: MotionEvent, idx: Int) {
        for (h in 0 until ev.historySize) {
            toPage(ev.getHistoricalX(idx, h), ev.getHistoricalY(idx, h))
            eraseStep(mapBuf[0], mapBuf[1])
        }
        toPage(ev.getX(idx), ev.getY(idx))
        eraseStep(mapBuf[0], mapBuf[1])
        if (activeEraserMode == EraserMode.CIRCLE) {
            cursorX = ev.getX(idx); cursorY = ev.getY(idx)
        }
    }

    private fun eraseStep(px: Float, py: Float) {
        if (activeEraserMode == EraserMode.LASSO) {
            lassoPoints += px; lassoPoints += py
        } else {
            eraseAlong(px, py)
        }
    }

    /** Borrador circular: elimina todo trazo que toque el círculo en su recorrido desde el punto anterior. */
    private fun eraseAlong(px: Float, py: Float) {
        val r = eraserSizeDp * density / 2f / viewport.scale
        var dirty: RectF? = null
        val hit = ArrayList<Stroke>()
        for (s in strokes) {
            if (Geometry.strokeHitBySweptCircle(s, eraseLastX, eraseLastY, px, py, r)) {
                hit += s
                if (dirty == null) dirty = RectF(s.bounds) else dirty.union(s.bounds)
            }
        }
        eraseLastX = px
        eraseLastY = py
        if (hit.isNotEmpty()) removeStrokes(hit, dirty!!)
    }

    private fun removeStrokes(hit: List<Stroke>, dirty: RectF) {
        val gone: MutableSet<Stroke> = Collections.newSetFromMap(IdentityHashMap())
        gone.addAll(hit)
        erasedInGesture.addAll(hit)
        strokes = strokes.filterNot { it in gone }
        renderRegion(dirty)
    }

    private fun finishErase() {
        if (activeEraserMode == EraserMode.LASSO && lassoPoints.size >= 6) {
            val poly = lassoPoints.toFloatArray()
            val bounds = Geometry.polygonBounds(poly)
            var dirty: RectF? = null
            val inside = strokes.filter { Geometry.strokeInsideLasso(it, poly, bounds) }
            for (s in inside) if (dirty == null) dirty = RectF(s.bounds) else dirty.union(s.bounds)
            if (inside.isNotEmpty()) removeStrokes(inside, dirty!!)
        }
        lassoPoints.clear()
        if (erasedInGesture.isNotEmpty()) {
            val erased: MutableSet<Stroke> = Collections.newSetFromMap(IdentityHashMap())
            erased.addAll(erasedInGesture)
            erasedInGesture.clear()
            onStrokesErased?.invoke(erased)
        }
    }

    // ------------------------------------------------------------------ zoom y desplazamiento

    private fun pinchIndices(ev: MotionEvent): Pair<Int, Int>? {
        val i1 = ev.findPointerIndex(pinchId1)
        val i2 = ev.findPointerIndex(pinchId2)
        return if (i1 < 0 || i2 < 0) null else i1 to i2
    }

    private fun centroidX(ev: MotionEvent): Float {
        val (a, b) = pinchIndicesOrFirst(ev)
        return (ev.getX(a) + ev.getX(b)) / 2f
    }

    private fun centroidY(ev: MotionEvent): Float {
        val (a, b) = pinchIndicesOrFirst(ev)
        return (ev.getY(a) + ev.getY(b)) / 2f
    }

    private fun span(ev: MotionEvent): Float {
        val (a, b) = pinchIndicesOrFirst(ev)
        return hypot(ev.getX(a) - ev.getX(b), ev.getY(a) - ev.getY(b)).coerceAtLeast(1f)
    }

    private fun pinchIndicesOrFirst(ev: MotionEvent): Pair<Int, Int> {
        pinchIndices(ev)?.let { return it }
        val f = fingerIndices(ev)
        return f[0] to f[1]
    }

    /** El pellizco empieza solo tras moverse más que el umbral, para no chocar con los toques de 2/3 dedos. */
    private fun maybeStartTransform(ev: MotionEvent) {
        if (pinchIndices(ev) == null) { pinchCandidate = false; return }
        val cx = centroidX(ev); val cy = centroidY(ev); val sp = span(ev)
        if (hypot(cx - pinchStartCx, cy - pinchStartCy) > touchSlop || kotlin.math.abs(sp - pinchStartSpan) > touchSlop) {
            pinchCandidate = false
            mode = Mode.TRANSFORM
            cursorX = Float.NaN
            pinchPrevCx = cx; pinchPrevCy = cy; pinchPrevSpan = sp
            invalidate()
        }
    }

    private fun updatePinch(ev: MotionEvent) {
        if (pinchIndices(ev) == null) { endTransform(); return }
        val cx = centroidX(ev); val cy = centroidY(ev); val sp = span(ev)
        viewport.transform(pinchPrevCx, pinchPrevCy, sp / pinchPrevSpan, cx - pinchPrevCx, cy - pinchPrevCy)
        pinchPrevCx = cx; pinchPrevCy = cy; pinchPrevSpan = sp
        invalidate()
    }

    private fun endTransform() {
        mode = Mode.NONE
        pinchCandidate = false
        rebuildCaches() // nitidez para el nuevo zoom
        invalidate()
    }

    private companion object {
        const val NO_POINTER = -1
        const val FINGER_PRESSURE = 0.5f
    }
}
