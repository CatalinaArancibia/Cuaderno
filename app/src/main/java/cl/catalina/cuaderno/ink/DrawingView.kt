package cl.catalina.cuaderno.ink

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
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
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import cl.catalina.cuaderno.editor.Affine
import cl.catalina.cuaderno.editor.ElementTransform
import cl.catalina.cuaderno.editor.Geometry
import cl.catalina.cuaderno.editor.ShapeRecognizer
import cl.catalina.cuaderno.input.InputLog
import cl.catalina.cuaderno.input.MultiFingerTapDetector
import cl.catalina.cuaderno.input.PalmRejection
import cl.catalina.cuaderno.input.StylusInput
import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.LineStyle
import cl.catalina.cuaderno.ink.model.PageElement
import cl.catalina.cuaderno.ink.model.ShapeElement
import cl.catalina.cuaderno.ink.model.ShapeKind
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.StrokePoint
import cl.catalina.cuaderno.ink.model.StrokeStyle
import cl.catalina.cuaderno.ink.model.TextElement
import cl.catalina.cuaderno.pdf.PdfBitmap
import cl.catalina.cuaderno.pdf.PdfPageRef
import cl.catalina.cuaderno.pdf.PdfRenderService
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Lienzo de dibujo (una View clásica de Android, que Compose muestra con AndroidView).
 *
 * Capas, de abajo hacia arriba:
 *  1. [baseCache]: mesa + hoja (con su patrón, o la página del PDF de fondo) + elementos
 *     "bajo la tinta" (destacador).
 *  2. el elemento de destacador en curso.
 *  3. [inkCache]: el resto de los elementos (transparente donde no hay nada).
 *  4. el elemento en curso, el cursor del borrador y el lazo.
 * Así el destacador siempre queda DEBAJO de la tinta, sin importar el orden en que se dibujó.
 *
 * Rendimiento:
 *  - Los elementos terminados se dibujan una vez en las cachés (del tamaño de la pantalla).
 *  - Al borrar solo se repinta el rectángulo afectado ([renderRegion]).
 *  - Durante el pellizco NO se redibuja nada: se estiran las cachés actuales y, para las zonas
 *    que van apareciendo, una miniatura de la página completa ([overview]). Al soltar los dedos
 *    se regeneran las cachés con nitidez para el nuevo zoom.
 */
@SuppressLint("ViewConstructor")
class DrawingView(context: Context) : View(context) {

    // ------------------------------------------------------------------ API para Compose / ViewModel

    /** Un elemento nuevo terminado (trazo, figura perfecta o línea divisoria). */
    var onElementAdded: ((PageElement) -> Unit)? = null
    /** Elementos borrados en un gesto (se registra como un solo paso de deshacer). */
    var onElementsErased: ((Set<PageElement>) -> Unit)? = null
    /** Resultado del lazo de selección (vacío = se tocó fuera y se deseleccionó). */
    var onSelectionChanged: ((Set<Long>) -> Unit)? = null
    /** Los elementos seleccionados se movieron, escalaron o giraron (mismos ids, objetos nuevos). */
    var onSelectionTransformed: ((List<PageElement>) -> Unit)? = null
    /** Rectángulo de la selección en coordenadas de la vista (para ubicar el menú); null = ocultar. */
    var onSelectionRect: ((RectF?) -> Unit)? = null
    /** Empezó (true) o terminó (false) un trazo de tinta: para no "embellecer" mientras se escribe. */
    var onInkActiveChanged: ((Boolean) -> Unit)? = null
    /** Con el lazo, se tocó (sin arrastrar) un bloque de texto: abrir su edición. */
    var onTextTapped: ((Long) -> Unit)? = null
    /** Se tocó la página con resaltado de búsqueda visible (el resaltado se quita). */
    var onHighlightsDismissed: (() -> Unit)? = null
    var onUndoGesture: (() -> Unit)? = null
    var onRedoGesture: (() -> Unit)? = null
    /** Se deslizó un dedo para pasar de página: +1 = siguiente, -1 = anterior. */
    var onSwipePage: ((Int) -> Unit)? = null
    /** ¿Hay página anterior / siguiente? (al deslizar hacia donde no hay, la hoja "resiste"). */
    var hasPrevPage = false
    var hasNextPage = false

    var selection: ToolSelection = ToolSelection.INK
    var currentStyle: StrokeStyle = StrokeStyle(InkTool.BALLPOINT, Color.BLACK, 1.4f)
    var smoothing: Int = 0
    var eraserMode: EraserMode = EraserMode.CIRCLE
    /** Diámetro del círculo del borrador en dp de pantalla. */
    var eraserSizeDp: Float = ToolDefaults.DEFAULT_ERASER_SIZE
    var lineColor: Int = Color.BLACK
    var lineWidth: Float = ToolDefaults.DEFAULT_LINE_WIDTH
    var lineStyle: LineStyle = LineStyle.SOLID
    /** Figuras perfectas al mantener el lápiz quieto al final del trazo. */
    var shapesEnabled: Boolean = true

    /** false mientras la página se carga: se ignoran los toques para no perder trazos. */
    var inputEnabled: Boolean = true

    /** Al salir del editor: se sueltan los callbacks (el lienzo vive lo mismo que la Activity). */
    fun clearCallbacks() {
        cancelActive()
        onElementAdded = null
        onElementsErased = null
        onSelectionChanged = null
        onSelectionTransformed = null
        onSelectionRect = null
        onInkActiveChanged = null
        onTextTapped = null
        onHighlightsDismissed = null
        onUndoGesture = null
        onRedoGesture = null
        onSwipePage = null
        // El lienzo sigue vivo en la biblioteca: se suelta el PDF para no ocupar memoria.
        pdfRef = null
        pdfFull = null
        pdfDetail = null
    }

    fun resetZoom() {
        viewport.fit()
        rebuildCaches()
        reportSelectionRect()
        invalidate()
    }

    fun setElements(list: List<PageElement>) {
        if (sameElements(list, elements)) {
            elements = list
            return
        }
        elements = list
        updateSelectedElements()
        rebuildCaches()
        renderOverview(null)
        reportSelectionRect()
        invalidate()
    }

    /** Renglones resaltados por la búsqueda (coordenadas de página). */
    fun setHighlights(rects: List<RectF>) {
        if (rects === highlights) return
        highlights = rects
        invalidate()
    }

    /**
     * Elementos seleccionados: salen de las cachés y se dibujan "en vivo" encima, para poder
     * moverlos sin redibujar el resto de la página.
     */
    fun setSelection(ids: Set<Long>) {
        if (ids == selectedIds) return
        val oldBounds = selectionBounds?.let { RectF(it) }
        selectedIds = ids
        updateSelectedElements()
        val region = oldBounds ?: selectionBounds?.let { RectF(it) }
        selectionBounds?.let { region?.union(it) }
        region?.let { renderRegion(it) }
        reportSelectionRect()
        invalidate()
    }

    fun setPaper(spec: PaperSpec) {
        if (spec == paper) return
        paper = spec
        pagePaint.color = spec.color.argb
        rebuildCachesSoon()
    }

