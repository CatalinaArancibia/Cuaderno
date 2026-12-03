package cl.catalina.cuaderno.data

import android.graphics.RectF
import cl.catalina.cuaderno.search.SearchResult
import cl.catalina.cuaderno.search.SearchText
import android.content.Context
import android.net.Uri
import cl.catalina.cuaderno.pdf.PdfDocumentReader
import cl.catalina.cuaderno.pdf.PdfPageSize
import kotlinx.coroutines.withContext
import android.util.Log
import androidx.room.withTransaction
import cl.catalina.cuaderno.data.db.CategoryEntity
import cl.catalina.cuaderno.data.db.CuadernoDatabase
import cl.catalina.cuaderno.data.db.ElementEntity
import cl.catalina.cuaderno.data.db.NotebookEntity
import cl.catalina.cuaderno.data.db.PageEntity
import cl.catalina.cuaderno.ink.PaperColor
import cl.catalina.cuaderno.ink.PaperSpec
import cl.catalina.cuaderno.ink.PaperType
import cl.catalina.cuaderno.ink.model.PageElement
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Único punto de acceso a los datos: la UI y los ViewModels nunca hablan con Room directamente.
 *
 * Guardado automático: cada cambio de una página se convierte en una "diferencia"
 * (elementos nuevos/modificados y eliminados) que se encola y se escribe en segundo plano,
 * en orden, dentro de una transacción. La cola vive en el ámbito de la aplicación, no de una
 * pantalla, así que una escritura no se cancela aunque cierres el cuaderno.
 */
