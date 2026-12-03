package cl.catalina.cuaderno.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import cl.catalina.cuaderno.data.NotebookRepository
import cl.catalina.cuaderno.data.db.NotebookEntity
import cl.catalina.cuaderno.data.db.PageEntity
import cl.catalina.cuaderno.ink.PageRenderer
import cl.catalina.cuaderno.pdf.PdfDocumentReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/**
 * Exporta páginas a PNG y cuadernos (o un rango de páginas) a PDF, en Descargas/Cuaderno.
 *
 * En el PDF la hoja, la tinta, las figuras y el texto quedan como VECTORES (nítidos con cualquier
 * zoom). La página de un PDF importado va de fondo como imagen de alta resolución: Android puede
 * leer un PDF solo como imagen (PdfRenderer), no copiar sus páginas originales.
 */
class Exporter(private val context: Context, private val repo: NotebookRepository) {

    /** Exporta una página a PNG (≈ 215 ppp en A4). Devuelve dónde quedó. */
    suspend fun pagePng(notebook: NotebookEntity, page: PageEntity, pageNumber: Int): String = withContext(Dispatchers.IO) {
        val widthPx = (page.width * PNG_SCALE).roundToInt()
        val elements = repo.loadElements(page.id)
        val background = pdfBackground(notebook, page, widthPx, null)
        val bmp = PageRenderer.renderBitmap(page.width, page.height, widthPx, PageRenderer.paperOf(page, notebook), background, elements)
        background?.recycle()
        try {
            DownloadsSaver.save(context, DownloadsSaver.stamped("${notebook.name} - p$pageNumber", "png"), "image/png") {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            bmp.recycle()
        }
    }

    /**
     * Exporta las páginas [from]..[to] (índices desde 0, ambos incluidos) a un PDF.
     * [onProgress] recibe (hechas, total) para mostrar una barra.
     */
    suspend fun notebookPdf(
        notebook: NotebookEntity,
        from: Int,
        to: Int,
        onProgress: (Int, Int) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val pages = repo.pages(notebook.id)
        val range = pages.subList(from.coerceIn(0, pages.size - 1), (to + 1).coerceIn(from + 1, pages.size))
        val doc = PdfDocument()
        var reader: PdfDocumentReader? = null
        try {
            range.forEachIndexed { i, page ->
                coroutineContext.ensureActive()
                onProgress(i, range.size)
                val info = PdfDocument.PageInfo.Builder(page.width.roundToInt(), page.height.roundToInt(), i + 1).create()
                val pdfPage = doc.startPage(info)
                val elements = repo.loadElements(page.id)
                if (reader == null && page.pdfPageIndex != null && notebook.sourcePdf != null) {
                    reader = runCatching { PdfDocumentReader(repo.files.pdfFile(notebook.sourcePdf)) }.getOrNull()
                }
                val background = pdfBackground(notebook, page, (page.width * PDF_BG_SCALE).roundToInt(), reader)
                // El lienzo de PdfDocument ya está en puntos (1/72"): las mismas unidades de la página.
                PageRenderer.draw(pdfPage.canvas, page.width, page.height, PageRenderer.paperOf(page, notebook), background, elements)
                doc.finishPage(pdfPage)
                background?.recycle()
            }
            onProgress(range.size, range.size)
            val suffix = if (range.size == pages.size) "" else " p${from + 1}-${from + range.size}"
            DownloadsSaver.save(context, DownloadsSaver.stamped(notebook.name + suffix, "pdf"), "application/pdf") { doc.writeTo(it) }
        } finally {
            doc.close()
            reader?.close()
        }
    }

    /** La página del PDF de fondo como imagen de [widthPx] de ancho, o null si es una hoja normal. */
    private fun pdfBackground(nb: NotebookEntity, page: PageEntity, widthPx: Int, open: PdfDocumentReader?): Bitmap? {
        val index = page.pdfPageIndex ?: return null
        val name = nb.sourcePdf ?: return null
        return runCatching {
            if (open != null) open.renderThumbnail(index, widthPx)
            else PdfDocumentReader(repo.files.pdfFile(name)).use { it.renderThumbnail(index, widthPx) }
        }.getOrNull()
    }

    private companion object {
        /** Píxeles por punto del PNG (3 ≈ 216 ppp). */
        const val PNG_SCALE = 3f
        /** Resolución del fondo de PDF dentro del PDF exportado (2,5 ≈ 180 ppp). */
        const val PDF_BG_SCALE = 2.5f
    }
}