    /**
     * Tamaño de la página (en puntos) y página de PDF de fondo (null = hoja normal).
     * Si cambia el tamaño, la vista vuelve a "ajustar" la página completa.
     */
    fun setPageSetup(width: Float, height: Float, pdf: PdfPageRef?) {
        val sizeChanged = width != pageRect.width() || height != pageRect.height()
        if (!sizeChanged && pdf == pdfRef) return
        if (pdf != pdfRef) {
            pdfRef = pdf
            pdfFull = null
            pdfDetail = null
            PdfRenderService.cancelDetail()
        }
        if (sizeChanged) {
            pageRect.set(0f, 0f, width, height)
            viewport.setPageSize(width, height)
            createOverview()
            reportSelectionRect()
        }
        // Si la página ya está en la caché de PDF, se ve en este mismo cuadro.
        pdf?.let { ref -> PdfRenderService.cachedFull(ref, viewport.fitScale)?.let { pdfFull = it } }
        rebuildCachesSoon()
        requestPdfFull()
    }

    /** Siguiente página del PDF a pre-renderizar (para pasar de página sin esperar). */
    fun prefetchPdf(ref: PdfPageRef?, width: Float, height: Float) {
        if (ref == null || this.width == 0) return
        val s = viewport.fitScaleFor(width, height)
        if (s > 0f) PdfRenderService.prefetchFull(ref, width, height, s)
    }

    // ------------------------------------------------------------------ estado

