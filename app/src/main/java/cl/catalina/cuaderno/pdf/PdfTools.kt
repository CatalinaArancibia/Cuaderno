package cl.catalina.cuaderno.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.File
import kotlin.math.roundToInt

/** Tamaño de una página del PDF en puntos (1/72"), las mismas unidades que usa el cuaderno. */
data class PdfPageSize(val width: Float, val height: Float)

/** Un renglón de texto de una página del PDF, con su rectángulo en coordenadas de página. */
class PdfTextLine(val text: String, val bounds: RectF)

/**
 * Acceso directo a un PDF para tareas puntuales en segundo plano (importar, indexar).
 * Abre su propio [PdfRenderer], independiente del de [PdfRenderService]. Hay que cerrarlo.
 * No es seguro entre hilos: úsalo desde una sola corrutina.
 */
class PdfDocumentReader(file: File) : Closeable {

    private val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer: PdfRenderer = try {
        PdfRenderer(pfd)
    } catch (e: Exception) {
        pfd.close()
        throw e
    }

    val pageCount: Int get() = renderer.pageCount

    /** Tamaño de cada página, en orden. */
    fun pageSizes(): List<PdfPageSize> = (0 until pageCount).map { i ->
        renderer.openPage(i).use { PdfPageSize(it.width.toFloat(), it.height.toFloat()) }
    }

    /** La página [index] completa, con fondo blanco, de [targetWidth] px de ancho (para la portada). */
    fun renderThumbnail(index: Int, targetWidth: Int): Bitmap = renderer.openPage(index).use { page ->
        val scale = targetWidth.toFloat() / page.width
        val bmp = Bitmap.createBitmap(targetWidth, (page.height * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        page.render(bmp, null, Matrix().apply { setScale(scale, scale) }, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        bmp
    }

    /**
     * Texto de la página [index] con su ubicación, para la búsqueda global.
     * PdfRenderer solo entrega el texto desde Android 15 (API 35); antes devuelve una lista vacía.
     * (Los PDF escaneados no tienen texto: eso llega con el OCR de la Fase 18.)
     */
    fun textLines(index: Int): List<PdfTextLine> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return emptyList()
        return renderer.openPage(index).use { page ->
            val out = ArrayList<PdfTextLine>()
            for (content in page.textContents) {
                val lines = content.text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
                val rects = content.bounds
                if (lines.isEmpty()) continue
                if (lines.size == rects.size) {
                    // Un rectángulo por renglón: se resalta solo el renglón encontrado.
                    for (k in lines.indices) out += PdfTextLine(lines[k], RectF(rects[k]))
                } else {
                    val box = RectF()
                    rects.forEachIndexed { k, r -> if (k == 0) box.set(r) else box.union(r) }
                    out += PdfTextLine(lines.joinToString(" "), box)
                }
            }
            out
        }
    }

    override fun close() {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}
