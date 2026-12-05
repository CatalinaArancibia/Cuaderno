package cl.catalina.cuaderno.ink

import android.graphics.LinearGradient
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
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
import cl.catalina.cuaderno.input.MultiFingerTapDetector
import cl.catalina.cuaderno.input.PalmRejection
import cl.catalina.cuaderno.input.StylusInput
import cl.catalina.cuaderno.ink.model.ImageElement
import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.LineStyle
import cl.catalina.cuaderno.ink.model.PageElement
import cl.catalina.cuaderno.ink.model.ShapeElement
import cl.catalina.cuaderno.ink.model.ShapeKind
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.StrokePoint
import cl.catalina.cuaderno.ink.model.StrokeStyle
import cl.catalina.cuaderno.ink.model.TextElement
import cl.catalina.cuaderno.ink.model.TapeElement
import cl.catalina.cuaderno.ink.model.LinkElement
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
    /** Con el lazo o la herramienta de texto, se tocó (sin arrastrar) un bloque de texto: abrir su edición. */
    var onTextTapped: ((Long) -> Unit)? = null
    /** Con la herramienta de texto, se tocó un lugar vacío: crear un texto ahí (coordenadas de página). */
    var onTextPlace: ((Float, Float) -> Unit)? = null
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
    /** Opacidad del relleno de las figuras perfectas cerradas (null = sin relleno). */
    var shapeFillAlpha: Float? = null
    /** Cinta adhesiva: color y alto de la tira (pt). */
    var tapeColor: Int = 0xFF8FB8DE.toInt()
    var tapeWidth: Float = 18f
    /** Un elemento cambió sin selección (p. ej., se destapó una cinta): mismo id, objeto nuevo. */
    var onElementChanged: ((PageElement) -> Unit)? = null
    /** Toque de un dedo que no fue a una cinta ni a un enlace (p. ej., saltar en el audio); coordenadas de página. */
    var onPageTap: ((Float, Float) -> Boolean)? = null
    /** Se tocó un hipervínculo con el dedo. */
    var onLinkTapped: ((LinkElement) -> Unit)? = null

    /** Dirección de páginas del cuaderno (Fase 15): true = se pasan deslizando hacia arriba/abajo. */
    var verticalPaging: Boolean = false

    // ------------------------------------------------------------------ trazo de baja latencia

    /** Capa de búfer frontal (androidx.graphics); null si no hay SurfaceView o Android < 10. */
    private var lowLatency: LowLatencyInk? = null
    private var lowLatencySurface: android.view.SurfaceView? = null
    /** Interruptor de Ajustes ("Trazo de baja latencia"). */
    var lowLatencyEnabled = true
        set(v) { field = v; if (!v) lowLatency?.clearNow() }

    /** MainActivity le pasa el SurfaceView transparente que está sobre la ventana. */
    fun attachLowLatency(surface: android.view.SurfaceView) {
        lowLatencySurface = surface
        // Siempre visible (es transparente y no recibe toques): mostrarla y ocultarla al entrar y
        // salir del editor obligaba a reacomodar la ventana y se notaba como un parpadeo.
        surface.visibility = VISIBLE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            lowLatency = runCatching { LowLatencyInk(surface) }.getOrNull()
        }
    }

    override fun setVisibility(visibility: Int) {
        super.setVisibility(visibility)
        if (visibility != VISIBLE) lowLatency?.clearNow()
    }

    /** Manda a la capa rápida el tramo nuevo del trazo (los mismos puntos que va a dibujar el lienzo). */
    private fun sendLowLatency(from: Int, n: Int, style: cl.catalina.cuaderno.ink.model.StrokeStyle) {
        val ll = lowLatency ?: return
        if (!lowLatencyEnabled || Color.alpha(activeStyle.color) != 255) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        ll.render(
            LowLatencyInk.Segment(
                points = ArrayList(livePoints.subList(from, n)),
                style = style,
                matrix = Matrix(viewport.pageToView),
                clip = RectF(pageRect),
                excluded = glass.regionRects(),
                first = liveDrawn == 0,
            ),
        )
    }

    private fun endLowLatency(cancel: Boolean) {
        val ll = lowLatency ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        if (cancel) ll.clearNow() else ll.endStroke(this)
    }

    /** Post-it que se crea al tocar con la herramienta post-it. */
    var stickyShape: cl.catalina.cuaderno.ink.model.StickyShape = cl.catalina.cuaderno.ink.model.StickyShape.SQUARE
    var stickyColor: Int = 0xFFF8E39A.toInt()
    var stickySize: Float = ToolDefaults.DEFAULT_STICKY_SIZE

    /**
     * Vista previa de la página anterior y la siguiente (miniaturas a la escala de "ajustar"): se
     * ven junto a la hoja mientras se desliza para pasar de página.
     */
    fun setNeighbors(prev: Bitmap?, prevW: Float, prevH: Float, next: Bitmap?, nextW: Float, nextH: Float) {
        prevBmp = prev; prevSize[0] = prevW; prevSize[1] = prevH
        nextBmp = next; nextSize[0] = nextW; nextSize[1] = nextH
    }
    private var prevBmp: Bitmap? = null
    private var nextBmp: Bitmap? = null
    private val prevSize = floatArrayOf(0f, 0f)
    private val nextSize = floatArrayOf(0f, 0f)
    /** Ancho en píxeles con que se ve una página de [w] × [h] puntos al "ajustar" (para pedir su miniatura). */
    fun fitWidthPx(w: Float, h: Float): Int {
        // Antes de conocer el tamaño de la vista, una estimación (si no saldría una miniatura de 1 px).
        if (width == 0) return (resources.displayMetrics.widthPixels * 0.6f).roundToInt().coerceAtLeast(1)
        return (w * viewport.fitScaleFor(w, h)).roundToInt().coerceAtLeast(1)
    }

    // ------------------------------------------------------------------ lupa (Fase 15)

    /**
     * Ventana de escritura ampliada: una franja abajo muestra en grande el recuadro azul de la
     * página. Lo que escribes en la franja queda en tamaño normal dentro del recuadro.
     */
    var magnifierOn: Boolean = false
        set(value) {
            if (value == field) return
            field = value
            if (value) {
                // El recuadro empieza arriba a la izquierda de lo que se ve de la página.
                val visible = RectF(0f, 0f, width.toFloat(), height.toFloat())
                viewport.viewToPage.mapRect(visible)
                magBoxX = maxOf(MAG_MARGIN, visible.left + MAG_MARGIN).coerceAtMost(pageRect.width() - magBoxW)
                magBoxY = maxOf(MAG_MARGIN * 1.5f, visible.top + MAG_MARGIN).coerceAtMost(pageRect.height() - MAG_MARGIN)
            }
            updateMagnifier()
            invalidate()
        }
    /** Rectángulo de la franja ampliada en la vista (null = lupa apagada), para ubicar sus botones. */
    var onMagnifierRect: ((RectF?) -> Unit)? = null

    fun magnifierStep(dir: Int) {
        magBoxX += dir * magBoxW * 0.6f
        clampMagBox()
    }

    fun magnifierNewLine() {
        magBoxX = MAG_MARGIN
        magBoxY += magBoxH * MAG_LINE_STEP
        clampMagBox()
    }

    /** Más o menos aumento: achica o agranda el recuadro de la página. */
    fun magnifierZoom(factor: Float) {
        magBoxW = (magBoxW / factor).coerceIn(MAG_MIN_W, MAG_MAX_W)
        clampMagBox()
    }

    private fun clampMagBox() {
        updateMagnifier()
        magBoxX = magBoxX.coerceIn(0f, (pageRect.width() - magBoxW).coerceAtLeast(0f))
        magBoxY = magBoxY.coerceIn(0f, (pageRect.height() - magBoxH).coerceAtLeast(0f))
        updateMagnifier()
        invalidate()
    }

    /** Regla en pantalla (Fase 14). Al mostrarla aparece en el centro de lo visible. */
    var rulerVisible: Boolean = false
        set(value) {
            if (value == field) return
            field = value
            if (value) {
                val c = visiblePageCenter()
                rulerCx = c[0]
                rulerCy = c[1]
                rulerAngle = 0f
            }
            invalidate()
        }

    /** false mientras la página se carga: se ignoran los toques para no perder trazos. */
    var inputEnabled: Boolean = true
        set(v) {
            val was = field
            field = v
            // La página terminó de cargar: si se postergó la preparación de la hoja (al entrar a un
            // cuaderno), se hace ahora. Sin esto, una página sin trazos nunca se preparaba.
            if (v && !was && cachesDirty) rebuildCachesSoon()
        }

    /**
     * Se llama UNA vez cuando la primera página del cuaderno ya se ve completa (hoja, trazos, PDF
     * y mesa listos). El editor tapa el lienzo con el fondo de la biblioteca hasta entonces, para
     * que al entrar no se vean pasos intermedios (mesa vacía, la página del cuaderno anterior).
     */
    var onReadyToShow: (() -> Unit)? = null

    /** Al salir del editor: se sueltan los callbacks (el lienzo vive lo mismo que la Activity). */
    fun clearCallbacks() {
        onReadyToShow = null
        cancelActive()
        // Al cerrar el cuaderno: la próxima página que se abra no se funde con esta.
        endTransition()
        shownPageId = null
        // Lo dibujado de este cuaderno no debe verse al abrir otro, aunque sea un instante.
        elements = emptyList()
        inkCache?.eraseColor(Color.TRANSPARENT)
        cachesDirty = true
        transitionTarget = null
        onElementAdded = null
        onElementsErased = null
        onSelectionChanged = null
        onSelectionTransformed = null
        onSelectionRect = null
        onInkActiveChanged = null
        onTextTapped = null
        onTextPlace = null
        onHighlightsDismissed = null
        onUndoGesture = null
        onRedoGesture = null
        onSwipePage = null
        onElementChanged = null
        onPageTap = null
        onLinkTapped = null
        audioClock = null
        onMagnifierRect = null
        glass.setRegions(emptyList())
        glass.release()
        magnifierOn = false
        prevBmp = null
        nextBmp = null
        rulerVisible = false
        laserPoints.clear()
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
    /** "Mesa" detrás de la hoja: clara u oscura según el tema (res/values[-night]/colors.xml). */
    private val deskColor = context.getColor(cl.catalina.cuaderno.R.color.mesa)
    private val pageClip = Path()
    private val nightUi = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
        android.content.res.Configuration.UI_MODE_NIGHT_YES

    /**
     * Sombra triple de la hoja (.a4-page del diseño), en px de pantalla:
     * 0 24 56 -14 / .13, 0 8 20 -4 / .06 y 0 1 3 / .04 en rgba(45, 38, 25). Negra en el tema oscuro.
     * Cada capa: (desplazamiento y, desenfoque, extensión, opacidad).
     */
    private val pageShadowLayers: List<Pair<FloatArray, Paint>> = listOf(
        floatArrayOf(24f, 56f, -14f, 0.13f),
        floatArrayOf(8f, 20f, -4f, 0.06f),
        floatArrayOf(1f, 3f, 0f, 0.04f),
    ).map { l ->
        val alpha = ((if (nightUi) l[3] * 3f else l[3]) * 255).toInt().coerceAtMost(255)
        l to Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (nightUi) Color.argb(alpha, 0, 0, 0) else Color.argb(alpha, 45, 38, 25)
            // BlurMaskFilter usa un radio: ≈ 0,866 × el desenfoque de CSS da el mismo sigma.
            maskFilter = android.graphics.BlurMaskFilter(l[1] * 0.866f * density, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
    }

    /** Sombra de la hoja ya difuminada (solo alfa) y la posición de la hoja con que se hizo. */
    private var shadowCache: Bitmap? = null
    private val shadowKey = Rect()
    private val shadowTint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        color = if (nightUi) Color.BLACK else Color.rgb(45, 38, 25)
    }

    private fun pageShadowFor(w: Int, h: Int): Bitmap {
        tmpRectF.set(pageRect)
        cacheMatrix.mapRect(tmpRectF)
        val key = Rect(tmpRectF.left.roundToInt(), tmpRectF.top.roundToInt(), tmpRectF.right.roundToInt(), tmpRectF.bottom.roundToInt())
        var bmp = shadowCache
        if (bmp != null && bmp.width == w && bmp.height == h && key == shadowKey) return bmp
        if (bmp == null || bmp.width != w || bmp.height != h) {
            bmp?.recycle()
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
            shadowCache = bmp
        } else bmp.eraseColor(Color.TRANSPARENT)
        val c = Canvas(bmp)
        val r = PAGE_CORNER_DP * density
        for ((l, paint) in pageShadowLayers) {
            val rect = RectF(key)
            rect.inset(-l[2] * density, -l[2] * density)
            rect.offset(0f, l[0] * density)
            c.drawRoundRect(rect, r, r, paint)
        }
        shadowKey.set(key)
        return bmp
    }

    /** Mesa: color liso con un punto de 1 dp cada 20 dp (fijo a la pantalla, como el fondo del diseño). */
    private val deskPaint = Paint().apply {
        val step = (20f * density).roundToInt().coerceAtLeast(4)
        val tile = Bitmap.createBitmap(step, step, Bitmap.Config.ARGB_8888)
        val tc = Canvas(tile)
        tc.drawColor(deskColor)
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (nightUi) 0x0FFFFFFF else 0x1C1C1C18 // rgba(28,28,24,.11)
        }
        tc.drawCircle(step / 2f, step / 2f, density, dot)
        shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    private fun drawDesk(c: Canvas) {
        val img = deskImage
        when {
            img != null -> {
                // Imagen de la biblioteca, desenfocada y velada, cubriendo la vista (centrada).
                val s = maxOf(width / img.width.toFloat(), height / img.height.toFloat())
                deskImageMatrix.setScale(s, s)
                deskImageMatrix.postTranslate((width - img.width * s) / 2f, (height - img.height * s) / 2f)
                c.drawColor(deskColor)
                c.drawBitmap(img, deskImageMatrix, bitmapPaint)
            }
            deskPlain -> c.drawColor(deskColor)
            else -> c.drawPaint(deskPaint)
        }
    }

    // ------------------------------------------------------------------ fondo de la mesa
    // El mismo fondo que la biblioteca (preferencia "fondoBiblioteca" en "interfaz"): puntos,
    // liso o la imagen propia. La imagen se ve más desenfocada y tenue que en la biblioteca para
    // que el foco quede en la hoja. Se prepara una vez (en un hilo aparte) y queda en la caché base.

    private var deskImage: Bitmap? = null
    private var deskPlain = false
    private var deskKey = ""
    /** La imagen de la mesa se está preparando (no mostrar el editor todavía). */
    private var deskLoading = false
    private val deskImageMatrix = Matrix()

    /** Lee el fondo elegido en la biblioteca; si cambió, rehace la mesa. Llamar al abrir el editor. */
    fun refreshDesk() {
        val prefs = context.getSharedPreferences("interfaz", Context.MODE_PRIVATE)
        val file = java.io.File(java.io.File(context.filesDir, "fondo"), "biblioteca.jpg")
        val chosen = prefs.getString("fondoBiblioteca", null)
            ?: if (prefs.getBoolean("puntosBiblioteca", true)) "DOTS" else "PLAIN"
        val mode = if (chosen == "IMAGE" && !file.exists()) "DOTS" else chosen
        val key = if (mode == "IMAGE") "IMAGE:" + prefs.getLong("fondoVersion", 0L) else mode
        if (key == deskKey) return
        deskKey = key
        if (mode != "IMAGE") {
            deskLoading = false
            deskImage = null
            deskPlain = mode == "PLAIN"
            rebuildCachesSoon()
            return
        }
        deskLoading = true
        val veil = if (nightUi) 0xA61C1D21.toInt() else 0x94F7F4EE.toInt() // color papel al 65 % / 58 %
        Thread({
            val bmp = runCatching { loadDeskImage(file, veil) }.getOrNull()
            post {
                if (deskKey != key) return@post
                deskLoading = false
                deskImage = bmp
                deskPlain = false
                rebuildCachesSoon()
            }
        }, "mesa").start()
    }

    /** Imagen chica (≈ 320 px), desenfocada y con el velo color papel encima. */
    private fun loadDeskImage(file: java.io.File, veil: Int): Bitmap? {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 640) sample *= 2
        val src = android.graphics.BitmapFactory.decodeFile(
            file.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null
        val k = 320f / maxOf(src.width, src.height)
        val scaled = Bitmap.createScaledBitmap(
            src, (src.width * k).roundToInt().coerceAtLeast(1), (src.height * k).roundToInt().coerceAtLeast(1), true,
        )
        val small = scaled.copy(Bitmap.Config.ARGB_8888, true)
        if (scaled !== src) scaled.recycle()
        src.recycle()
        GlassBackdrop.boxBlur(small, 4)
        Canvas(small).drawColor(veil)
        return small
    }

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
    private enum class Mode { NONE, INK, LINE, ERASE, TRANSFORM, SELECT_LASSO, SEL_MOVE, SEL_SCALE, SEL_ROTATE, TEXT_TAP, TAPE, LASER, RULER }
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
    /** Cuándo empezó el posible pellizco (el zoom espera [PINCH_DELAY_MS] por si era la palma). */
    private var pinchDownTime = 0L

    /**
     * Contactos de dedo que se consideran palma DURANTE TODA SU VIDA (hasta que se levantan):
     * los que estaban en la pantalla cuando el lápiz tocaba o estaba cerca, y los del tamaño de
     * una palma. Así una palma apoyada no pasa a ser "dedo" cuando se aleja el lápiz, y no
     * estorba al zoom, al desplazamiento ni a los toques de 2 y 3 dedos.
     */
    private val palmIds = HashSet<Int>()

    /**
     * Contactos que aparecieron con el lápiz solo en hover (sin tocar): están "en espera" y se
     * liberan como dedos en cuanto el lápiz se aleja, en vez de quedar muertos hasta levantarlos
     * (eso se sentía como una demora al pasar del lápiz al dedo). Si el lápiz llega a tocar
     * mientras siguen en pantalla, pasan a ser palma definitiva.
     */
    private val pendingPalmIds = HashSet<Int>()

    /** Devuelve true si algún contacto en espera se liberó como dedo en este evento. */
    private fun markPalms(ev: MotionEvent, blocked: Boolean, hardBlocked: Boolean): Boolean {
        val a = ev.actionMasked
        if (a == MotionEvent.ACTION_DOWN) { palmIds.clear(); pendingPalmIds.clear() }
        var released = false
        for (i in 0 until ev.pointerCount) {
            if (PalmRejection.isStylusTool(ev.getToolType(i))) continue
            val id = ev.getPointerId(i)
            if (a == MotionEvent.ACTION_POINTER_UP && i == ev.actionIndex) continue
            when {
                hardBlocked || isPalmSized(ev, i) -> { palmIds += id; pendingPalmIds -= id }
                blocked -> if (id !in palmIds) { palmIds += id; pendingPalmIds += id }
                id in pendingPalmIds -> { palmIds -= id; pendingPalmIds -= id; released = true }
            }
        }
        return released
    }

    /** Dedos que acaban de liberarse (el lápiz se alejó): empiezan su gesto desde aquí. */
    private fun startReleasedFingers(ev: MotionEvent) {
        if (mode != Mode.NONE || swipeId != NO_POINTER || pinchCandidate) return
        val fingers = fingerIndices(ev)
        val palm = StylusInput.palmRejection
        when {
            fingers.size >= 2 -> {
                pinchCandidate = true
                pinchDownTime = ev.eventTime
                pinchId1 = ev.getPointerId(fingers[0])
                pinchId2 = ev.getPointerId(fingers[1])
                pinchStartCx = centroidX(ev); pinchStartCy = centroidY(ev); pinchStartSpan = span(ev)
                pinchPrevCx = pinchStartCx; pinchPrevCy = pinchStartCy; pinchPrevSpan = pinchStartSpan
            }
            fingers.size == 1 && ev.pointerCount == 1 && !palm.allowFingerDrawing -> startSwipe(ev, fingers[0])
        }
    }

    private fun isPalm(id: Int) = id in palmIds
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

    private val tapDetector = MultiFingerTapDetector(slopPx = touchSlop * 1.5f, isPalm = { isPalm(it) }) { fingers ->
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
        // El lápiz está cerca: no se rehace el fondo de vidrio (podría estar por escribir).
        penHovering = a != MotionEvent.ACTION_HOVER_EXIT
        if (!penHovering) scheduleGlassRebuild()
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
        cl.catalina.cuaderno.input.LatencyMeter.measuring = isVisible
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        StylusInput.addListener(hoverListener)
        ImageCache.listeners += imageLoadedListener
    }

    /** Llegó del disco una imagen que estaba como recuadro gris: se vuelven a dibujar las cachés. */
    private val imageLoadedListener: () -> Unit = {
        if (elements.any { it is ImageElement }) rebuildCachesSoon()
    }

    /** Centro de la parte visible de la página (coordenadas de página), para insertar ahí una imagen. */
    fun visiblePageCenter(): FloatArray {
        val visible = RectF(0f, 0f, width.toFloat(), height.toFloat())
        viewport.viewToPage.mapRect(visible)
        if (!visible.intersect(pageRect)) visible.set(pageRect)
        return floatArrayOf(visible.centerX(), visible.centerY())
    }

    override fun onDetachedFromWindow() {
        StylusInput.removeListener(hoverListener)
        ImageCache.listeners -= imageLoadedListener
        removeCallbacks(holdRunnable)
        removeCallbacks(rebuildRunnable)
        removeCallbacks(glassRunnable)
        glass.release()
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
        updateMagnifier()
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
        // Entrando a un cuaderno (la tapa oculta el lienzo) y la página aún no está: no se dibuja
        // nada todavía (cada pasada cuesta ~50 ms y atrasaba la carga). setPageId la pide después.
        if (onReadyToShow != null && (shownPageId == null || !inputEnabled)) {
            cachesDirty = true
            return
        }
        cachesStale = false
        cachesDirty = false
        cacheMatrix.set(viewport.pageToView)
        renderLayer(Layer.BASE, null)
        renderLayer(Layer.INK, null)
        requestPdfDetail()
        // Al entrar: avisar apenas la hoja está lista, sin esperar al siguiente cuadro (~60 ms).
        checkReadyToShow()
    }

    private fun checkReadyToShow() {
        val ready = onReadyToShow ?: return
        if (shownPageId != null && !deskLoading && pageReady() && !transitionActive) {
            onReadyToShow = null
            invalidate()
            post { ready() }
        }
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
        if (layer == Layer.BASE) {
            drawDesk(c)
            // Sombra triple bajo la hoja (en px de pantalla), antes de la hoja. Difuminarla cuesta
            // ~40 ms, así que se guarda dibujada y se reutiliza mientras la hoja no se mueva.
            c.drawBitmap(pageShadowFor(c.width, c.height), 0f, 0f, shadowTint)
        } else c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        c.concat(cacheMatrix)
        if (layer == Layer.BASE) {
            // Hoja con esquinas de 4 dp (Radii.page).
            val rPage = PAGE_CORNER_DP * density / cacheMatrix.mapRadius(1f).coerceAtLeast(0.01f)
            pageClip.reset()
            pageClip.addRoundRect(pageRect, rPage, rPage, Path.Direction.CW)
            c.save()
            c.clipPath(pageClip)
            if (pdfRef != null) {
                c.drawRect(pageRect, pdfPagePaint)
                drawPdf(c, detail = true)
            } else {
                c.drawRect(pageRect, pagePaint)
                PaperRenderer.drawPattern(c, paper, paperPaint, pageRect.width(), pageRect.height())
            }
            c.restore()
        }
        c.clipRect(pageRect)
        // BASE: capa 0 (destacador, imágenes). INK: capa 1 (tinta) y encima la 2 (cinta adhesiva).
        val layers = if (layer == Layer.BASE) 0..0 else 1..3
        for (l in layers) {
            for (e in elements) {
                if (ElementRenderer.layerOf(e) != l) continue
                if (e.id in selectedIds) continue
                if (region != null && !RectF.intersects(e.bounds, region)) continue
                ElementRenderer.draw(c, e, inkPaint)
            }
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
        for (pass in 0..2) {
            for (e in elements) {
                if (ElementRenderer.layerOf(e) != pass) continue
                if (e.id in selectedIds) continue
                if (region != null && !RectF.intersects(e.bounds, region)) continue
                ElementRenderer.draw(c, e, inkPaint)
            }
        }
    }

    /** Agrega un elemento nuevo a las cachés sin repintar todo. */
    private fun drawIntoCaches(e: PageElement) {
        // La tinta nueva no puede quedar encima de una cinta: esa zona se repinta en orden.
        if (ElementRenderer.layerOf(e) < 2 && elements.any { (it is TapeElement || it is LinkElement) && RectF.intersects(it.bounds, e.bounds) }) {
            renderRegion(e.bounds)
            return
        }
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
        cl.catalina.cuaderno.input.LatencyMeter.onCanvasDraw() // solo anota un número
        if (!drawTransition(canvas)) drawFrame(canvas)
        // Primera página del cuaderno completa en pantalla: el editor puede quitar la tapa.
        checkReadyToShow()
        // Fondo desenfocado bajo la repisa y los paneles de vidrio. Se dibuja SIEMPRE, también
        // durante el zoom, el desplazamiento y al pasar de página (con la última copia, que se
        // rehace al quedar todo quieto): así el vidrio se ve igual en todo momento.
        if (glass.hasRegions) glass.draw(canvas)
        if (glassJustBuilt) glassJustBuilt = false else scheduleGlassRebuild()
    }

    // ------------------------------------------------------------------ vidrio de la interfaz

    private var penHovering = false
    private var glassJustBuilt = false
    private val glass = GlassBackdrop {
        glassJustBuilt = true
        invalidate()
    }
    private val glassRunnable = Runnable { rebuildGlass() }

    /**
     * Zonas (en coordenadas de esta vista) donde Compose dibuja vidrio, con su radio de esquina.
     * El lienzo dibuja ahí una versión desenfocada de sí mismo.
     */
    fun setGlassRegions(list: List<Pair<RectF, Float>>) {
        glass.setRegions(list)
        scheduleGlassRebuild()
        invalidate()
    }

    /** Espacio reservado para la repisa (arriba o a la izquierda), en px. Vuelve a "ajustar". */
    fun setChromeInsets(topPx: Float, leftPx: Float) {
        if (viewport.chromeTop == topPx && viewport.chromeLeft == leftPx) return
        val atFit = kotlin.math.abs(viewport.scale - viewport.fitScale) < viewport.fitScale * 0.01f
        viewport.chromeTop = topPx
        viewport.chromeLeft = leftPx
        if (width <= 0) return
        // Si la página estaba "ajustada", se vuelve a ajustar; con zoom, solo se reacomoda el borde.
        if (atFit) {
            resetZoom()
            // La escala de "ajustar" cambió: miniatura del pellizco y fondo de PDF a la nueva.
            createOverview()
            renderOverview(null)
            requestPdfFull()
        } else {
            viewport.reclamp()
            rebuildCaches()
            reportSelectionRect()
            invalidate()
        }
    }

    private fun scheduleGlassRebuild() {
        if (!glass.hasRegions) return
        removeCallbacks(glassRunnable)
        postDelayed(glassRunnable, GLASS_IDLE_MS)
    }

    private fun rebuildGlass() {
        // Solo con todo quieto: sin trazos, gestos ni lápiz cerca.
        if (mode != Mode.NONE || penHovering || activePointerId != NO_POINTER || swipeOffset != 0f) {
            if (!penHovering) scheduleGlassRebuild()
            return
        }
        glass.rebuild(width, height) { c ->
            if (cachesStale) drawDesk(c)
            else {
                baseCache?.let { c.drawBitmap(it, 0f, 0f, glassSnapshotPaint) }
                inkCache?.let { c.drawBitmap(it, 0f, 0f, glassSnapshotPaint) }
            }
        }
    }

    private val glassSnapshotPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private fun drawFrame(canvas: Canvas) {
        if (swipeOffset != 0f && drawPageCurl(canvas)) return
        if (swipeOffset != 0f) {
            // Deslizando para pasar de página: la hoja entera se corre junto con el dedo, y la
            // página vecina (su miniatura) aparece por el otro lado.
            drawDesk(canvas)
            canvas.save()
            if (verticalPaging) canvas.translate(0f, swipeOffset) else canvas.translate(swipeOffset, 0f)
            drawContent(canvas)
            canvas.restore()
            drawNeighbor(canvas)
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
        if (mode == Mode.TAPE) liveTape?.let { t ->
            canvas.save()
            canvas.concat(viewport.pageToView)
            canvas.clipRect(pageRect)
            TapeRenderer.draw(canvas, t, inkPaint)
            canvas.restore()
        }
        drawRuler(canvas)
        drawMagnifier(canvas)
        drawLaser(canvas)
        drawAudioHighlight(canvas)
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
        drawRuler(canvas)
    }

    /** Cachés generadas con otro zoom, estiradas a la matriz actual (con la miniatura de fondo). */
    private fun drawStaleCaches(canvas: Canvas) {
        drawDesk(canvas)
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
        for (l in 0..3) for (e in selectedElements) if (ElementRenderer.layerOf(e) == l) ElementRenderer.draw(canvas, e, inkPaint)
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

    /**
     * Deja un post-it centrado donde se tocó (dentro de la página). Se agrega como cualquier
     * elemento, así se puede deshacer, y queda seleccionado para moverlo o cambiar su tamaño.
     */
    private fun placeSticky(px: Float, py: Float) {
        val w = stickySize.coerceAtMost(pageRect.width())
        val h = (w / stickyShape.aspect).coerceAtMost(pageRect.height())
        val x = (px - w / 2f).coerceIn(pageRect.left, pageRect.right - w)
        val y = (py - h / 2f).coerceIn(pageRect.top, pageRect.bottom - h)
        val note = cl.catalina.cuaderno.ink.model.StickyNoteElement(stickyShape, x, y, w, h, stickyColor or 0xFF000000.toInt())
        onElementAdded?.invoke(note)
    }

    /** El post-it de más arriba bajo el punto, si hay. */
    private fun stickyAt(px: Float, py: Float): cl.catalina.cuaderno.ink.model.StickyNoteElement? =
        elements.lastOrNull { it is cl.catalina.cuaderno.ink.model.StickyNoteElement && Geometry.stickyContains(it, px, py) }
            as? cl.catalina.cuaderno.ink.model.StickyNoteElement

    /** La imagen de más arriba bajo el punto, si hay. */
    private fun imageAt(px: Float, py: Float): ImageElement? =
        elements.lastOrNull { it is ImageElement && Geometry.imageContains(it, px, py) } as? ImageElement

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
                val tap = isTap()
                val tapped = if (tap) textAt(selStartX, selStartY) else null
                // Tocar una imagen la selecciona (para moverla, cambiar su tamaño o girarla).
                val tappedImage = if (tap && tapped == null) imageAt(selStartX, selStartY) else null
                // Tocar un post-it lo selecciona junto con lo escrito encima (se mueven juntos).
                val tappedSticky = if (tap && tapped == null) stickyAt(selStartX, selStartY) else null
                if (tappedSticky != null) {
                    val poly = tappedSticky.corners
                    val pb = Geometry.polygonBounds(poly)
                    val i0 = elements.indexOfFirst { it.id == tappedSticky.id }
                    val ids = HashSet<Long>().apply {
                        add(tappedSticky.id)
                        elements.forEachIndexed { i, e ->
                            if (i > i0 && e !is ImageElement && e !is LinkElement && Geometry.elementInsideLasso(e, poly, pb, 0.5f)) add(e.id)
                        }
                    }
                    setSelection(ids)
                    onSelectionChanged?.invoke(ids)
                } else if (tapped != null) {
                    val ids = setOf(tapped.id)
                    setSelection(ids)
                    onSelectionChanged?.invoke(ids)
                    onTextTapped?.invoke(tapped.id)
                } else if (tappedImage != null) {
                    val ids = setOf(tappedImage.id)
                    setSelection(ids)
                    onSelectionChanged?.invoke(ids)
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

    /**
     * ¿El trazo en curso se dibuja por tramos en [liveLayer]? (bolígrafo y pluma). Con opacidad
     * menor a 100 %, la capa se dibuja opaca y se muestra con la opacidad (igual que al guardarlo).
     */
    private fun liveIncremental() = mode == Mode.INK && snappedShape == null && !magActive &&
        (activeStyle.tool == InkTool.BALLPOINT || activeStyle.tool == InkTool.FOUNTAIN)

    private val liveCompositePaint = Paint()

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
        val opaque = if (Color.alpha(activeStyle.color) == 255) activeStyle
        else activeStyle.copy(color = activeStyle.color or 0xFF000000.toInt())
        StrokeRenderer.drawPoints(c, livePoints.subList(from, n), opaque, livePaint)
        sendLowLatency(from, n, opaque)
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
            liveCompositePaint.alpha = Color.alpha(activeStyle.color)
            liveLayer?.let { canvas.drawBitmap(it, 0f, 0f, liveCompositePaint) }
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
        mode == Mode.SELECT_LASSO || isSelecting() || mode == Mode.TEXT_TAP || mode == Mode.TAPE || mode == Mode.LASER

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!inputEnabled && mode == Mode.NONE) return true
        val palm = StylusInput.palmRejection
        val blocked = palm.fingersBlocked(ev.eventTime)
        val released = markPalms(ev, blocked, palm.contactBlocked(ev.eventTime))
        tapDetector.onTouchEvent(ev, blocked)
        // Un contacto que pasó a ser palma deja de contar para los gestos que ya empezó.
        if (swipeId != NO_POINTER && isPalm(swipeId)) cancelSwipe()
        if (fingerTapId != NO_POINTER && isPalm(fingerTapId)) fingerTapId = NO_POINTER
        if ((pinchCandidate || mode == Mode.TRANSFORM || mode == Mode.RULER) && (isPalm(pinchId1) || isPalm(pinchId2))) {
            if (mode == Mode.TRANSFORM) endTransform()
            if (mode == Mode.RULER) endRulerDrag()
            pinchCandidate = false
        }

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = ev.actionIndex
                if (PalmRejection.isStylusTool(ev.getToolType(idx))) {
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
                Mode.TEXT_TAP -> {
                    val idx = ev.findPointerIndex(activePointerId)
                    if (idx >= 0 && hypot(ev.getX(idx) - textTapX, ev.getY(idx) - textTapY) > touchSlop) textTapMoved = true
                }
                Mode.TAPE -> {
                    val idx = ev.findPointerIndex(activePointerId)
                    if (!activeIsStylus && blocked) cancelActive()
                    else if (idx >= 0) { updateTape(ev.getX(idx), ev.getY(idx)); invalidate() }
                }
                Mode.LASER -> {
                    val idx = ev.findPointerIndex(activePointerId)
                    if (idx >= 0) {
                        for (h in 0 until ev.historySize) addLaserPoint(ev.getHistoricalX(idx, h), ev.getHistoricalY(idx, h), false)
                        addLaserPoint(ev.getX(idx), ev.getY(idx), false)
                    }
                }
                Mode.RULER -> if (blocked) endRulerDrag() else updateRulerDrag(ev)
                Mode.TRANSFORM -> if (blocked) endTransform() else updatePinch(ev)
                Mode.NONE -> {
                    if (released) startReleasedFingers(ev)
                    trackFingerTap(ev, blocked)
                    when {
                        pinchCandidate -> if (blocked) pinchCandidate = false else maybeStartTransform(ev)
                        swipeId != NO_POINTER -> if (blocked || ev.pointerCount > 1) cancelSwipe() else updateSwipe(ev)
                    }
                }
            }

            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                val idx = ev.actionIndex
                val id = ev.getPointerId(idx)
                if (id == fingerTapId) {
                    fingerTapId = NO_POINTER
                    if (ev.eventTime - fingerTapTime < FINGER_TAP_MS && !blocked && !swiping) handleTap(ev.getX(idx), ev.getY(idx))
                }
                if (mode == Mode.RULER && (id == pinchId1 || id == pinchId2)) endRulerDrag()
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
                                Mode.TAPE -> updateTape(ev.getX(idx), ev.getY(idx))
                                Mode.LASER, Mode.TEXT_TAP -> {}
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
                palmIds.remove(id)
                pendingPalmIds.remove(id)
                if (ev.actionMasked == MotionEvent.ACTION_UP) {
                    palmIds.clear()
                    pendingPalmIds.clear()
                    if (mode == Mode.TRANSFORM) endTransform()
                    pinchCandidate = false
                    cursorX = Float.NaN // si el lápiz sigue en hover, el listener lo vuelve a mostrar
                    invalidate()
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                fingerTapId = NO_POINTER
                palmIds.clear()
                pendingPalmIds.clear()
                if (mode == Mode.RULER) endRulerDrag()
                cancelSwipe()
                // Si el sistema anula el gesto mientras el lápiz escribe, lo ya escrito se conserva.
                if (mode == Mode.INK && activeIsStylus && livePoints.size > 1) finishActive() else cancelActive()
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
        if (blocked || isPalm(ev.getPointerId(idx))) return // lápiz cerca o tamaño de palma: es la palma
        val fingers = fingerIndices(ev)
        if (fingers.size == 1 && mode == Mode.NONE && !palm.allowFingerDrawing && !isPalmSized(ev, idx)) {
            fingerTapId = ev.getPointerId(idx)
            fingerTapX = ev.getX(idx)
            fingerTapY = ev.getY(idx)
            fingerTapTime = ev.eventTime
        } else {
            fingerTapId = NO_POINTER
        }
        if (fingers.size >= 2 && mode == Mode.NONE && rulerVisible && fingersOnRuler(ev, fingers[0], fingers[1])) {
            cancelSwipe()
            pinchCandidate = false
            beginRulerDrag(ev, fingers[0], fingers[1])
            return
        }
        if (fingers.size >= 2) {
            // Un segundo dedo convierte el gesto en pellizco: se descarta lo que hacía el primero.
            cancelSwipe()
            if (isDrawingMode() && !activeIsStylus) cancelActive()
            if (mode == Mode.NONE && !blocked) {
                pinchCandidate = true
                pinchDownTime = ev.eventTime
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

    // ------------------------------------------------------------------ herramienta de texto

    private var textTapX = 0f // en pantalla
    private var textTapY = 0f
    private var textTapMoved = false

    /** Un toque (sin arrastrar) con la herramienta de texto: editar el texto tocado o crear uno. */
    private fun finishTextTap() {
        if (textTapMoved) return
        toPage(textTapX, textTapY)
        val px = mapBuf[0]
        val py = mapBuf[1]
        if (!pageRect.contains(px, py)) return
        if (selection == ToolSelection.STICKY) { placeSticky(px, py); return }
        val t = textAt(px, py)
        if (t != null) onTextTapped?.invoke(t.id) else onTextPlace?.invoke(px, py)
    }

    // ------------------------------------------------------------------ pasar página deslizando

    /**
     * Empieza a seguir un dedo que podría pasar la página. Para no confundirlo con la palma:
     * solo con un único toque en pantalla, que no sea del tamaño de una palma, sin zoom, y
     * (lo revisa onFingerDown antes) con el lápiz lejos.
     */
    private fun startSwipe(ev: MotionEvent, idx: Int) {
        if (onSwipePage == null || awaitingPageSwap || magnifierOn) return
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
        // En vertical se intercambian los ejes: el "avance" es hacia arriba.
        val dx = if (verticalPaging) ev.getY(idx) - swipeStartY else ev.getX(idx) - swipeStartX
        val dy = if (verticalPaging) ev.getX(idx) - swipeStartX else ev.getY(idx) - swipeStartY
        if (!swiping) {
            val slop = touchSlop * 2f
            when {
                // Movimiento en el otro eje: no es un pase de página.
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
        val dx = if (verticalPaging) ev.getY(idx) - swipeStartY else ev.getX(idx) - swipeStartX
        val dt = (ev.eventTime - swipeStartTime).coerceAtLeast(1L)
        val dir = if (dx < 0f) 1 else -1
        val available = if (dir > 0) hasNextPage else hasPrevPage
        val extent = swipeExtent()
        // Pasa si se arrastró un buen trecho, o si fue un gesto rápido ("fling").
        val far = abs(dx) > extent * SWIPE_DISTANCE_FRACTION
        val fast = abs(dx) > SWIPE_MIN_FLING_DP * density && abs(dx) / dt > SWIPE_MIN_VELOCITY_DP_MS * density
        if (available && (far || fast)) {
            swipeDir = dir
            animateSwipe(to = -dir * extent, duration = if (canCurl(dir)) TURN_FINISH_MS else 170L) {
                awaitingPageSwap = true
                pageArrived = false
                postDelayed(swipeTimeoutRunnable, 1500L) // por si la página nueva no llegara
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
            interpolator = android.view.animation.DecelerateInterpolator(1.6f)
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
        if (id != shownPageId && cachesDirty) rebuildCachesSoon() // quedó pendiente al entrar
        if (id != shownPageId) {
            val hadPage = shownPageId != null
            shownPageId = id
            if (!transitionActive && !awaitingPageSwap) transitionTarget = null
            // Cada página nueva se muestra encajada ("ajustar"), igual que su miniatura al pasar
            // de página; así no hay un reacomodo de tamaño al terminar. Con zoom de verdad se respeta.
            if (hadPage && viewport.scale <= viewport.fitScale * 1.05f) {
                viewport.fit()
                rebuildCachesSoon()
                reportSelectionRect()
            }
            if (awaitingPageSwap) pageArrived = true
        }
        // Se espera a que la página nueva esté cargada (si no, se vería vacía un instante).
        if (!awaitingPageSwap || !pageArrived || !inputEnabled) return
        awaitingPageSwap = false
        pageArrived = false
        removeCallbacks(swipeTimeoutRunnable)
        // Se congela el último cuadro de la vuelta (la miniatura ya en su lugar) y, cuando la
        // página real esté lista, se funde con ella: sin saltos ni reacomodos visibles.
        swipeAnimator?.cancel()
        captureTransition()
        swipeOffset = 0f
        invalidate()
    }

    // ------------------------------------------------------------------ transición entre páginas

    private var transitionBmp: Bitmap? = null
    private var transitionActive = false
    private var transitionFade: ValueAnimator? = null
    private var transitionAlpha = 255
    private var transitionStart = 0L
    private var transitionTarget: Long? = null
    private val transitionPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    /**
     * El editor la llama ANTES de pasarle la hoja, el tamaño y los trazos de otra página: se
     * congela lo que se ve ahora y se muestra eso hasta que la página nueva esté completa
     * (trazos cargados, cachés al día, fondo de PDF listo); luego se funde en 160 ms.
     * Así no se ven los pasos intermedios (hoja vieja con trazos nuevos, página vacía, etc.).
     */
    fun beginPageChange(id: Long?) {
        if (id == null || id == shownPageId || id == transitionTarget || shownPageId == null) return
        transitionTarget = id
        // También tras la vuelta de hoja: se congela su último cuadro AHORA, antes de que el
        // lienzo reciba la hoja, el tamaño y los trazos de la página nueva.
        captureTransition()
    }

    private fun captureTransition() {
        if (width == 0 || height == 0) return
        var b = transitionBmp
        if (b == null || b.width != width || b.height != height) {
            b?.recycle()
            b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            transitionBmp = b
        }
        val c = Canvas(b)
        if (transitionActive && transitionFade == null) {
            // Ya había un cuadro congelado (cambios seguidos): se conserva tal cual.
        } else {
            drawDesk(c)
            drawFrame(c)
        }
        transitionFade?.cancel()
        transitionFade = null
        transitionAlpha = 255
        transitionActive = true
        transitionStart = android.os.SystemClock.uptimeMillis()
        invalidate()
    }

    private fun pageReady() = !awaitingPageSwap && inputEnabled && !cachesDirty && (pdfRef == null || pdfFull?.ref == pdfRef)

    /** Dibuja el cuadro congelado. Devuelve true si lo tapa todo (no hace falta dibujar debajo). */
    private fun drawTransition(canvas: Canvas): Boolean {
        val snap = transitionBmp
        if (!transitionActive || snap == null || snap.isRecycled) return false
        if (transitionFade == null) {
            val waited = android.os.SystemClock.uptimeMillis() - transitionStart
            if (pageReady() || waited > TRANSITION_TIMEOUT_MS) {
                startTransitionFade()
            } else {
                canvas.drawBitmap(snap, 0f, 0f, null)
                postInvalidateOnAnimation() // vuelve a mirar en el próximo cuadro
                return true
            }
        }
        drawFrame(canvas)
        transitionPaint.alpha = transitionAlpha
        canvas.drawBitmap(snap, 0f, 0f, transitionPaint)
        return true
    }

    private fun startTransitionFade() {
        transitionFade = ValueAnimator.ofInt(255, 0).apply {
            duration = TRANSITION_FADE_MS
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener {
                transitionAlpha = it.animatedValue as Int
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (transitionFade === animation) endTransition()
                }
            })
            start()
        }
    }

    /** Quita el cuadro congelado al instante (p. ej., si el lápiz toca la pantalla). */
    private fun endTransition() {
        if (!transitionActive) return
        transitionActive = false
        val f = transitionFade
        transitionFade = null
        f?.cancel()
        transitionTarget = null
        invalidate()
    }

    private var pageArrived = false

    private fun swipeExtent() = if (verticalPaging) height.toFloat() else width.toFloat()

    // ------------------------------------------------------------------ hoja que se da vuelta

    private val curlPath = Path()
    private val curlHalf = Path()
    private val curlMatrix = Matrix()
    private val curlRect = RectF()
    private val curlUnder = RectF()
    private val curlValues = FloatArray(9)
    private val flapPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val curlShadePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** El efecto de hoja solo va en horizontal, sin zoom y con la miniatura vecina ya cargada. */
    private fun canCurl(dir: Int): Boolean {
        if (verticalPaging || width == 0) return false
        val bmp = (if (dir > 0) nextBmp else prevBmp) ?: return false
        val size = if (dir > 0) nextSize else prevSize
        return !bmp.isRecycled && size[0] > 0f
    }

    /**
     * Pasar de página con las flechas: la hoja se da vuelta sola (como al deslizar el dedo) y
     * luego aparece la página nueva. Devuelve false si no se puede animar (el editor cambia de
     * página directo). Si ya hay una vuelta en curso, la pulsación se ignora.
     */
    fun turnPage(dir: Int): Boolean {
        if (swipeAnimator?.isRunning == true || awaitingPageSwap) return true
        if (mode != Mode.NONE || swipeId != NO_POINTER) return false
        if (!(if (dir > 0) hasNextPage else hasPrevPage) || onSwipePage == null) return false
        if (viewport.scale > viewport.fitScale * 1.05f || !canCurl(dir)) return false
        swipeDir = dir
        swipeOffset = -dir * 1f // arranca desde la hoja plana
        animateSwipe(to = -dir * swipeExtent(), duration = TURN_ARROW_MS) {
            awaitingPageSwap = true
            pageArrived = false
            postDelayed(swipeTimeoutRunnable, 1500L)
            onSwipePage?.invoke(dir)
        }
        return true
    }

    /**
     * Dibuja la vuelta de hoja. Hacia adelante, la hoja actual se levanta desde el borde derecho
     * y deja ver la siguiente; hacia atrás, la anterior vuelve desde la izquierda y tapa la actual.
     * Geometría: la esquina C de la hoja que gira va al punto T; el doblez es la mediatriz de CT.
     * La parte de la hoja del lado de C se refleja sobre el doblez (es el reverso de la hoja).
     */
    private fun drawPageCurl(canvas: Canvas): Boolean {
        val forward = swipeOffset < 0f
        val dir = if (forward) 1 else -1
        if (!canCurl(dir)) return false
        val neighbor = (if (forward) nextBmp else prevBmp)!!
        val nSize = if (forward) nextSize else prevSize
        // Rectángulo en pantalla de la página actual (sin zoom = encajada) y de la vecina.
        val cur = RectF(pageRect).also { viewport.pageToView.mapRect(it) }
        val nb = viewport.fitRectFor(nSize[0], nSize[1])
        val turning = if (forward) cur else nb
        val under = if (forward) nb else cur
        curlRect.set(turning); curlUnder.set(under)

        val p = (abs(swipeOffset) / swipeExtent()).coerceIn(0f, 1f)
        val q = if (forward) p else 1f - p // cuánto se ha dado vuelta la hoja que gira
        val w = curlRect.width()
        val h = curlRect.height()
        // Trayectoria FIJA: siempre se dobla la esquina inferior derecha y solo importa cuánto se
        // ha avanzado en horizontal (q). La altura del dedo o del lápiz no cambia la animación.
        val cx = curlRect.right
        val cy = curlRect.bottom
        // La esquina se levanta un poco a mitad de la vuelta, siempre igual.
        val lift = -h * 0.08f * kotlin.math.sin(Math.PI.toFloat() * q)
        var tx = cx - 2f * w * q
        var ty = cy + lift
        // La hoja sigue unida al lomo: T no puede alejarse más que el ancho desde el lomo.
        val sx = curlRect.left
        val dl = hypot(tx - sx, ty - cy)
        if (dl > w) { tx = sx + (tx - sx) * w / dl; ty = cy + (ty - cy) * w / dl }

        drawDesk(canvas)
        // 1) La hoja de abajo, completa.
        if (forward) drawCurlBitmap(canvas, neighbor, under) else drawContent(canvas)

        val len = hypot(tx - cx, ty - cy)
        if (len < 0.5f) {
            // Todavía plana.
            if (forward) drawContent(canvas) else drawCurlBitmap(canvas, neighbor, turning)
            return true
        }
        val dx = (tx - cx) / len
        val dy = (ty - cy) / len
        val mx = (tx + cx) / 2f
        val my = (ty + cy) / 2f
        val big = (width + height).toFloat() * 2f
        val nx = -dy; val ny = dx

        // Semiplano que queda (lado contrario a la esquina): +d.
        curlHalf.reset()
        curlHalf.moveTo(mx + nx * big, my + ny * big)
        curlHalf.lineTo(mx - nx * big, my - ny * big)
        curlHalf.lineTo(mx - nx * big + dx * big, my - ny * big + dy * big)
        curlHalf.lineTo(mx + nx * big + dx * big, my + ny * big + dy * big)
        curlHalf.close()

        // 2) Sombra sobre la hoja de abajo, junto al doblez (del lado de la esquina).
        val shadeLen = 36f * density + w * 0.08f * (1f - q)
        canvas.save()
        canvas.clipRect(curlUnder)
        canvas.clipOutPathCompat(curlHalf)
        curlShadePaint.shader = LinearGradient(
            mx, my, mx - dx * shadeLen, my - dy * shadeLen,
            intArrayOf(0x66000000, 0x22000000, 0x00000000), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP,
        )
        curlShadePaint.alpha = (((1f - q) / 0.15f).coerceIn(0f, 1f) * 255).toInt()
        canvas.drawPaint(curlShadePaint)
        canvas.restore()

        // 3) Lo que queda plano de la hoja que gira.
        canvas.save()
        canvas.clipRect(curlRect)
        canvas.clipPath(curlHalf)
        if (forward) drawContent(canvas) else drawCurlBitmap(canvas, neighbor, turning)
        canvas.restore()

        // 4) El reverso (la solapa): la parte doblada reflejada sobre el doblez.
        curlPath.reset()
        curlPath.addRect(curlRect, Path.Direction.CW)
        curlPath.op(curlHalf, Path.Op.DIFFERENCE) // parte doblada (lado de la esquina)
        val dot = mx * dx + my * dy
        curlValues[0] = 1f - 2f * dx * dx; curlValues[1] = -2f * dx * dy; curlValues[2] = 2f * dot * dx
        curlValues[3] = -2f * dx * dy; curlValues[4] = 1f - 2f * dy * dy; curlValues[5] = 2f * dot * dy
        curlValues[6] = 0f; curlValues[7] = 0f; curlValues[8] = 1f
        curlMatrix.setValues(curlValues)
        curlPath.transform(curlMatrix)
        // Papel del reverso: el color de la hoja un poco más apagado, con sombra hacia la hoja.
        // Al final de la vuelta la hoja ya pasó al otro lado: el reverso se desvanece.
        val flapAlpha = (((1f - q) / 0.15f).coerceIn(0f, 1f) * 255).toInt()
        if (flapAlpha == 0) return true
        flapPaint.shader = null
        flapPaint.color = blendColor(pagePaint.color, 0xFF000000.toInt(), 0.06f)
        flapPaint.alpha = flapAlpha
        flapPaint.setShadowLayer(14f * density, -dx * 4f * density, 3f * density, (0x40 * flapAlpha / 255) shl 24)
        canvas.drawPath(curlPath, flapPaint)
        flapPaint.clearShadowLayer()
        // Sombreado curvo del reverso: más oscuro en el doblez y un brillo suave al medio.
        val flapLen = (len / 2f).coerceAtLeast(1f)
        flapPaint.shader = LinearGradient(
            mx, my, mx + dx * flapLen, my + dy * flapLen,
            intArrayOf(0x2E000000, 0x0A000000, 0x18FFFFFF, 0x08000000),
            floatArrayOf(0f, 0.25f, 0.6f, 1f), Shader.TileMode.CLAMP,
        )
        flapPaint.alpha = flapAlpha
        canvas.drawPath(curlPath, flapPaint)
        flapPaint.shader = null
        return true
    }

    /** Miniatura de una página con la misma sombra y esquinas que la hoja real (sin saltos al cambiar). */
    private fun drawCurlBitmap(canvas: Canvas, bmp: Bitmap, r: RectF) {
        val rr = PAGE_CORNER_DP * density
        for ((l, paint) in pageShadowLayers) {
            tmpRectF.set(r)
            tmpRectF.inset(-l[2] * density, -l[2] * density)
            tmpRectF.offset(0f, l[0] * density)
            canvas.drawRoundRect(tmpRectF, rr, rr, paint)
        }
        canvas.save()
        curlClip.reset()
        curlClip.addRoundRect(r, rr, rr, Path.Direction.CW)
        canvas.clipPath(curlClip)
        canvas.drawRect(r, pagePaint)
        canvas.drawBitmap(bmp, null, r, bitmapPaint)
        canvas.restore()
    }
    private val curlClip = Path()

    private fun Canvas.clipOutPathCompat(path: Path) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) clipOutPath(path)
        else @Suppress("DEPRECATION") clipPath(path, android.graphics.Region.Op.DIFFERENCE)
    }

    private fun blendColor(a: Int, b: Int, t: Float): Int {
        fun ch(sh: Int) = (((a shr sh) and 0xFF) * (1 - t) + ((b shr sh) and 0xFF) * t).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** Dibuja la miniatura de la página vecina junto a la hoja que se desliza. */
    private fun drawNeighbor(canvas: Canvas) {
        val toNext = swipeOffset < 0f
        val bmp = (if (toNext) nextBmp else prevBmp) ?: return
        if (bmp.isRecycled) return
        val size = if (toNext) nextSize else prevSize
        if (size[0] <= 0f) return
        val r = viewport.fitRectFor(size[0], size[1])
        val shift = swipeOffset + (if (toNext) 1 else -1) * swipeExtent()
        if (verticalPaging) r.offset(0f, shift) else r.offset(shift, 0f)
        drawCurlBitmap(canvas, bmp, r)
    }

    private fun fingerIndices(ev: MotionEvent): List<Int> {
        val out = ArrayList<Int>(ev.pointerCount)
        for (i in 0 until ev.pointerCount) {
            if (ev.actionMasked == MotionEvent.ACTION_POINTER_UP && i == ev.actionIndex) continue
            if (!PalmRejection.isStylusTool(ev.getToolType(i)) && !isPalm(ev.getPointerId(i))) out += i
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
        magActive = magnifierOn && magRect.contains(ev.getX(idx), ev.getY(idx))
        if (magActive && (selection == ToolSelection.SELECT || selection == ToolSelection.TEXT || selection == ToolSelection.STICKY || selection == ToolSelection.LASER) && !wantsEraser(ev, idx)) {
            // En la franja solo se escribe, se trazan líneas/cintas o se borra.
            magActive = false
            activePointerId = NO_POINTER
            return
        }
        when {
            wantsEraser(ev, idx) -> beginErase(ev, idx)
            selection == ToolSelection.SELECT -> beginSelect(ev, idx)
            selection == ToolSelection.TAPE -> {
                mode = Mode.TAPE
                toPage(ev.getX(idx), ev.getY(idx))
                tapeStartX = mapBuf[0]
                tapeStartY = mapBuf[1]
                liveTape = null
            }
            selection == ToolSelection.LASER -> {
                mode = Mode.LASER
                addLaserPoint(ev.getX(idx), ev.getY(idx), true)
            }
            selection == ToolSelection.TEXT || selection == ToolSelection.STICKY -> {
                mode = Mode.TEXT_TAP
                textTapX = ev.getX(idx)
                textTapY = ev.getY(idx)
                textTapMoved = false
            }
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
                rulerSnap = rulerEdgeNear(ev.getX(idx), ev.getY(idx))
                addPoint(ev.getX(idx), ev.getY(idx), pressureOf(ev, idx, isStylus), ev.eventTime,
                    ev.getAxisValue(MotionEvent.AXIS_TILT, idx), ev.getAxisValue(MotionEvent.AXIS_ORIENTATION, idx),
                    first = true)
                if (isStylus) cl.catalina.cuaderno.input.LatencyMeter.firstPointQueued(ev.eventTime)
                holdAnchorX = ev.getX(idx)
                holdAnchorY = ev.getY(idx)
                restartHoldTimer()
                drawLiveIncrement() // el primer punto se ve de inmediato
            }
        }
        invalidate() // el primer punto ya está en la capa en vivo: se muestra en el próximo cuadro
    }

    private fun finishActive() {
        removeCallbacks(holdRunnable)
        val wasInk = mode == Mode.INK
        if (wasInk) endLowLatency(cancel = false)
        when (mode) {
            Mode.INK -> finishStroke()
            Mode.LINE -> finishLine()
            Mode.ERASE -> finishErase()
            Mode.SELECT_LASSO, Mode.SEL_MOVE, Mode.SEL_SCALE, Mode.SEL_ROTATE -> finishSelect()
            Mode.TEXT_TAP -> finishTextTap()
            Mode.TAPE -> finishTape()
            else -> {}
        }
        rulerSnap = -1
        if (wasInk && magActive && magLastStripX > magRect.left + magRect.width() * MAG_ADVANCE_ZONE) magnifierStep(1)
        magActive = false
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
        if (wasInk) endLowLatency(cancel = true)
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
        liveTape = null
        rulerSnap = -1
        magActive = false
        clearLiveLayer()
        selTransform = Affine.IDENTITY
        if (wasInk) onInkActiveChanged?.invoke(false)
        afterGesture()
        reportSelectionRect()
        invalidate()
    }

    private fun abortFingerGestures() {
        endTransition() // el lápiz siempre ve la página real
        resetSwipe() // el lápiz siempre gana: la hoja vuelve a su lugar de inmediato
        // La palma pudo estar "arrastrando" la regla con dos contactos: se suelta para que el lápiz escriba.
        if (mode == Mode.RULER) endRulerDrag()
        if (isDrawingMode() && !activeIsStylus) cancelActive()
        // El zoom se corta sin regenerar las cachés aquí (eso demoraría el inicio del trazo).
        if (mode == Mode.TRANSFORM) endTransform(deferRebuild = true)
        pinchCandidate = false
    }

    private fun toPage(vx: Float, vy: Float) {
        mapBuf[0] = vx
        mapBuf[1] = vy
        (if (magActive) magViewToPage else viewport.viewToPage).mapPoints(mapBuf)
    }

    /** Píxeles por punto de página de la entrada actual (la lupa amplía más que la vista). */
    private val inputScale: Float get() = if (magActive) magScale else viewport.scale

    private fun addElement(e: PageElement) {
        elements = elements + e
        drawIntoCaches(e)
        onElementAdded?.invoke(e)
    }

    // ------------------------------------------------------------------ trazo

    private fun addSamples(ev: MotionEvent, idx: Int) {
        if (snappedShape != null) return // la figura ya se reconoció: se ignoran los movimientos
        magLastStripX = ev.getX(idx)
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
        if (rulerSnap >= 0) projectOnRuler(rulerSnap)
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
        if (shapesEnabled && rulerSnap < 0) postDelayed(holdRunnable, HOLD_MS)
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
            fillColor = shapeFillAlpha?.takeIf { r.kind != ShapeKind.LINE && r.kind != ShapeKind.ARROW }?.let { a ->
                ((a.coerceIn(0f, 1f) * 255).toInt() shl 24) or (activeStyle.color and 0x00FFFFFF)
            },
        )
        endLowLatency(cancel = true) // el trazo a mano se reemplaza por la figura limpia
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
        val r = eraserSizeDp * density / 2f / inputScale
        var dirty: RectF? = null
        val hit = ArrayList<PageElement>()
        for (e in elements) {
            // Las imágenes no se borran con el círculo (se perderían al borrar la tinta escrita
            // encima): se eliminan con el borrador de lazo o seleccionándolas.
            if (e is ImageElement || e is LinkElement || e is cl.catalina.cuaderno.ink.model.StickyNoteElement) continue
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

    // ------------------------------------------------------------------ lupa: estado y dibujo

    private var magBoxX = MAG_MARGIN // recuadro en la página (pt)
    private var magBoxY = MAG_MARGIN
    private var magBoxW = MAG_DEFAULT_W
    private val magBoxH: Float get() = if (magScale > 0f) magRect.height() / magScale else magBoxW / 3f
    private val magRect = RectF()
    private var magScale = 1f
    private val magPageToView = Matrix()
    private val magViewToPage = Matrix()
    /** El gesto en curso empezó dentro de la franja ampliada. */
    private var magActive = false
    private var magLastStripX = 0f
    private val magBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = 0xFF1E88E5.toInt()
    }
    private val magBoxFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x141E88E5 }
    private val magAdvance = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x121E88E5 }
    private val magShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(10f * density, 0f, 3f * density, 0x55000000)
    }

    private fun updateMagnifier() {
        if (!magnifierOn || width == 0) {
            if (!magRect.isEmpty) { magRect.setEmpty(); onMagnifierRect?.invoke(null) }
            return
        }
        val margin = 12f * density
        val stripH = (height * 0.3f).coerceIn(150f * density, 320f * density)
        magRect.set(margin, height - stripH - margin, width - margin, height - margin)
        magScale = magRect.width() / magBoxW
        magPageToView.setScale(magScale, magScale)
        magPageToView.postTranslate(magRect.left - magBoxX * magScale, magRect.top - magBoxY * magScale)
        magPageToView.invert(magViewToPage)
        onMagnifierRect?.invoke(RectF(magRect))
    }

    private fun drawMagnifier(canvas: Canvas) {
        if (!magnifierOn || magRect.isEmpty) return
        // El recuadro sobre la página.
        tmpRectF.set(magBoxX, magBoxY, magBoxX + magBoxW, magBoxY + magBoxH)
        viewport.pageToView.mapRect(tmpRectF)
        canvas.drawRect(tmpRectF, magBoxFill)
        canvas.drawRect(tmpRectF, magBorder)
        // La franja ampliada: hoja + elementos del recuadro, dibujados en grande (vectores).
        val r = 10f * density
        canvas.drawRoundRect(magRect, r, r, magShadow)
        canvas.save()
        canvas.clipRect(magRect)
        canvas.drawColor(if (pdfRef != null) Color.WHITE else paper.color.argb)
        canvas.concat(magPageToView)
        val box = RectF(magBoxX, magBoxY, magBoxX + magBoxW, magBoxY + magBoxH)
        canvas.clipRect(pageRect)
        if (pdfRef != null) drawPdf(canvas, detail = false)
        else PaperRenderer.drawPattern(canvas, paper, paperPaint, pageRect.width(), pageRect.height())
        for (l in 0..2) for (e in elements) {
            if (ElementRenderer.layerOf(e) == l && RectF.intersects(e.bounds, box)) ElementRenderer.draw(canvas, e, inkPaint)
        }
        if (mode == Mode.INK && magActive) {
            snappedShape?.let { ElementRenderer.draw(canvas, it, inkPaint) }
                ?: StrokeRenderer.drawPoints(canvas, livePoints, activeStyle, inkPaint)
        }
        if (mode == Mode.LINE && magActive) liveLine?.let { ElementRenderer.draw(canvas, it, inkPaint) }
        if (mode == Mode.TAPE && magActive) liveTape?.let { TapeRenderer.draw(canvas, it, inkPaint) }
        canvas.restore()
        // Zona de avance: al escribir aquí, el recuadro avanza solo.
        canvas.drawRect(magRect.left + magRect.width() * MAG_ADVANCE_ZONE, magRect.top, magRect.right, magRect.bottom, magAdvance)
        canvas.drawRoundRect(magRect, r, r, magBorder)
    }

    // ------------------------------------------------------------------ cinta adhesiva (Fase 14)

    private var liveTape: TapeElement? = null
    private var tapeStartX = 0f // en página
    private var tapeStartY = 0f

    private fun updateTape(vx: Float, vy: Float) {
        toPage(vx, vy)
        val g = ShapeRecognizer.snapLine(tapeStartX, tapeStartY, mapBuf[0], mapBuf[1])
        liveTape = TapeElement(g[0], g[1], g[2], g[3], tapeWidth, tapeColor)
    }

    private fun finishTape() {
        val t = liveTape
        liveTape = null
        if (t == null || t.length * viewport.scale < touchSlop) {
            // Un toque con la herramienta de cinta: destapa/tapa la cinta tocada.
            tapeAt(tapeStartX, tapeStartY)?.let { toggleTape(it) }
            return
        }
        addElement(t)
    }

    private fun tapeAt(px: Float, py: Float): TapeElement? =
        elements.lastOrNull { it is TapeElement && Geometry.tapeContains(it, px, py) } as? TapeElement

    private fun toggleTape(t: TapeElement) {
        val changed = t.copy(hidden = !t.hidden)
        elements = elements.map { if (it.id == t.id) changed else it }
        renderRegion(t.bounds)
        invalidate()
        onElementChanged?.invoke(changed)
    }

    // ------------------------------------------------------------------ toque de un dedo

    private var fingerTapId = NO_POINTER
    private var fingerTapX = 0f
    private var fingerTapY = 0f
    private var fingerTapTime = 0L

    private fun trackFingerTap(ev: MotionEvent, blocked: Boolean) {
        if (fingerTapId == NO_POINTER) return
        val idx = ev.findPointerIndex(fingerTapId)
        if (blocked || idx < 0 || ev.pointerCount > 1 ||
            hypot(ev.getX(idx) - fingerTapX, ev.getY(idx) - fingerTapY) > touchSlop
        ) fingerTapId = NO_POINTER
    }

    /** Toque corto de un dedo: destapa/tapa una cinta; si no hay cinta, avisa (enlaces, audio). */
    private fun handleTap(vx: Float, vy: Float) {
        toPage(vx, vy)
        val px = mapBuf[0]
        val py = mapBuf[1]
        if (!pageRect.contains(px, py)) return
        val tape = tapeAt(px, py)
        val link = if (tape == null) elements.lastOrNull { it is LinkElement && it.bounds.contains(px, py) } as? LinkElement else null
        when {
            tape != null -> toggleTape(tape)
            link != null -> onLinkTapped?.invoke(link)
            onPageTap?.invoke(px, py) == true -> {}
            magnifierOn && !magRect.contains(vx, vy) -> {
                // Con la lupa, tocar la página lleva el recuadro a ese lugar.
                magBoxX = px - magBoxW * 0.1f
                magBoxY = py - magBoxH * 0.5f
                clampMagBox()
            }
        }
    }

    // ------------------------------------------------------------------ puntero láser (Fase 14)

    /** Puntos del láser en pantalla con su hora; se desvanecen solos y no se guardan. */
    private class LaserPoint(val x: Float, val y: Float, val time: Long, val startsTrail: Boolean)
    private val laserPoints = ArrayList<LaserPoint>(256)
    private val laserGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 10f * density
    }
    private val laserCore = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 3f * density
    }

    private fun addLaserPoint(vx: Float, vy: Float, start: Boolean) {
        laserPoints += LaserPoint(vx, vy, android.os.SystemClock.uptimeMillis(), start)
        invalidate()
    }

    // ------------------------------------------------------------------ audio sincronizado (Fase 19)

    /**
     * Mientras se reproduce una grabación: devuelve la hora (ms desde 1970) del momento que suena.
     * Los trazos hechos en el último segundo y medio de ese momento se resaltan.
     */
    var audioClock: (() -> Long?)? = null
        set(value) { field = value; invalidate() }

    private val audioPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66FFC107 }
    private val audioRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        color = 0xCCFF8F00.toInt()
    }

    private fun drawAudioHighlight(canvas: Canvas) {
        val now = audioClock?.invoke() ?: return
        canvas.save()
        canvas.concat(viewport.pageToView)
        for (e in elements) {
            if (e !is Stroke) continue
            val t = e.id / 1000L // el id es la hora de creación en microsegundos
            if (t > now || now - t > AUDIO_WINDOW_MS) continue
            tmpRectF.set(e.bounds)
            tmpRectF.inset(-4f, -4f)
            canvas.drawRoundRect(tmpRectF, 4f, 4f, audioPaint)
            canvas.drawRoundRect(tmpRectF, 4f, 4f, audioRing)
        }
        canvas.restore()
        postInvalidateOnAnimation()
    }

    private fun drawLaser(canvas: Canvas) {
        if (laserPoints.isEmpty()) return
        val now = android.os.SystemClock.uptimeMillis()
        // Mientras el lápiz sigue apuntando, el trazo actual no se borra.
        val holding = mode == Mode.LASER
        laserPoints.removeAll { !holding && now - it.time > LASER_FADE_MS }
        for (i in 1 until laserPoints.size) {
            val a = laserPoints[i - 1]
            val b = laserPoints[i]
            if (b.startsTrail) continue
            val age = if (holding) 0L else now - b.time
            val k = (1f - age.toFloat() / LASER_FADE_MS).coerceIn(0f, 1f)
            laserGlow.color = Color.argb((90 * k).toInt(), 255, 40, 40)
            laserCore.color = Color.argb((255 * k).toInt(), 255, 235, 235)
            canvas.drawLine(a.x, a.y, b.x, b.y, laserGlow)
            canvas.drawLine(a.x, a.y, b.x, b.y, laserCore)
        }
        if (laserPoints.size == 1) {
            val p = laserPoints[0]
            canvas.drawPoint(p.x, p.y, laserGlow.apply { color = 0x5AFF2828 })
        }
        if (laserPoints.isNotEmpty()) postInvalidateOnAnimation()
    }

    // ------------------------------------------------------------------ regla (Fase 14)

    private var rulerCx = 0f // centro, en página
    private var rulerCy = 0f
    private var rulerAngle = 0f // grados
    /** Borde de la regla al que se ajusta el trazo en curso (0 = superior, 1 = inferior, -1 = ninguno). */
    private var rulerSnap = -1
    private var rulerPrevCx = 0f // en pantalla
    private var rulerPrevCy = 0f
    private var rulerPrevAngle = 0f
    private val rulerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xD9F7F4EC.toInt() }
    private val rulerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFF8D8170.toInt()
    }
    private val rulerTick = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF5B5246.toInt() }
    private val rulerText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF3E372E.toInt()
        textAlign = Paint.Align.CENTER
    }
    private val rulerAngleText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2F5D8A.toInt()
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val rulerLength get() = maxOf(pageRect.width(), pageRect.height()) * 0.8f

    /** Ángulo mostrado, entre 0° y 180°. */
    private fun rulerDegrees(): Int {
        var d = (-rulerAngle) % 180f
        if (d < 0f) d += 180f
        return d.roundToInt() % 180
    }

    private fun drawRuler(canvas: Canvas) {
        if (!rulerVisible) return
        val len = rulerLength
        val half = len / 2f
        val t = RULER_THICKNESS / 2f
        canvas.save()
        canvas.concat(viewport.pageToView)
        canvas.translate(rulerCx, rulerCy)
        canvas.rotate(rulerAngle)
        canvas.drawRoundRect(-half, -t, half, t, 3f, 3f, rulerFill)
        rulerBorder.strokeWidth = 1f / viewport.scale * density
        canvas.drawRoundRect(-half, -t, half, t, 3f, 3f, rulerBorder)
        // Marcas cada milímetro en el borde superior; números cada centímetro.
        rulerTick.strokeWidth = 0.6f
        rulerText.textSize = 7f
        val mm = 72f / 25.4f
        var i = 0
        var x = -half + 6f
        while (x <= half - 6f) {
            val h = when { i % 10 == 0 -> 9f; i % 5 == 0 -> 6f; else -> 3.5f }
            canvas.drawLine(x, -t, x, -t + h, rulerTick)
            if (i % 10 == 0 && i > 0) canvas.drawText("${i / 10}", x, -t + 17f, rulerText)
            i++
            x += mm
        }
        rulerAngleText.textSize = 11f
        canvas.drawText("${rulerDegrees()}°", 0f, t - 7f, rulerAngleText)
        canvas.restore()
    }

    /** ¿Algún dedo cae sobre la regla (con un margen para tomarla fácil)? */
    private fun fingersOnRuler(ev: MotionEvent, a: Int, b: Int): Boolean =
        pointOnRuler(ev.getX(a), ev.getY(a), RULER_GRAB_DP) || pointOnRuler(ev.getX(b), ev.getY(b), RULER_GRAB_DP)

    private fun pointOnRuler(vx: Float, vy: Float, marginDp: Float): Boolean {
        toPage(vx, vy)
        val dx = mapBuf[0] - rulerCx
        val dy = mapBuf[1] - rulerCy
        val r = Math.toRadians(rulerAngle.toDouble())
        val lx = (dx * kotlin.math.cos(r) + dy * kotlin.math.sin(r)).toFloat()
        val ly = (-dx * kotlin.math.sin(r) + dy * kotlin.math.cos(r)).toFloat()
        val m = marginDp * density / viewport.scale
        return abs(lx) <= rulerLength / 2f + m && abs(ly) <= RULER_THICKNESS / 2f + m
    }

    private fun beginRulerDrag(ev: MotionEvent, a: Int, b: Int) {
        mode = Mode.RULER
        pinchId1 = ev.getPointerId(a)
        pinchId2 = ev.getPointerId(b)
        rulerPrevCx = (ev.getX(a) + ev.getX(b)) / 2f
        rulerPrevCy = (ev.getY(a) + ev.getY(b)) / 2f
        rulerPrevAngle = Math.toDegrees(atan2((ev.getY(b) - ev.getY(a)).toDouble(), (ev.getX(b) - ev.getX(a)).toDouble())).toFloat()
    }

    private fun updateRulerDrag(ev: MotionEvent) {
        val a = ev.findPointerIndex(pinchId1)
        val b = ev.findPointerIndex(pinchId2)
        if (a < 0 || b < 0) { endRulerDrag(); return }
        val cx = (ev.getX(a) + ev.getX(b)) / 2f
        val cy = (ev.getY(a) + ev.getY(b)) / 2f
        val ang = Math.toDegrees(atan2((ev.getY(b) - ev.getY(a)).toDouble(), (ev.getX(b) - ev.getX(a)).toDouble())).toFloat()
        var dAng = ang - rulerPrevAngle
        if (dAng > 180f) dAng -= 360f
        if (dAng < -180f) dAng += 360f
        val s = viewport.scale
        rulerCx += (cx - rulerPrevCx) / s
        rulerCy += (cy - rulerPrevCy) / s
        rulerAngle += dAng
        rulerPrevCx = cx; rulerPrevCy = cy; rulerPrevAngle = ang
        invalidate()
    }

    private fun endRulerDrag() {
        // Se "imanta" a múltiplos de 15° si quedó muy cerca.
        val nearest = (rulerAngle / 15f).roundToInt() * 15f
        if (abs(rulerAngle - nearest) < 1.5f) rulerAngle = nearest
        mode = Mode.NONE
        pinchId1 = NO_POINTER
        pinchId2 = NO_POINTER
        invalidate()
    }

    /** Si el punto (pantalla) está cerca de un borde largo de la regla, cuál (0 o 1); si no, -1. */
    private fun rulerEdgeNear(vx: Float, vy: Float): Int {
        if (!rulerVisible) return -1
        toPage(vx, vy)
        val dx = mapBuf[0] - rulerCx
        val dy = mapBuf[1] - rulerCy
        val r = Math.toRadians(rulerAngle.toDouble())
        val lx = (dx * kotlin.math.cos(r) + dy * kotlin.math.sin(r)).toFloat()
        val ly = (-dx * kotlin.math.sin(r) + dy * kotlin.math.cos(r)).toFloat()
        if (abs(lx) > rulerLength / 2f) return -1
        val reach = RULER_SNAP_DP * density / viewport.scale
        val t = RULER_THICKNESS / 2f
        return when {
            abs(ly + t) < reach -> 0
            abs(ly - t) < reach -> 1
            else -> -1
        }
    }

    /** Proyecta [mapBuf] (punto de página) sobre el borde [edge] de la regla. */
    private fun projectOnRuler(edge: Int) {
        val r = Math.toRadians(rulerAngle.toDouble())
        val ux = kotlin.math.cos(r).toFloat()
        val uy = kotlin.math.sin(r).toFloat()
        val off = if (edge == 0) -RULER_THICKNESS / 2f else RULER_THICKNESS / 2f
        // Un punto del borde: centro + off · normal (la normal de (ux, uy) es (-uy, ux)).
        val ax = rulerCx - uy * off
        val ay = rulerCy + ux * off
        val d = (mapBuf[0] - ax) * ux + (mapBuf[1] - ay) * uy
        mapBuf[0] = ax + d * ux
        mapBuf[1] = ay + d * uy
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
        // Espera un instante: si en ese tiempo aparece el lápiz, eran la palma y no un pellizco.
        if (ev.eventTime - pinchDownTime < PINCH_DELAY_MS) return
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
        /** Fundido al cambiar de página, y espera máxima a que la página nueva esté lista. */
        const val TRANSITION_FADE_MS = 160L
        const val TRANSITION_TIMEOUT_MS = 1600L
        /** Duración de la vuelta de hoja al soltar el dedo y al usar las flechas. */
        const val TURN_FINISH_MS = 300L
        const val TURN_ARROW_MS = 420L
        /** Diámetro de toque (mm) desde el que se considera palma. */
        const val PALM_MAJOR_MM = 20f
        /** Espera antes de empezar el zoom con dos dedos (por si eran la palma y llega el lápiz). */
        const val PINCH_DELAY_MS = 90L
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
        /** Radio de las esquinas de la hoja (dp de pantalla). */
        const val PAGE_CORNER_DP = 4f
        /** El fondo de vidrio se rehace tras este tiempo sin cambios (ms). */
        const val GLASS_IDLE_MS = 180L
        /** Audio: se resaltan los trazos hechos en esta ventana antes del momento que suena (ms). */
        const val AUDIO_WINDOW_MS = 1500L
        /** Lupa: ancho del recuadro (pt), margen, zona de avance (fracción) y salto de línea (fracción del alto). */
        const val MAG_DEFAULT_W = 170f
        const val MAG_MIN_W = 70f
        const val MAG_MAX_W = 360f
        const val MAG_MARGIN = 36f
        const val MAG_ADVANCE_ZONE = 0.8f
        const val MAG_LINE_STEP = 0.8f
        /** Toque de un dedo: más corto que esto (ms). */
        const val FINGER_TAP_MS = 350L
        /** El láser se desvanece en este tiempo (ms). */
        const val LASER_FADE_MS = 1500L
        /** Regla: grosor (pt), margen para tomarla con los dedos (dp) y distancia de ajuste del trazo (dp). */
        const val RULER_THICKNESS = 54f
        const val RULER_GRAB_DP = 16f
        const val RULER_SNAP_DP = 14f
    }
}
