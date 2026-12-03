package cl.catalina.cuaderno.search

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cl.catalina.cuaderno.CuadernoApplication
import cl.catalina.cuaderno.data.db.PageIndexEntity
import cl.catalina.cuaderno.data.db.PageTextFts
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.TextElement
import cl.catalina.cuaderno.pdf.PdfDocumentReader
import cl.catalina.cuaderno.recognition.TextConversion
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Trabajo en segundo plano (WorkManager) que mantiene al día el índice de búsqueda: reconoce con
 * ML Kit la escritura de cada página nueva o modificada y guarda su texto en la tabla FTS.
 *
 * WorkManager lo ejecuta aunque se cierre la app y lo reintenta si el sistema lo interrumpe.
 * Todo ocurre en el dispositivo: no se usa internet.
 */
class IndexWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as CuadernoApplication
        val modelReady = runCatching { app.recognizer.isModelDownloaded() }.getOrDefault(false)

        app.database.searchDao().deleteOrphanFts()
        // PDFs abiertos durante este trabajo (las páginas de un mismo PDF suelen venir seguidas).
        val pdfs = HashMap<String, PdfDocumentReader?>()
        try {
            return indexPending(app, modelReady, pdfs)
        } finally {
            pdfs.values.forEach { it?.close() }
        }
    }

    private suspend fun indexPending(
        app: CuadernoApplication,
        modelReady: Boolean,
        pdfs: HashMap<String, PdfDocumentReader?>,
    ): Result {
        val db = app.database
        val dao = db.searchDao()
        val pageDao = db.pageDao()
        val repo = app.repository
        val recognizer = app.recognizer
        // Repite mientras queden páginas pendientes (también las que se editen durante el trabajo).
        while (!isStopped) {
            val batch = dao.pagesToIndex(modelReady, BATCH)
            if (batch.isEmpty()) break
            for (pageId in batch) {
                if (isStopped) return Result.retry()
                // La versión se lee ANTES de cargar: si la página cambia mientras tanto, queda pendiente.
                val version = dao.pageUpdatedAt(pageId) ?: continue
                val elements = repo.loadElements(pageId)
                val regions = ArrayList<IndexRegion>()

                val ink = elements.filterIsInstance<Stroke>().filter(TextConversion::convertible)
                if (modelReady && ink.isNotEmpty()) {
                    var previous = ""
                    for (line in TextConversion.lines(ink)) {
                        val text = try {
                            recognizer.recognize(line.strokes, previous).firstOrNull().orEmpty()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "No se pudo reconocer un renglón de la página $pageId", e)
                            ""
                        }
                        if (text.isNotBlank()) {
                            val b = line.box
                            regions += IndexRegion(text, b.left, b.top, b.right, b.bottom)
                        }
                        previous = text
                    }
                }
                for (t in elements.filterIsInstance<TextElement>()) {
                    val b = t.bounds
                    regions += IndexRegion(t.text, b.left, b.top, b.right, b.bottom)
                }
                // Texto de la página del PDF de fondo (Android 15+; ver PdfDocumentReader.textLines).
                pageDao.pdfOfPage(pageId)?.let { pdf ->
                    val reader = pdfs.getOrPut(pdf.pdfFile) {
                        runCatching { PdfDocumentReader(repo.files.pdfFile(pdf.pdfFile)) }
                            .onFailure { Log.w(TAG, "No se pudo abrir ${pdf.pdfFile}", it) }
                            .getOrNull()
                    }
                    val lines = reader?.let { r ->
                        runCatching { r.textLines(pdf.pdfPageIndex) }
                            .onFailure { Log.w(TAG, "Sin texto en la página ${pdf.pdfPageIndex} de ${pdf.pdfFile}", it) }
                            .getOrDefault(emptyList())
                    }.orEmpty()
                    for (l in lines) regions += IndexRegion(l.text, l.bounds.left, l.bounds.top, l.bounds.right, l.bounds.bottom)
                }

                val text = regions.joinToString("\n") { it.text }
                db.withTransaction {
                    dao.upsertIndex(
                        PageIndexEntity(
                            pageId = pageId,
                            indexedAt = version,
                            withHandwriting = modelReady,
                            hasInk = ink.isNotEmpty(),
                            text = text,
                            regions = SearchText.encodeRegions(regions),
                        ),
                    )
                    dao.deleteFts(pageId)
                    if (text.isNotBlank()) dao.insertFts(PageTextFts(pageId, SearchText.normalize(text)))
                }
            }
        }
        return Result.success()
    }

    companion object {
        private const val TAG = "IndexWorker"
        private const val NAME = "indice-busqueda"
        private const val BATCH = 20

        /**
         * Pide indexar lo pendiente en unos segundos. Si ya hay un trabajo esperando, se mantiene
         * (al correr, revisa todas las páginas pendientes, no solo una).
         */
        fun schedule(context: Context, delaySeconds: Long = 5) {
            val request = OneTimeWorkRequestBuilder<IndexWorker>()
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
