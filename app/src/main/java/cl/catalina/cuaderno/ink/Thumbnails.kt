package cl.catalina.cuaderno.ink

import android.graphics.Bitmap
import android.util.LruCache
import cl.catalina.cuaderno.data.NotebookRepository
import cl.catalina.cuaderno.data.db.NotebookEntity
import cl.catalina.cuaderno.data.db.PageEntity
import cl.catalina.cuaderno.pdf.PdfDocumentReader
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

/**
 * Miniaturas de páginas (vista de miniaturas, plantillas). Se dibujan en un hilo propio con
 * [PageRenderer] y quedan en una caché en memoria. La clave incluye la fecha de modificación de
 * la página: si la página cambia, la miniatura se vuelve a dibujar sola.
 */
object Thumbnails {

    private val dispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "miniaturas").apply { priority = Thread.NORM_PRIORITY - 1 }
    }.asCoroutineDispatcher()

    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    // PDF abierto (solo se usa desde el hilo "miniaturas").
    private var pdfFile: File? = null
    private var pdf: PdfDocumentReader? = null

    private fun key(page: PageEntity, nb: NotebookEntity, widthPx: Int) =
        "${page.id}@${page.updatedAt}/${page.paperType}/${page.paperColor}/${nb.paperType}/${nb.paperColor}/$widthPx"

    /** Miniatura ya lista (para mostrarla sin esperar), o null. */
    fun cached(page: PageEntity, nb: NotebookEntity, widthPx: Int): Bitmap? = cache.get(key(page, nb, widthPx))

    suspend fun load(repo: NotebookRepository, page: PageEntity, nb: NotebookEntity, widthPx: Int): Bitmap? {
        val k = key(page, nb, widthPx)
        cache.get(k)?.let { return it }
        return withContext(dispatcher) {
            cache.get(k)?.let { return@withContext it }
            runCatching {
                val elements = repo.loadElements(page.id)
                val background = page.pdfPageIndex?.let { index ->
                    nb.sourcePdf?.let { name -> pdfPage(repo.files.pdfFile(name), index, widthPx) }
                }
                val bmp = PageRenderer.renderBitmap(
                    page.width, page.height, widthPx, PageRenderer.paperOf(page, nb), background, elements,
                )
                background?.recycle()
                cache.put(k, bmp)
                bmp
            }.getOrNull()
        }
    }

    private fun pdfPage(file: File, index: Int, widthPx: Int): Bitmap? {
        if (pdfFile != file) {
            pdf?.close()
            pdf = runCatching { PdfDocumentReader(file) }.getOrNull()
            pdfFile = file
        }
        return pdf?.let { r -> runCatching { r.renderThumbnail(index, widthPx) }.getOrNull() }
    }

    /** Al cerrar el cuaderno: se suelta el PDF abierto. */
    suspend fun release() = withContext(dispatcher) {
        pdf?.close()
        pdf = null
        pdfFile = null
    }
}
