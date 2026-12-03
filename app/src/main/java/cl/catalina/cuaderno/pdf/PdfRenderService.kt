package cl.catalina.cuaderno.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import android.util.LruCache
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Una página de un PDF guardado en el almacenamiento interno, para usarla de fondo. */
data class PdfPageRef(val file: File, val pageIndex: Int)

/** Resultado de un renderizado: [bitmap] cubre [region] (coordenadas de página) a [scale] px por punto. */
class PdfBitmap(val ref: PdfPageRef, val bitmap: Bitmap, val region: RectF, val scale: Float)

/**
 * Renderiza páginas de PDF con [PdfRenderer] en un hilo propio, sin bloquear la pantalla.
 *
 * - PdfRenderer no se puede usar desde varios hilos ni abrir dos páginas a la vez: todo pasa por
 *   un único hilo ("pdf-render"), y el documento abierto se mantiene mientras se usa.
 * - Hay dos "ranuras" de pedido: [SLOT_FULL] (la página completa a la escala de "ajustar") y
 *   [SLOT_DETAIL] (solo la parte visible, en alta resolución al hacer zoom). Si llega un pedido
 *   nuevo para una ranura, el anterior que aún no empezó se descarta.
 * - Las páginas completas quedan en una caché LRU: al volver a una página se ve al instante, y se
 *   pre-renderiza la siguiente para pasar páginas sin esperar (sirve para PDFs de 100+ páginas).
 */
object PdfRenderService {

    const val SLOT_FULL = 0
    const val SLOT_DETAIL = 1

    private const val TAG = "PdfRenderService"

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "pdf-render").apply { priority = Thread.NORM_PRIORITY - 1 }
    }
    private val main = Handler(Looper.getMainLooper())
    private val slotGen = arrayOf(AtomicLong(), AtomicLong())

    /** Páginas completas ya renderizadas (hasta ~48 MB). Clave: archivo#página@escala. */
    private val fullCache = object : LruCache<String, PdfBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: PdfBitmap) = value.bitmap.byteCount
    }

    // Documento abierto (solo se toca desde el hilo "pdf-render").
    private var openFile: File? = null
    private var pfd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null

    private fun fullKey(ref: PdfPageRef, scale: Float) = "${ref.file.path}#${ref.pageIndex}@${(scale * 100).roundToInt()}"

    /** Página completa ya en caché (para mostrarla sin esperar), o null. Hilo principal. */
    fun cachedFull(ref: PdfPageRef, scale: Float): PdfBitmap? = fullCache.get(fullKey(ref, scale))

    /**
     * Pide la página completa a [scale] px por punto. [onReady] se llama en el hilo principal
     * (no se llama si el pedido fue reemplazado por otro más nuevo o si falla).
     */
    fun requestFull(ref: PdfPageRef, pageW: Float, pageH: Float, scale: Float, onReady: (PdfBitmap) -> Unit) {
        cachedFull(ref, scale)?.let { onReady(it); return }
        val gen = slotGen[SLOT_FULL].incrementAndGet()
        executor.execute {
            if (slotGen[SLOT_FULL].get() != gen) return@execute
            val result = renderFullNow(ref, pageW, pageH, scale) ?: return@execute
            main.post { if (slotGen[SLOT_FULL].get() == gen) onReady(result) }
        }
    }

    /** Renderiza por adelantado una página completa y la deja en caché (sin aviso). */
    fun prefetchFull(ref: PdfPageRef, pageW: Float, pageH: Float, scale: Float) {
        if (cachedFull(ref, scale) != null) return
        executor.execute { renderFullNow(ref, pageW, pageH, scale) }
    }

    /** Pide solo [region] (coordenadas de página) a [scale] px por punto: para el zoom. */
    fun requestDetail(ref: PdfPageRef, region: RectF, scale: Float, onReady: (PdfBitmap) -> Unit) {
        val gen = slotGen[SLOT_DETAIL].incrementAndGet()
        val r = RectF(region)
        executor.execute {
            if (slotGen[SLOT_DETAIL].get() != gen) return@execute
            val bmp = render(ref, r, scale) ?: return@execute
            val result = PdfBitmap(ref, bmp, r, scale)
            main.post { if (slotGen[SLOT_DETAIL].get() == gen) onReady(result) }
        }
    }

    /** Anula los pedidos de detalle pendientes (p. ej., al empezar otro zoom). */
    fun cancelDetail() {
        slotGen[SLOT_DETAIL].incrementAndGet()
    }

    private fun renderFullNow(ref: PdfPageRef, pageW: Float, pageH: Float, scale: Float): PdfBitmap? {
        val key = fullKey(ref, scale)
        fullCache.get(key)?.let { return it }
        val region = RectF(0f, 0f, pageW, pageH)
        val bmp = render(ref, region, scale) ?: return null
        return PdfBitmap(ref, bmp, region, scale).also { fullCache.put(key, it) }
    }

    /** Renderiza [region] de la página con fondo blanco. Solo en el hilo "pdf-render". */
    private fun render(ref: PdfPageRef, region: RectF, scale: Float): Bitmap? = try {
        val doc = open(ref.file)
        if (ref.pageIndex !in 0 until doc.pageCount) null
        else doc.openPage(ref.pageIndex).use { page ->
            val w = ceil(region.width() * scale).toInt().coerceIn(1, MAX_SIDE)
            val h = ceil(region.height() * scale).toInt().coerceIn(1, MAX_SIDE)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE) // PdfRenderer no pinta el fondo de la página
            // Puntos de la página (lo que mide page.width/height) → píxeles del bitmap.
            val m = Matrix().apply {
                setTranslate(-region.left, -region.top)
                postScale(w / region.width(), h / region.height())
            }
            page.render(bmp, null, m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bmp
        }
    } catch (e: Exception) {
        Log.w(TAG, "No se pudo renderizar ${ref.file.name} página ${ref.pageIndex}", e)
        closeDoc()
        null
    } catch (e: OutOfMemoryError) {
        Log.w(TAG, "Sin memoria para renderizar la página", e)
        fullCache.evictAll()
        null
    }

    private fun open(file: File): PdfRenderer {
        renderer?.let { if (openFile == file) return it }
        closeDoc()
        val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val r = try { PdfRenderer(fd) } catch (e: Exception) { fd.close(); throw e }
        pfd = fd
        renderer = r
        openFile = file
        return r
    }

    private fun closeDoc() {
        runCatching { renderer?.close() }
        runCatching { pfd?.close() }
        renderer = null
        pfd = null
        openFile = null
    }

    /** Suelta el documento abierto y la caché (al cerrar un cuaderno con PDF). */
    fun release() {
        slotGen.forEach { it.incrementAndGet() }
        fullCache.evictAll()
        executor.execute { closeDoc() }
    }

    /** Límite de lado del bitmap (evita pedir memoria absurda con zoom extremo). */
    private const val MAX_SIDE = 4096
}