class NotebookRepository(
    context: Context,
    private val db: CuadernoDatabase,
    appScope: CoroutineScope,
) {
    private val lib = db.libraryDao()
    private val pageDao = db.pageDao()
    private val elementDao = db.elementDao()
    val files = FileStore(context)
    private val prefs = context.getSharedPreferences("repositorio", Context.MODE_PRIVATE)

    private val writes = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        appScope.launch(Dispatchers.IO) {
            elementDao.maxId()?.let(Ids::ensureAbove)
            for (write in writes) {
                try {
                    write()
                } catch (e: Exception) {
                    Log.e(TAG, "Error al guardar", e)
                }
            }
        }
    }

    private fun enqueue(write: suspend () -> Unit) {
        writes.trySend(write)
    }

    /** Espera a que se escriba todo lo pendiente. */
    suspend fun flush() {
        val done = CompletableDeferred<Unit>()
        writes.send { done.complete(Unit) }
        done.await()
    }

    // ------------------------------------------------------------------ biblioteca

    val categories: Flow<List<CategoryEntity>> = lib.categoriesFlow()
    val notebooks: Flow<List<NotebookEntity>> = lib.notebooksFlow()

    fun notebookFlow(id: Long): Flow<NotebookEntity?> = lib.notebookFlow(id)

    /** La primera vez que se abre la app crea la categoría "Personal". */
    suspend fun seedIfNeeded() {
        if (prefs.getBoolean("seeded", false)) return
        if (lib.categories().isEmpty() && lib.notebookCount() == 0) {
            lib.insertCategory(CategoryEntity(name = "Personal", position = 0))
        }
        prefs.edit().putBoolean("seeded", true).apply()
    }

    suspend fun createCategory(name: String) {
        lib.insertCategory(CategoryEntity(name = name.trim(), position = lib.maxCategoryPosition() + 1))
    }

    suspend fun renameCategory(id: Long, name: String) = lib.renameCategory(id, name.trim())

    suspend fun setCategoryCollapsed(id: Long, collapsed: Boolean) = lib.setCollapsed(id, collapsed)

    /** Mueve la categoría [delta] lugares (-1 = subir, +1 = bajar). */
    suspend fun moveCategory(id: Long, delta: Int) = db.withTransaction {
        val list = lib.categories().toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return@withTransaction
        val tmp = list[i]; list[i] = list[j]; list[j] = tmp
        lib.updateCategories(list.mapIndexed { pos, c -> c.copy(position = pos) })
    }

    /** Sus cuadernos quedan "sin categoría" (la clave foránea los pone en null). */
    suspend fun deleteCategory(id: Long) = lib.deleteCategory(id)

    suspend fun createNotebook(name: String, categoryId: Long?, cover: Cover, paper: PaperSpec): Long = db.withTransaction {
        val now = System.currentTimeMillis()
        val id = lib.insertNotebook(
            NotebookEntity(
                name = name.trim(),
                categoryId = categoryId,
                position = lib.maxNotebookPosition(categoryId) + 1,
                coverKind = if (cover.isImage) "IMAGE" else "COLOR",
                coverColor = cover.color,
                coverPattern = cover.pattern.name,
                coverImage = cover.imageFile,
                paperType = paper.type.name,
                paperColor = paper.color.name,
                createdAt = now,
                updatedAt = now,
            ),
        )
        pageDao.insert(PageEntity(notebookId = id, position = 0, updatedAt = now))
        id
    }

    suspend fun renameNotebook(id: Long, name: String) {
        val nb = lib.notebook(id) ?: return
        lib.updateNotebook(nb.copy(name = name.trim(), updatedAt = System.currentTimeMillis()))
    }

    suspend fun setCover(id: Long, cover: Cover) {
        val nb = lib.notebook(id) ?: return
        if (nb.coverImage != null && nb.coverImage != cover.imageFile) files.deleteCover(nb.coverImage)
        lib.updateNotebook(
            nb.copy(
                coverKind = if (cover.isImage) "IMAGE" else "COLOR",
                coverColor = cover.color,
                coverPattern = cover.pattern.name,
                coverImage = cover.imageFile,
            ),
        )
    }

    suspend fun moveNotebook(id: Long, categoryId: Long?) {
        val nb = lib.notebook(id) ?: return
        if (nb.categoryId == categoryId) return
        lib.updateNotebook(nb.copy(categoryId = categoryId, position = lib.maxNotebookPosition(categoryId) + 1))
    }

    /** Copia completa: cuaderno, portada, páginas y elementos (con ids nuevos). */
    suspend fun duplicateNotebook(id: Long): Long? {
        flush()
        val nb = lib.notebook(id) ?: return null
        val coverCopy = nb.coverImage?.let { files.copyCover(it) }
        return db.withTransaction {
            val now = System.currentTimeMillis()
            val newId = lib.insertNotebook(
                nb.copy(
                    id = 0,
                    name = "${nb.name} (copia)",
                    position = lib.maxNotebookPosition(nb.categoryId) + 1,
                    coverImage = coverCopy,
                    coverKind = if (coverCopy != null) "IMAGE" else "COLOR",
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            for (page in pageDao.pages(id)) {
                val newPageId = pageDao.insert(page.copy(id = 0, notebookId = newId, updatedAt = now))
                copyElements(page.id, newPageId)
            }
            newId
        }
    }

    suspend fun deleteNotebook(id: Long) {
        flush()
        val nb = lib.notebook(id) ?: return
        lib.deleteNotebook(id) // páginas y elementos se borran en cascada
        files.deleteCover(nb.coverImage)
        // El PDF se borra solo si ninguna copia del cuaderno lo sigue usando.
        nb.sourcePdf?.let { if (lib.notebooksUsingPdf(it) == 0) files.deletePdf(it) }
    }

    /**
     * Crea un cuaderno a partir de un PDF: copia el archivo a files/pdfs/, crea una página por cada
     * página del PDF (con su tamaño) y usa la primera como portada. Devuelve el id del cuaderno.
     * Lanza [PdfImportException] con un mensaje para mostrar si el PDF no se puede usar.
     */
    suspend fun importPdf(uri: Uri, categoryId: Long?): Long = withContext(Dispatchers.IO) {
        val pdfName = try {
            files.importPdf(uri)
        } catch (e: Exception) {
            throw PdfImportException("No se pudo copiar el archivo.", e)
        }
        var coverName: String? = null
        try {
            val sizes: List<PdfPageSize>
            PdfDocumentReader(files.pdfFile(pdfName)).use { doc ->
                if (doc.pageCount == 0) throw PdfImportException("El PDF no tiene páginas.")
                sizes = doc.pageSizes()
                coverName = runCatching {
                    val bmp = doc.renderThumbnail(0, COVER_WIDTH_PX)
                    files.saveCoverBitmap(bmp).also { bmp.recycle() }
                }.getOrNull()
            }
            val name = files.displayName(uri) ?: "PDF importado"
            db.withTransaction {
                val now = System.currentTimeMillis()
                val id = lib.insertNotebook(
                    NotebookEntity(
                        name = name,
                        categoryId = categoryId,
                        position = lib.maxNotebookPosition(categoryId) + 1,
                        coverKind = if (coverName != null) "IMAGE" else "COLOR",
                        coverColor = Cover.default.color,
                        coverPattern = Cover.default.pattern.name,
                        coverImage = coverName,
                        paperType = PaperType.BLANK.name,
                        paperColor = PaperColor.WHITE.name,
                        sourcePdf = pdfName,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
                val pages = sizes.mapIndexed { i, s ->
                    PageEntity(
                        notebookId = id, position = i, pdfPageIndex = i,
                        width = s.width, height = s.height, updatedAt = now,
                    )
                }
                pages.chunked(CHUNK).forEach { pageDao.insertAll(it) }
                id
            }
        } catch (e: Exception) {
            files.deletePdf(pdfName)
            files.deleteCover(coverName)
            when (e) {
                is PdfImportException -> throw e
                is SecurityException -> throw PdfImportException("El PDF está protegido con contraseña.", e)
                else -> throw PdfImportException("El archivo no es un PDF válido o está dañado.", e)
            }
        }
    }

    /** Cambia la hoja de una sola página. */
    suspend fun setPagePaper(pageId: Long, paper: PaperSpec) =
        pageDao.setPaper(pageId, paper.type.name, paper.color.name)

    /** Cambia la hoja por defecto del cuaderno y la aplica a todas sus páginas. */
    suspend fun setNotebookPaper(notebookId: Long, paper: PaperSpec) = db.withTransaction {
        lib.setPaper(notebookId, paper.type.name, paper.color.name)
        pageDao.clearPaperOverrides(notebookId)
    }

    fun setLastPage(notebookId: Long, index: Int) = enqueue { lib.setLastPage(notebookId, index) }

    // ------------------------------------------------------------------ páginas

    fun pagesFlow(notebookId: Long): Flow<List<PageEntity>> = pageDao.pagesFlow(notebookId)

    /** Inserta una página en blanco en [position]. Devuelve su id. */
    suspend fun addPage(notebookId: Long, position: Int): Long {
        flush()
        return db.withTransaction {
            pageDao.shiftForward(notebookId, position)
            pageDao.insert(PageEntity(notebookId = notebookId, position = position, updatedAt = System.currentTimeMillis()))
        }
    }

    /** Duplica la página justo después de sí misma. Devuelve el id de la copia. */
    suspend fun duplicatePage(pageId: Long): Long? {
        flush()
        val page = pageDao.page(pageId) ?: return null
        return db.withTransaction {
            pageDao.shiftForward(page.notebookId, page.position + 1)
            val newId = pageDao.insert(page.copy(id = 0, position = page.position + 1, updatedAt = System.currentTimeMillis()))
            copyElements(pageId, newId)
            newId
        }
    }

    suspend fun deletePage(pageId: Long) {
        flush()
        val page = pageDao.page(pageId) ?: return
        db.withTransaction {
            pageDao.delete(pageId)
            pageDao.shiftBack(page.notebookId, page.position)
        }
    }

    private suspend fun copyElements(fromPage: Long, toPage: Long) {
        val copies = elementDao.forPage(fromPage).map { ElementEntity(Ids.next(), toPage, it.type, it.data) }
        copies.chunked(CHUNK).forEach { elementDao.upsert(it) }
    }

    // ------------------------------------------------------------------ elementos

    suspend fun loadElements(pageId: Long): List<PageElement> {
        flush() // por si quedan escrituras de esta página en la cola
        return elementDao.forPage(pageId).mapNotNull { e ->
            runCatching { ElementCodec.decode(e.id, e.type, e.data) }
                .onFailure { Log.e(TAG, "Elemento ${e.id} ilegible", it) }
                .getOrNull()
        }
    }

    /**
     * Guarda el paso de [old] a [new] en la página: inserta/actualiza lo nuevo o modificado
     * (distinto objeto con el mismo id) y borra lo que ya no está.
     */
    fun savePageDiff(pageId: Long, old: List<PageElement>, new: List<PageElement>) {
        val oldById = HashMap<Long, PageElement>(old.size * 2)
        for (s in old) oldById[s.id] = s
        val upserts = new.filter { oldById[it.id] !== it }
        val newIds = HashSet<Long>(new.size * 2)
        for (s in new) newIds += s.id
        val deletes = old.filter { it.id !in newIds }.map { it.id }
        if (upserts.isEmpty() && deletes.isEmpty()) return
        enqueue {
            val entities = upserts.map { ElementEntity(it.id, pageId, ElementCodec.typeOf(it), ElementCodec.encode(it)) }
            db.withTransaction {
                deletes.chunked(CHUNK).forEach { elementDao.delete(it) }
                entities.chunked(CHUNK).forEach { elementDao.upsert(it) }
                val now = System.currentTimeMillis()
                lib.touchNotebookOfPage(pageId, now)
                pageDao.touch(pageId, now)
            }
        }
    }

    // ------------------------------------------------------------------ búsqueda (Fase 8)

    private val searchDao get() = db.searchDao()

    /** Páginas que todavía faltan por indexar. */
    val pendingIndexCount: Flow<Int> get() = searchDao.pendingCount()

    /** Búsqueda global en la escritura reconocida y los bloques de texto de todos los cuadernos. */
    suspend fun search(query: String): List<SearchResult> {
        val match = SearchText.ftsQuery(query) ?: return emptyList()
        val terms = SearchText.terms(query)
        return searchDao.search(match).map { hit ->
            val regions = SearchText.decodeRegions(hit.regions)
            val snippet = regions.firstOrNull { SearchText.regionMatches(it, terms) }?.text
                ?: hit.text.lineSequence().firstOrNull().orEmpty()
            SearchResult(hit.pageId, hit.notebookId, hit.notebookName, hit.pageNumber, snippet)
        }
    }

    /** Rectángulos (en la página) de los renglones que coinciden con la búsqueda, para resaltarlos. */
    suspend fun highlightRects(pageId: Long, query: String): List<RectF> {
        val terms = SearchText.terms(query)
        if (terms.isEmpty()) return emptyList()
        val index = searchDao.index(pageId) ?: return emptyList()
        return SearchText.decodeRegions(index.regions)
            .filter { SearchText.regionMatches(it, terms) }
            .map { RectF(it.left, it.top, it.right, it.bottom) }
    }

    private companion object {
        const val TAG = "NotebookRepository"
        /** Ancho (px) de la portada generada con la primera página de un PDF. */
        const val COVER_WIDTH_PX = 600
        /** SQLite limita los parámetros por consulta; se escribe en tandas. */
        const val CHUNK = 400
    }
}

/** Error al importar un PDF, con un mensaje listo para mostrar. */
class PdfImportException(message: String, cause: Throwable? = null) : Exception(message, cause)