    private val density = resources.displayMetrics.density
    private val viewport = Viewport(density)
    private var elements: List<PageElement> = emptyList()
    private var paper = PaperSpec()
    private var highlights: List<RectF> = emptyList()
    private val highlightFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55FFD54F }
    private val highlightStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = 0xFFF9A825.toInt()
    }

    // Selección
    private var selectedIds: Set<Long> = emptySet()
    private var selectedElements: List<PageElement> = emptyList()
    /** Rectángulo de la selección en coordenadas de página. */
    private var selectionBounds: RectF? = null
    /** Transformación en curso (mientras se arrastra); identidad si no hay gesto. */
    private var selTransform = Affine.IDENTITY
    private val selMatrix = Matrix()
    private var selStartX = 0f // en página
    private var selStartY = 0f
    private val selPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = 0xFF1E88E5.toInt()
        pathEffect = DashPathEffect(floatArrayOf(6f * density, 4f * density), 0f)
    }
    private val selFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x111E88E5 }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1E88E5.toInt() }
    private val handleRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    private val selLassoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = 0xFF1E88E5.toInt()
        pathEffect = DashPathEffect(floatArrayOf(8f * density, 6f * density), 0f)
    }
    private val selLassoFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x141E88E5 }
    private val selPath = Path()

    private val pageRect = RectF(0f, 0f, PageGeometry.WIDTH, PageGeometry.HEIGHT)

    // PDF de fondo: la página completa (a la escala de "ajustar") y, con zoom, la parte visible
    // en alta resolución. Se renderizan en otro hilo (PdfRenderService) y llegan después.
    private var pdfRef: PdfPageRef? = null
    private var pdfFull: PdfBitmap? = null
    private var pdfDetail: PdfBitmap? = null
    private val pdfPagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(6f * density, 0f, 2f * density, 0x40000000)
    }
    private val pdfDst = RectF()
    private var cachesDirty = false
    private val rebuildRunnable = Runnable {
        if (cachesDirty) {
            rebuildCaches()
            renderOverview(null)
            reportSelectionRect()
            invalidate()
        }
    }
    private val mapBuf = FloatArray(2)
    private val tmpMatrix = Matrix()
    private val tmpRectF = RectF()
    private val tmpRect = Rect()

    // Capa del trazo en curso (en píxeles de pantalla). Con bolígrafo y pluma solo se dibujan los
    // tramos NUEVOS en cada evento: el costo por cuadro no crece con el largo del trazo.
    private var liveLayer: Bitmap? = null
    private var liveDrawn = 0
    private var liveLayerDirty = false
    private val livePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    /**
     * true si las cachés quedaron con el zoom anterior (un pellizco interrumpido por el lápiz):
     * se muestran transformadas y se regeneran al terminar el trazo, para no demorar el inicio.
     */
    private var cachesStale = false

    // Cachés
    private var baseCache: Bitmap? = null
    private var inkCache: Bitmap? = null
    /** Matriz con la que se generaron las cachés (difiere de la actual solo durante el pellizco). */
    private val cacheMatrix = Matrix()
    /** Miniatura de la página completa (a la escala de "ajustar"), para el pellizco. */
    private var overview: Bitmap? = null
    private val overviewMatrix = Matrix()

    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG)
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
    private enum class Mode { NONE, INK, LINE, ERASE, TRANSFORM, SELECT_LASSO, SEL_MOVE, SEL_SCALE, SEL_ROTATE }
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

    // Figuras perfectas: si el lápiz queda quieto HOLD_MS, se reconoce la figura.
    private var snappedShape: ShapeElement? = null
    private var holdAnchorX = 0f // en pantalla
    private var holdAnchorY = 0f
    private val holdRunnable = Runnable { onHold() }

    // Línea divisoria en curso
    private var liveLine: ShapeElement? = null
    private var lineStartX = 0f // en página
    private var lineStartY = 0f

    // Borrador
    private var activeEraserMode = EraserMode.CIRCLE
    private var eraseLastX = 0f // en coordenadas de página
    private var eraseLastY = 0f
    private val erasedInGesture: MutableSet<PageElement> = Collections.newSetFromMap(IdentityHashMap())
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

    // Pasar página deslizando un dedo (ver startSwipe). La hoja sigue al dedo mientras se arrastra.
    private var swipeId = NO_POINTER
    private var swipeStartX = 0f
    private var swipeStartY = 0f
    private var swipeStartTime = 0L
    private var swiping = false
    /** Desplazamiento horizontal (px) con que se dibuja la hoja durante el deslizamiento. */
    private var swipeOffset = 0f
    private var swipeAnimator: ValueAnimator? = null
    /** Se pidió cambiar de página y se espera que llegue la nueva (la hoja vieja ya salió). */
    private var awaitingPageSwap = false
    private var swipeDir = 0
    private var shownPageId: Long? = null
    /** Toques más grandes que esto (diámetro) se consideran palma y no pasan la página. */
    private val palmMajorPx = PALM_MAJOR_MM * resources.displayMetrics.xdpi / 25.4f
    private val swipeTimeoutRunnable = Runnable { if (awaitingPageSwap) resetSwipe() }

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
        if (mode != Mode.NONE || visibility != VISIBLE) return@listener
        val show = a != MotionEvent.ACTION_HOVER_EXIT && wantsEraser(ev, 0) && eraserMode == EraserMode.CIRCLE
        if (show) {
            getLocationInWindow(locationInWindow)
            cursorX = ev.getX(0) - locationInWindow[0]
            cursorY = ev.getY(0) - locationInWindow[1]
            invalidate()
        } else if (!cursorX.isNaN()) {
            // Solo se redibuja si había un cursor que ocultar (antes se redibujaba en cada hover).
            cursorX = Float.NaN
            invalidate()
        }
    }

    /** Solo se mide la latencia del lápiz mientras el lienzo está a la vista (en el editor). */
    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        InputLog.measuring = isVisible
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        StylusInput.addListener(hoverListener)
    }

    override fun onDetachedFromWindow() {
        StylusInput.removeListener(hoverListener)
        removeCallbacks(holdRunnable)
        removeCallbacks(rebuildRunnable)
        resetSwipe()
        super.onDetachedFromWindow()
    }

    private fun sameElements(a: List<PageElement>, b: List<PageElement>): Boolean {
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
        liveLayer?.recycle()
        liveLayer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        liveLayerDirty = false
        baseCache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        inkCache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        createOverview()
        rebuildCaches()
        renderOverview(null)
        reportSelectionRect()
        requestPdfFull()
    }

    /** Miniatura de la página completa (para el pellizco), del tamaño de la página actual. */
    private fun createOverview() {
        if (width <= 0) return
        val s = viewport.fitScale
        overview?.recycle()
        overview = Bitmap.createBitmap(
            ceil(pageRect.width() * s).toInt().coerceAtLeast(1),
            ceil(pageRect.height() * s).toInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
        overviewMatrix.setScale(s, s)
    }

    /** Pide regenerar las cachés una sola vez, aunque cambien varias cosas seguidas. */
    private fun rebuildCachesSoon() {
        cachesDirty = true
        removeCallbacks(rebuildRunnable)
        post(rebuildRunnable)
    }

    // ------------------------------------------------------------------ PDF de fondo

    private fun requestPdfFull() {
        val ref = pdfRef ?: return
        if (width == 0) return
        val scale = viewport.fitScale
        if (pdfFull?.let { it.ref == ref && it.scale == scale } == true) return
        PdfRenderService.requestFull(ref, pageRect.width(), pageRect.height(), scale) { result ->
            if (result.ref != pdfRef) return@requestFull
            pdfFull = result
            renderLayer(Layer.BASE, null)
            renderOverview(null)
            invalidate()
        }
    }

    /**
     * Con zoom, pide la parte visible de la página en alta resolución (la página completa se vería
     * borrosa). Se llama cada vez que se regeneran las cachés con una matriz nueva.
     */
    private fun requestPdfDetail() {
        val ref = pdfRef ?: return
        val scale = viewport.scale
        if (scale <= viewport.fitScale * 1.15f) {
            pdfDetail = null
            return
        }
        // Rectángulo visible, en coordenadas de página, recortado a la página.
        val visible = RectF(0f, 0f, width.toFloat(), height.toFloat())
        viewport.viewToPage.mapRect(visible)
        if (!visible.intersect(pageRect)) return
        val d = pdfDetail
        if (d != null && d.ref == ref && d.scale == scale && d.region.contains(visible)) return
        PdfRenderService.requestDetail(ref, visible, scale) { result ->
            if (result.ref != pdfRef || result.scale != viewport.scale || mode == Mode.TRANSFORM) return@requestDetail
            pdfDetail = result
            renderLayer(Layer.BASE, result.region)
            invalidate()
        }
    }

    /** Dibuja la página del PDF (en coordenadas de página) sobre el lienzo [c]. */
    private fun drawPdf(c: Canvas, detail: Boolean) {
        pdfFull?.let { c.drawBitmap(it.bitmap, null, pageRect, bitmapPaint) }
        if (!detail) return
        val d = pdfDetail ?: return
        // El detalle solo sirve con la escala para la que se renderizó.
        if (d.ref != pdfRef || abs(d.scale - matrixScale(cacheMatrix)) > 0.001f * d.scale) return
        pdfDst.set(d.region)
        c.drawBitmap(d.bitmap, null, pdfDst, bitmapPaint)
    }

    private val scaleValues = FloatArray(9)
    private fun matrixScale(m: Matrix): Float {
        m.getValues(scaleValues)
        return scaleValues[Matrix.MSCALE_X]
    }

    private enum class Layer { BASE, INK }

    /** Regenera las cachés completas para la matriz actual. */
    private fun rebuildCaches() {
        cachesStale = false
        cachesDirty = false
        cacheMatrix.set(viewport.pageToView)
        renderLayer(Layer.BASE, null)
        renderLayer(Layer.INK, null)
        requestPdfDetail()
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
        if (layer == Layer.BASE) {
            if (pdfRef != null) {
                c.drawRect(pageRect, pdfPagePaint)
                drawPdf(c, detail = true)
            } else {
                c.drawRect(pageRect, pagePaint)
                PaperRenderer.drawPattern(c, paper, paperPaint, pageRect.width(), pageRect.height())
            }
        }
        c.clipRect(pageRect)
        val wantUnder = layer == Layer.BASE
        for (e in elements) {
            if (e.underInk != wantUnder) continue
            if (e.id in selectedIds) continue
            if (region != null && !RectF.intersects(e.bounds, region)) continue
            ElementRenderer.draw(c, e, inkPaint)
        }
    }

    private fun renderOverview(region: RectF?) {
        val bmp = overview ?: return
        val c = Canvas(bmp)
        c.concat(overviewMatrix)
        if (region != null) c.clipRect(region)
        if (pdfRef != null) {
            c.drawColor(Color.WHITE)
            drawPdf(c, detail = false)
        } else {
            c.drawColor(paper.color.argb)
            PaperRenderer.drawPattern(c, paper, paperPaint, pageRect.width(), pageRect.height())
        }
        for (pass in 0..1) {
            for (e in elements) {
                if (e.underInk != (pass == 0)) continue
                if (e.id in selectedIds) continue
                if (region != null && !RectF.intersects(e.bounds, region)) continue
                ElementRenderer.draw(c, e, inkPaint)
            }
        }
    }

    /** Agrega un elemento nuevo a las cachés sin repintar todo. */
    private fun drawIntoCaches(e: PageElement) {
        val target = (if (e.underInk) baseCache else inkCache) ?: return
        Canvas(target).apply {
            concat(cacheMatrix)
            clipRect(pageRect)
            ElementRenderer.draw(this, e, inkPaint)
        }
        // En la miniatura todo va en una capa: un destacador nuevo debe quedar bajo la tinta.
        if (e.underInk) renderOverview(e.bounds)
        else overview?.let { Canvas(it).apply { concat(overviewMatrix); ElementRenderer.draw(this, e, inkPaint) } }
    }

    // ------------------------------------------------------------------ dibujo en pantalla

    override fun onDraw(canvas: Canvas) {
        InputLog.onCanvasDraw() // medición de "latencia del primer punto" (solo anota un número)
        if (swipeOffset != 0f) {
            // Deslizando para pasar de página: la hoja entera se corre junto con el dedo.
            canvas.drawColor(deskColor)
            canvas.save()
            canvas.translate(swipeOffset, 0f)
            drawContent(canvas)
            canvas.restore()
        } else {
            drawContent(canvas)
        }
    }

    private fun drawContent(canvas: Canvas) {
        if (mode == Mode.TRANSFORM) {
            drawDuringTransform(canvas)
            return
        }
        val liveUnder = liveIsUnderInk()
        if (cachesStale) {
            drawStaleCaches(canvas)
        } else {
            baseCache?.let { canvas.drawBitmap(it, 0f, 0f, null) }
            if (liveUnder) drawLive(canvas)
            inkCache?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        }
        if (!liveUnder || cachesStale) drawLive(canvas)

        drawHighlights(canvas)
        drawSelection(canvas)
        if (mode == Mode.ERASE && activeEraserMode == EraserMode.LASSO) drawLasso(canvas, lassoFill, lassoPaint)
        if (mode == Mode.SELECT_LASSO) drawLasso(canvas, selLassoFill, selLassoPaint)
        if (!cursorX.isNaN()) {
            val r = eraserSizeDp * density / 2f
            canvas.drawCircle(cursorX, cursorY, r, cursorFill)
            canvas.drawCircle(cursorX, cursorY, r, cursorPaint)
        }
    }

    private fun liveIsUnderInk() = mode == Mode.INK && activeStyle.tool == InkTool.HIGHLIGHTER

    /** Durante el pellizco: miniatura de fondo + cachés estiradas con la nueva matriz. */
    private fun drawDuringTransform(canvas: Canvas) {
        drawStaleCaches(canvas)
        drawHighlights(canvas)
        drawSelection(canvas)
    }

    /** Cachés generadas con otro zoom, estiradas a la matriz actual (con la miniatura de fondo). */
    private fun drawStaleCaches(canvas: Canvas) {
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

    private fun drawHighlights(canvas: Canvas) {
        if (highlights.isEmpty()) return
        val pad = 4f * density
        val radius = 6f * density
        for (r in highlights) {
            tmpRectF.set(r)
            viewport.pageToView.mapRect(tmpRectF)
            tmpRectF.inset(-pad, -pad)
            canvas.drawRoundRect(tmpRectF, radius, radius, highlightFill)
            canvas.drawRoundRect(tmpRectF, radius, radius, highlightStroke)
        }
    }

    // ------------------------------------------------------------------ selección

    private fun isSelecting() = mode == Mode.SEL_MOVE || mode == Mode.SEL_SCALE || mode == Mode.SEL_ROTATE

    private fun updateSelectedElements() {
        selectedElements = if (selectedIds.isEmpty()) emptyList() else elements.filter { it.id in selectedIds }
        selectionBounds = selectedElements.takeIf { it.isNotEmpty() }?.let { list ->
            RectF(list[0].bounds).also { r -> for (e in list) r.union(e.bounds) }
        }
    }

    /** Dibuja los elementos seleccionados (con la transformación en curso) y su recuadro. */
    private fun drawSelection(canvas: Canvas) {
        val bounds = selectionBounds ?: return
        selMatrix.setValues(selTransform.toMatrixValues())
        canvas.save()
        canvas.concat(viewport.pageToView)
        canvas.clipRect(pageRect)
        canvas.concat(selMatrix)
        for (e in selectedElements) if (e.underInk) ElementRenderer.draw(canvas, e, inkPaint)
        for (e in selectedElements) if (!e.underInk) ElementRenderer.draw(canvas, e, inkPaint)
        canvas.restore()
        if (mode == Mode.TRANSFORM) return

        // Recuadro (girado/escalado junto con la selección mientras se arrastra).
        val pad = SEL_PAD_DP * density / viewport.scale
        val corners = floatArrayOf(
            bounds.left - pad, bounds.top - pad, bounds.right + pad, bounds.top - pad,
            bounds.right + pad, bounds.bottom + pad, bounds.left - pad, bounds.bottom + pad,
        )
        selMatrix.mapPoints(corners)
        viewport.pageToView.mapPoints(corners)
        selPath.reset()
        selPath.moveTo(corners[0], corners[1])
        for (i in 1 until 4) selPath.lineTo(corners[2 * i], corners[2 * i + 1])
        selPath.close()
        canvas.drawPath(selPath, selFill)
        canvas.drawPath(selPath, selPaint)
        if (isSelecting()) return
        val r = HANDLE_DP * density
        // Tirador de tamaño (esquina inferior derecha) y de giro (sobre el centro superior).
        canvas.drawCircle(corners[4], corners[5], r, handlePaint)
        canvas.drawCircle(corners[4], corners[5], r, handleRing)
        val rx = (corners[0] + corners[2]) / 2f
        val ry = corners[1] - ROTATE_OFFSET_DP * density
        canvas.drawLine(rx, corners[1], rx, ry, selPaint)
        canvas.drawCircle(rx, ry, r, handlePaint)
        canvas.drawCircle(rx, ry, r, handleRing)
    }

    /** Recuadro de la selección en pantalla (sin margen ni giro en curso). */
    private fun selectionViewRect(): RectF? {
        val b = selectionBounds ?: return null
        val pad = SEL_PAD_DP * density / viewport.scale
        return RectF(b.left - pad, b.top - pad, b.right + pad, b.bottom + pad).also { viewport.pageToView.mapRect(it) }
    }

    private fun reportSelectionRect() {
        onSelectionRect?.invoke(if (isSelecting() || mode == Mode.TRANSFORM) null else selectionViewRect())
    }

    /** ¿El lazo fue solo un toque? (no se alejó más que el umbral de arrastre) */
    private fun isTap(): Boolean {
        if (lassoPoints.size < 2) return true
        val b = Geometry.polygonBounds(lassoPoints.toFloatArray())
        return maxOf(b.width(), b.height()) * viewport.scale < touchSlop
    }

    private fun isTapTransform(t: Affine) = hypot(t.tx, t.ty) * viewport.scale < touchSlop

    /** El bloque de texto de más arriba (el último dibujado) bajo el punto, si hay. */
    private fun textAt(px: Float, py: Float): TextElement? =
        elements.lastOrNull { it is TextElement && Geometry.textContains(it, px, py) } as? TextElement

    private fun beginSelect(ev: MotionEvent, idx: Int) {
        val vx = ev.getX(idx)
        val vy = ev.getY(idx)
        toPage(vx, vy)
        selStartX = mapBuf[0]
        selStartY = mapBuf[1]
        val rect = selectionViewRect()
        if (rect != null) {
            val touch = HANDLE_TOUCH_DP * density
            val rotX = rect.centerX()
            val rotY = rect.top - ROTATE_OFFSET_DP * density
            mode = when {
                hypot(vx - rect.right, vy - rect.bottom) < touch -> Mode.SEL_SCALE
                hypot(vx - rotX, vy - rotY) < touch -> Mode.SEL_ROTATE
                rect.contains(vx, vy) -> Mode.SEL_MOVE
                else -> Mode.SELECT_LASSO
            }
            if (mode != Mode.SELECT_LASSO) {
                selTransform = Affine.IDENTITY
                onSelectionRect?.invoke(null) // el menú se oculta mientras se arrastra
                return
            }
            // Tocar fuera deselecciona y empieza un lazo nuevo.
            onSelectionChanged?.invoke(emptySet())
            setSelection(emptySet())
        }
        mode = Mode.SELECT_LASSO
        lassoPoints.clear()
        lassoPoints += selStartX; lassoPoints += selStartY
    }

    private fun updateSelect(vx: Float, vy: Float) {
        toPage(vx, vy)
        val px = mapBuf[0]
        val py = mapBuf[1]
        val b = selectionBounds
        when (mode) {
            Mode.SELECT_LASSO -> { lassoPoints += px; lassoPoints += py }
            Mode.SEL_MOVE -> selTransform = Affine.translate(px - selStartX, py - selStartY)
            Mode.SEL_SCALE -> if (b != null) {
                // Escala proporcional con la esquina opuesta (superior izquierda) fija.
                val d0 = hypot(selStartX - b.left, selStartY - b.top).coerceAtLeast(1f)
                val minScale = (MIN_SELECTION_PT / maxOf(b.width(), b.height())).coerceAtMost(1f)
                val s = (hypot(px - b.left, py - b.top) / d0).coerceIn(minScale, 20f)
                selTransform = Affine.scale(s, b.left, b.top)
            }
            Mode.SEL_ROTATE -> if (b != null) {
                val cx = b.centerX()
                val cy = b.centerY()
                val a0 = atan2(selStartY - cy, selStartX - cx)
                val a1 = atan2(py - cy, px - cx)
                var deg = Math.toDegrees((a1 - a0).toDouble()).toFloat()
                // Se "imanta" a 0°, 90°, 180° y 270°.
                val nearest = (deg / 90f).roundToInt() * 90f
                if (abs(deg - nearest) < ROTATE_SNAP_DEG) deg = nearest
                selTransform = Affine.rotate(deg, cx, cy)
            }
            else -> {}
        }
    }

    private fun finishSelect() {
        when (mode) {
            Mode.SELECT_LASSO -> {
                val tapped = if (isTap()) textAt(selStartX, selStartY) else null
                if (tapped != null) {
                    val ids = setOf(tapped.id)
                    setSelection(ids)
                    onSelectionChanged?.invoke(ids)
                    onTextTapped?.invoke(tapped.id)
                } else if (lassoPoints.size >= 6) {
                    val poly = lassoPoints.toFloatArray()
                    val bounds = Geometry.polygonBounds(poly)
                    val ids = elements.filter { Geometry.elementInsideLasso(it, poly, bounds, 0.5f) }
                        .mapTo(HashSet()) { it.id }
                    setSelection(ids)
                    onSelectionChanged?.invoke(ids)
                }
                lassoPoints.clear()
            }
            Mode.SEL_MOVE, Mode.SEL_SCALE, Mode.SEL_ROTATE -> {
                val t = selTransform
                selTransform = Affine.IDENTITY
                // Un toque (sin arrastrar) sobre un único texto seleccionado lo abre para editar.
                if (mode == Mode.SEL_MOVE && selectedElements.size == 1 && isTapTransform(t)) {
                    val only = selectedElements[0]
                    if (only is TextElement && Geometry.textContains(only, selStartX, selStartY)) onTextTapped?.invoke(only.id)
                }
                if (!t.isIdentity) {
                    val changed = selectedElements.map { ElementTransform.apply(it, t) }
                    val byId = changed.associateBy { it.id }
                    elements = elements.map { byId[it.id] ?: it }
                    updateSelectedElements()
                    onSelectionTransformed?.invoke(changed)
                }
            }
            else -> {}
        }
    }

    /** ¿El trazo en curso se dibuja por tramos en [liveLayer]? (bolígrafo y pluma opacos) */
    private fun liveIncremental() = mode == Mode.INK && snappedShape == null &&
        (activeStyle.tool == InkTool.BALLPOINT || activeStyle.tool == InkTool.FOUNTAIN) &&
        Color.alpha(activeStyle.color) == 255

    /** Dibuja en la capa del trazo solo los tramos que faltan (desde el último punto dibujado). */
    private fun drawLiveIncrement() {
        if (!liveIncremental()) return
        val bmp = liveLayer ?: return
        val n = livePoints.size
        if (n == 0 || liveDrawn >= n) return
        val from = (liveDrawn - 1).coerceAtLeast(0)
        val c = Canvas(bmp)
        c.concat(viewport.pageToView)
        c.clipRect(pageRect)
        StrokeRenderer.drawPoints(c, livePoints.subList(from, n), activeStyle, livePaint)
        liveDrawn = n
        liveLayerDirty = true
    }

    private fun clearLiveLayer() {
        if (liveLayerDirty) liveLayer?.eraseColor(Color.TRANSPARENT)
        liveLayerDirty = false
        liveDrawn = 0
    }

    private fun drawLive(canvas: Canvas) {
        if (liveIncremental()) {
            liveLayer?.let { canvas.drawBitmap(it, 0f, 0f, null) }
            return
        }
        val element: PageElement? = when (mode) {
            Mode.INK -> snappedShape
            Mode.LINE -> liveLine
            else -> return
        }
        if (element == null && (mode != Mode.INK || livePoints.isEmpty())) return
        canvas.save()
        canvas.concat(viewport.pageToView)
        canvas.clipRect(pageRect)
        if (element != null) ElementRenderer.draw(canvas, element, inkPaint)
        else StrokeRenderer.drawPoints(canvas, livePoints, activeStyle, inkPaint)
        canvas.restore()
    }

    private fun drawLasso(canvas: Canvas, fill: Paint, stroke: Paint) {
        if (lassoPoints.size < 4) return
        lassoPath.reset()
        for (i in 0 until lassoPoints.size / 2) {
            mapBuf[0] = lassoPoints[2 * i]
            mapBuf[1] = lassoPoints[2 * i + 1]
            viewport.pageToView.mapPoints(mapBuf)
            if (i == 0) lassoPath.moveTo(mapBuf[0], mapBuf[1]) else lassoPath.lineTo(mapBuf[0], mapBuf[1])
        }
        lassoPath.close()
        canvas.drawPath(lassoPath, fill)
        canvas.drawPath(lassoPath, stroke)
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
        return selection == ToolSelection.ERASER
    }

    private fun sideButtonPressed(ev: MotionEvent) =
        ev.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_STYLUS_SECONDARY or
            MotionEvent.BUTTON_SECONDARY) != 0

    private fun isDrawingMode() = mode == Mode.INK || mode == Mode.LINE || mode == Mode.ERASE ||
        mode == Mode.SELECT_LASSO || isSelecting()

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
                    InputLog.canvasGotStylusDown(ev.eventTime)
                    // Entrega inmediata de los eventos del lápiz (sin esperar al próximo cuadro).
                    requestUnbufferedDispatch(ev)
                    // El lápiz siempre gana: llegue como DOWN o como POINTER_DOWN, haya o no
                    // dedos/palma en la pantalla, el trazo empieza en este mismo evento.
                    abortFingerGestures()
                    // Si ya hay otro lápiz activo, este se ignora.
                    if (mode == Mode.NONE) beginPointer(ev, idx, isStylus = true)
                } else {
                    onFingerDown(ev, idx, blocked)
                }
            }

            MotionEvent.ACTION_MOVE -> when (mode) {
                Mode.SELECT_LASSO, Mode.SEL_MOVE, Mode.SEL_SCALE, Mode.SEL_ROTATE -> {
                    if (!activeIsStylus && blocked) cancelActive()
                    else {
                        val idx = ev.findPointerIndex(activePointerId)
                        if (idx >= 0) {
                            updateSelect(ev.getX(idx), ev.getY(idx))
                            invalidate()
                        }
                    }
                }
                Mode.INK, Mode.LINE, Mode.ERASE -> {
                    if (!activeIsStylus && blocked) {
                        cancelActive() // apareció el lápiz mientras "dibujaba" un dedo: era la palma
                    } else {
                        val idx = ev.findPointerIndex(activePointerId)
                        if (idx >= 0) {
                            when {
                                // Botón lateral a mitad de un trazo: se termina y empieza a borrar.
                                mode == Mode.INK && activeIsStylus && sideButtonPressed(ev) -> {
                                    finishActive()
                                    beginPointer(ev, idx, isStylus = true)
                                }
                                mode == Mode.INK -> {
                                    addSamples(ev, idx)
                                    trackHold(ev.getX(idx), ev.getY(idx))
                                }
                                mode == Mode.LINE -> updateLine(ev.getX(idx), ev.getY(idx))
                                else -> eraseSamples(ev, idx)
                            }
                            invalidate()
                        }
                    }
                }
                Mode.TRANSFORM -> if (blocked) endTransform() else updatePinch(ev)
                Mode.NONE -> when {
                    pinchCandidate -> if (blocked) pinchCandidate = false else maybeStartTransform(ev)
                    swipeId != NO_POINTER -> if (blocked || ev.pointerCount > 1) cancelSwipe() else updateSwipe(ev)
                }
            }

            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                val idx = ev.actionIndex
                val id = ev.getPointerId(idx)
                when {
                    isDrawingMode() && id == activePointerId -> {
                        // Desde Android 13 el sistema marca con FLAG_CANCELED los toques que detecta como palma.
                        val canceled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            (ev.flags and MotionEvent.FLAG_CANCELED) != 0
                        if (canceled && mode != Mode.ERASE) {
                            cancelActive()
                        } else {
                            when (mode) {
                                Mode.INK -> if (snappedShape == null) addSamples(ev, idx)
                                Mode.LINE -> updateLine(ev.getX(idx), ev.getY(idx))
                                Mode.ERASE -> eraseSamples(ev, idx)
                                else -> updateSelect(ev.getX(idx), ev.getY(idx))
                            }
                            finishActive()
                        }
                    }
                    id == swipeId -> finishSwipe(ev, idx)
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
                cancelSwipe()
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
        if (blocked) return // lápiz tocando, en hover o hace < 500 ms: es la palma
        val fingers = fingerIndices(ev)
        if (fingers.size >= 2) {
            // Un segundo dedo convierte el gesto en pellizco: se descarta lo que hacía el primero.
            cancelSwipe()
            if (isDrawingMode() && !activeIsStylus) cancelActive()
            if (mode == Mode.NONE && !blocked) {
                pinchCandidate = true
                pinchId1 = ev.getPointerId(fingers[0])
                pinchId2 = ev.getPointerId(fingers[1])
                pinchStartCx = centroidX(ev); pinchStartCy = centroidY(ev); pinchStartSpan = span(ev)
                pinchPrevCx = pinchStartCx; pinchPrevCy = pinchStartCy; pinchPrevSpan = pinchStartSpan
            }
        } else if (mode == Mode.NONE && palm.allowFingerDrawing && ev.pointerCount == 1) {
            beginPointer(ev, idx, isStylus = false)
        } else if (mode == Mode.NONE && ev.pointerCount == 1) {
            // Un solo dedo (sin "dibujar con el dedo"): puede ser un deslizamiento para pasar de página.
            startSwipe(ev, idx)
        }
    }

    // ------------------------------------------------------------------ pasar página deslizando

    /**
     * Empieza a seguir un dedo que podría pasar la página. Para no confundirlo con la palma:
     * solo con un único toque en pantalla, que no sea del tamaño de una palma, sin zoom, y
     * (lo revisa onFingerDown antes) con el lápiz lejos.
     */
    private fun startSwipe(ev: MotionEvent, idx: Int) {
        if (onSwipePage == null || awaitingPageSwap) return
        if (viewport.scale > viewport.fitScale * 1.05f) return // con zoom no se pasa de página
        if (isPalmSized(ev, idx)) return
        swipeAnimator?.cancel()
        swipeId = ev.getPointerId(idx)
        swipeStartX = ev.getX(idx)
        swipeStartY = ev.getY(idx)
        swipeStartTime = ev.eventTime
        swiping = false
    }

    private fun isPalmSized(ev: MotionEvent, idx: Int): Boolean {
        val major = ev.getTouchMajor(idx)
        return major > 0f && major >= palmMajorPx
    }

    private fun updateSwipe(ev: MotionEvent) {
        val idx = ev.findPointerIndex(swipeId)
        if (idx < 0) { cancelSwipe(); return }
        if (isPalmSized(ev, idx)) { cancelSwipe(); return }
        val dx = ev.getX(idx) - swipeStartX
        val dy = ev.getY(idx) - swipeStartY
        if (!swiping) {
            val slop = touchSlop * 2f
            when {
                // Movimiento vertical: no es un pase de página.
                abs(dy) > slop && abs(dy) > abs(dx) -> { cancelSwipe(); return }
                abs(dx) > slop && abs(dx) > 2f * abs(dy) -> swiping = true
                else -> return
            }
        }
        // Hacia donde no hay página, la hoja se mueve poco ("resiste").
        val available = if (dx < 0f) hasNextPage else hasPrevPage
        swipeOffset = if (available) dx else dx * EDGE_RESISTANCE
        invalidate()
    }

    private fun finishSwipe(ev: MotionEvent, idx: Int) {
        val wasSwiping = swiping
        swipeId = NO_POINTER
        swiping = false
        if (!wasSwiping) return
        val dx = ev.getX(idx) - swipeStartX
        val dt = (ev.eventTime - swipeStartTime).coerceAtLeast(1L)
        val dir = if (dx < 0f) 1 else -1
        val available = if (dir > 0) hasNextPage else hasPrevPage
        // Pasa si se arrastró un buen trecho, o si fue un gesto rápido ("fling").
        val far = abs(dx) > width * SWIPE_DISTANCE_FRACTION
        val fast = abs(dx) > SWIPE_MIN_FLING_DP * density && abs(dx) / dt > SWIPE_MIN_VELOCITY_DP_MS * density
        if (available && (far || fast)) {
            swipeDir = dir
            animateSwipe(to = -dir * width.toFloat(), duration = 160L) {
                awaitingPageSwap = true
                postDelayed(swipeTimeoutRunnable, 800L) // por si la página nueva no llegara
                onSwipePage?.invoke(dir)
            }
        } else {
            animateSwipe(to = 0f, duration = 180L)
        }
    }

    /** Anula un deslizamiento en curso y devuelve la hoja a su lugar. */
    private fun cancelSwipe() {
        if (swipeId == NO_POINTER && swipeOffset == 0f) return
        swipeId = NO_POINTER
        swiping = false
        if (!awaitingPageSwap && swipeOffset != 0f) animateSwipe(to = 0f, duration = 180L)
    }

    /** Deja la hoja en su lugar al instante (p. ej., si el lápiz toca durante la animación). */
    private fun resetSwipe() {
        swipeAnimator?.cancel()
        swipeAnimator = null
        removeCallbacks(swipeTimeoutRunnable)
        awaitingPageSwap = false
        swipeId = NO_POINTER
        swiping = false
        if (swipeOffset != 0f) {
            swipeOffset = 0f
            invalidate()
        }
    }

    private fun animateSwipe(to: Float, duration: Long, onEnd: (() -> Unit)? = null) {
        swipeAnimator?.cancel()
        swipeAnimator = ValueAnimator.ofFloat(swipeOffset, to).apply {
            this.duration = duration
            addUpdateListener {
                swipeOffset = it.animatedValue as Float
                invalidate()
            }
            if (onEnd != null) {
                addListener(object : AnimatorListenerAdapter() {
                    private var canceled = false
                    override fun onAnimationCancel(animation: Animator) { canceled = true }
                    override fun onAnimationEnd(animation: Animator) { if (!canceled) onEnd() }
                })
            }
            start()
        }
    }

    /**
     * El editor avisa qué página se muestra. Si se estaba esperando la página nueva tras deslizar,
     * esta entra desde el lado contrario.
     */
    fun setPageId(id: Long?) {
        if (id == shownPageId) return
        shownPageId = id
        if (!awaitingPageSwap) return
        awaitingPageSwap = false
        removeCallbacks(swipeTimeoutRunnable)
        swipeOffset = swipeDir * width * 0.25f
        animateSwipe(to = 0f, duration = 150L)
    }

    private fun fingerIndices(ev: MotionEvent): List<Int> {
        val out = ArrayList<Int>(ev.pointerCount)
        for (i in 0 until ev.pointerCount) {
            if (ev.actionMasked == MotionEvent.ACTION_POINTER_UP && i == ev.actionIndex) continue
            if (!PalmRejection.isStylusTool(ev.getToolType(i))) out += i
        }
        return out
    }

    /** Empieza un trazo, una línea o un borrado, según la herramienta y el botón lateral. */
    private fun beginPointer(ev: MotionEvent, idx: Int, isStylus: Boolean) {
        if (highlights.isNotEmpty()) {
            highlights = emptyList()
            onHighlightsDismissed?.invoke()
        }
        activePointerId = ev.getPointerId(idx)
        activeIsStylus = isStylus
        cursorX = Float.NaN
        when {
            wantsEraser(ev, idx) -> beginErase(ev, idx)
            selection == ToolSelection.SELECT -> beginSelect(ev, idx)
            selection == ToolSelection.LINE -> {
                mode = Mode.LINE
                toPage(ev.getX(idx), ev.getY(idx))
                lineStartX = mapBuf[0]
                lineStartY = mapBuf[1]
                liveLine = null
            }
            else -> {
                mode = Mode.INK
                onInkActiveChanged?.invoke(true)
                activeStyle = currentStyle
                clearLiveLayer()
                snappedShape = null
                strokeStartTime = ev.eventTime
                livePoints.clear()
                addPoint(ev.getX(idx), ev.getY(idx), pressureOf(ev, idx, isStylus), ev.eventTime,
                    ev.getAxisValue(MotionEvent.AXIS_TILT, idx), ev.getAxisValue(MotionEvent.AXIS_ORIENTATION, idx),
                    first = true)
                holdAnchorX = ev.getX(idx)
                holdAnchorY = ev.getY(idx)
                restartHoldTimer()
                drawLiveIncrement() // el primer punto se ve de inmediato
            }
        }
        if (mode == Mode.INK && isStylus) InputLog.firstPointQueued(ev.eventTime)
        invalidate() // el primer punto ya está en la capa en vivo: se muestra en el próximo cuadro
    }

    private fun finishActive() {
        removeCallbacks(holdRunnable)
        val wasInk = mode == Mode.INK
        when (mode) {
            Mode.INK -> finishStroke()
            Mode.LINE -> finishLine()
            Mode.ERASE -> finishErase()
            Mode.SELECT_LASSO, Mode.SEL_MOVE, Mode.SEL_SCALE, Mode.SEL_ROTATE -> finishSelect()
            else -> {}
        }
        mode = Mode.NONE
        activePointerId = NO_POINTER
        livePoints.clear()
        clearLiveLayer()
        snappedShape = null
        liveLine = null
        if (wasInk) onInkActiveChanged?.invoke(false)
        afterGesture()
        reportSelectionRect()
        invalidate()
    }

    /** Si las cachés quedaron con el zoom anterior, se regeneran ahora (después de soltar el lápiz). */
    private fun afterGesture() {
        if (cachesStale) post { if (mode == Mode.NONE && cachesStale) { rebuildCaches(); reportSelectionRect(); invalidate() } }
    }

    private fun cancelActive() {
        removeCallbacks(holdRunnable)
        val wasInk = mode == Mode.INK
        if (mode == Mode.ERASE) {
            lassoPoints.clear() // un lazo anulado no borra nada
            finishErase() // lo que el círculo ya borró se queda borrado (y se puede deshacer)
        }
        if (isDrawingMode()) mode = Mode.NONE
        activePointerId = NO_POINTER
        livePoints.clear()
        lassoPoints.clear()
        snappedShape = null
        liveLine = null
        clearLiveLayer()
        selTransform = Affine.IDENTITY
        if (wasInk) onInkActiveChanged?.invoke(false)
        afterGesture()
        reportSelectionRect()
        invalidate()
    }

    private fun abortFingerGestures() {
        resetSwipe() // el lápiz siempre gana: la hoja vuelve a su lugar de inmediato
        if (isDrawingMode() && !activeIsStylus) cancelActive()
        // El zoom se corta sin regenerar las cachés aquí (eso demoraría el inicio del trazo).
        if (mode == Mode.TRANSFORM) endTransform(deferRebuild = true)
        pinchCandidate = false
    }

    private fun toPage(vx: Float, vy: Float) {
        mapBuf[0] = vx
        mapBuf[1] = vy
        viewport.viewToPage.mapPoints(mapBuf)
    }

    private fun addElement(e: PageElement) {
        drawIntoCaches(e)
        elements = elements + e
        onElementAdded?.invoke(e)
    }

    // ------------------------------------------------------------------ trazo

    private fun addSamples(ev: MotionEvent, idx: Int) {
        if (snappedShape != null) return // la figura ya se reconoció: se ignoran los movimientos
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
        drawLiveIncrement()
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
        snappedShape?.let {
            addElement(it)
            return
        }
        if (livePoints.isEmpty()) return
        // Con suavizado el trazo queda un poco atrás del lápiz: se cierra en la posición real.
        if (smoothing > 0 && livePoints.size > 1) {
            val last = livePoints.last()
            if (last.x != rawLastX || last.y != rawLastY) {
                livePoints += last.copy(x = rawLastX, y = rawLastY, pressure = rawLastPressure,
                    timeMs = rawLastTime - strokeStartTime)
            }
        }
        addElement(Stroke(activeStyle, ArrayList(livePoints)))
    }

    // ------------------------------------------------------------------ figuras perfectas

    /** Reinicia la cuenta de 0,5 s cada vez que el lápiz se mueve más que un pequeño radio. */
    private fun trackHold(vx: Float, vy: Float) {
        if (snappedShape != null) return
        if (hypot(vx - holdAnchorX, vy - holdAnchorY) > HOLD_RADIUS_DP * density) {
            holdAnchorX = vx
            holdAnchorY = vy
            restartHoldTimer()
        }
    }

    private fun restartHoldTimer() {
        removeCallbacks(holdRunnable)
        if (shapesEnabled) postDelayed(holdRunnable, HOLD_MS)
    }

    /** El lápiz estuvo quieto: si el trazo parece una figura, se muestra la versión limpia. */
    private fun onHold() {
        if (mode != Mode.INK || snappedShape != null || livePoints.size < 5) return
        val xs = FloatArray(livePoints.size) { livePoints[it].x }
        val ys = FloatArray(livePoints.size) { livePoints[it].y }
        val r = ShapeRecognizer.recognize(xs, ys) ?: return
        val highlighter = activeStyle.tool == InkTool.HIGHLIGHTER
        snappedShape = ShapeElement(
            kind = r.kind,
            geometry = r.geometry,
            color = activeStyle.color,
            width = activeStyle.width,
            highlighter = highlighter,
        )
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        invalidate()
    }

    // ------------------------------------------------------------------ línea divisoria

    private fun updateLine(vx: Float, vy: Float) {
        toPage(vx, vy)
        val g = ShapeRecognizer.snapLine(lineStartX, lineStartY, mapBuf[0], mapBuf[1])
        liveLine = ShapeElement(ShapeKind.LINE, g, lineColor, lineWidth, lineStyle)
    }

    private fun finishLine() {
        val line = liveLine ?: return
        val g = line.geometry
        if (hypot(g[2] - g[0], g[3] - g[1]) < 2f) return // un toque, no una línea
        addElement(line)
    }

    // ------------------------------------------------------------------ borrador

    private fun beginErase(ev: MotionEvent, idx: Int) {
        mode = Mode.ERASE
        activeEraserMode = eraserMode
        erasedInGesture.clear()
        lassoPoints.clear()
        toPage(ev.getX(idx), ev.getY(idx))
        eraseLastX = mapBuf[0]
        eraseLastY = mapBuf[1]
        if (activeEraserMode == EraserMode.LASSO) {
            lassoPoints += eraseLastX; lassoPoints += eraseLastY
        } else {
            cursorX = ev.getX(idx); cursorY = ev.getY(idx)
            eraseAlong(eraseLastX, eraseLastY)
        }
    }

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

    /** Borrador circular: elimina todo elemento que toque el círculo en su recorrido. */
    private fun eraseAlong(px: Float, py: Float) {
        val r = eraserSizeDp * density / 2f / viewport.scale
        var dirty: RectF? = null
        val hit = ArrayList<PageElement>()
        for (e in elements) {
            if (Geometry.elementHitBySweptCircle(e, eraseLastX, eraseLastY, px, py, r)) {
                hit += e
                if (dirty == null) dirty = RectF(e.bounds) else dirty.union(e.bounds)
            }
        }
        eraseLastX = px
        eraseLastY = py
        if (hit.isNotEmpty()) removeElements(hit, dirty!!)
    }

    private fun removeElements(hit: List<PageElement>, dirty: RectF) {
        val gone: MutableSet<PageElement> = Collections.newSetFromMap(IdentityHashMap())
        gone.addAll(hit)
        erasedInGesture.addAll(hit)
        elements = elements.filterNot { it in gone }
        renderRegion(dirty)
    }

    private fun finishErase() {
        if (activeEraserMode == EraserMode.LASSO && lassoPoints.size >= 6) {
            val poly = lassoPoints.toFloatArray()
            val bounds = Geometry.polygonBounds(poly)
            var dirty: RectF? = null
            val inside = elements.filter { Geometry.elementInsideLasso(it, poly, bounds) }
            for (e in inside) if (dirty == null) dirty = RectF(e.bounds) else dirty.union(e.bounds)
            if (inside.isNotEmpty()) removeElements(inside, dirty!!)
        }
        lassoPoints.clear()
        if (erasedInGesture.isNotEmpty()) {
            val erased: MutableSet<PageElement> = Collections.newSetFromMap(IdentityHashMap())
            erased.addAll(erasedInGesture)
            erasedInGesture.clear()
            onElementsErased?.invoke(erased)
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
            PdfRenderService.cancelDetail()
            cursorX = Float.NaN
            onSelectionRect?.invoke(null)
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

    private fun endTransform(deferRebuild: Boolean = false) {
        mode = Mode.NONE
        pinchCandidate = false
        if (deferRebuild) {
            cachesStale = true
            invalidate()
            return
        }
        rebuildCaches() // nitidez para el nuevo zoom
        reportSelectionRect()
        invalidate()
    }

    private companion object {
        const val NO_POINTER = -1
        const val FINGER_PRESSURE = 0.5f
        /** Pasar página: fracción del ancho a arrastrar, o gesto rápido de al menos N dp a M dp/ms. */
        const val SWIPE_DISTANCE_FRACTION = 0.3f
        const val SWIPE_MIN_FLING_DP = 48f
        const val SWIPE_MIN_VELOCITY_DP_MS = 0.8f
        /** Cuánto se mueve la hoja (fracción del dedo) hacia donde no hay más páginas. */
        const val EDGE_RESISTANCE = 0.25f
        /** Diámetro de toque (mm) desde el que se considera palma. */
        const val PALM_MAJOR_MM = 20f
        /** Tiempo quieto al final del trazo para convertirlo en figura perfecta. */
        const val HOLD_MS = 500L
        /** "Quieto" = no salir de este radio (dp) mientras se cuenta el tiempo. */
        const val HOLD_RADIUS_DP = 4f
        /** Selección: margen del recuadro, tamaño de los tiradores y distancia del tirador de giro. */
        const val SEL_PAD_DP = 6f
        const val HANDLE_DP = 9f
        const val HANDLE_TOUCH_DP = 24f
        const val ROTATE_OFFSET_DP = 30f
        const val ROTATE_SNAP_DEG = 4f
        /** Tamaño mínimo (pt) al achicar una selección. */
        const val MIN_SELECTION_PT = 6f
    }
}
