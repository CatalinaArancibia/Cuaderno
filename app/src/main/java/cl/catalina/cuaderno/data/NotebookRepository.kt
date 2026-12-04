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
    private val audioDir = java.io.File(context.filesDir, "audio")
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

    /** Crea una carpeta; con [parentId] es una subcarpeta (Fase 16). */
    suspend fun createCategory(name: String, parentId: Long? = null) {
        lib.insertCategory(CategoryEntity(name = name.trim(), position = lib.maxChildPosition(parentId) + 1, parentId = parentId))
    }

    suspend fun renameCategory(id: Long, name: String) = lib.renameCategory(id, name.trim())

    suspend fun setCategoryCollapsed(id: Long, collapsed: Boolean) = lib.setCollapsed(id, collapsed)

    /** Mueve la carpeta [delta] lugares (-1 = subir, +1 = bajar) entre sus hermanas. */
    suspend fun moveCategory(id: Long, delta: Int) = db.withTransaction {
        val all = lib.categories()
        val parent = all.firstOrNull { it.id == id }?.parentId
        val list = all.filter { it.parentId == parent }.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return@withTransaction
        val tmp = list[i]; list[i] = list[j]; list[j] = tmp
        lib.updateCategories(list.mapIndexed { pos, c -> c.copy(position = pos) })
    }

    /** Sus subcarpetas y cuadernos pasan a la carpeta de arriba (o quedan "sin categoría"). */
    suspend fun deleteCategory(id: Long) = db.withTransaction {
        val parent = lib.category(id)?.parentId
        lib.reparentChildren(id, parent)
        lib.moveNotebooksOf(id, parent)
        lib.deleteCategory(id)
    }

    // ------------------------------------------------------------------ esquema del cuaderno (Fase 16)

    private val extras get() = db.extrasDao()

    fun outlineFlow(notebookId: Long) = extras.outlineFlow(notebookId)

    suspend fun addOutline(notebookId: Long, pageId: Long, title: String, level: Int) {
        extras.insertOutline(
            cl.catalina.cuaderno.data.db.OutlineEntity(
                notebookId = notebookId, pageId = pageId, title = title.trim(), level = level.coerceIn(1, 3),
                position = extras.maxOutlinePosition(notebookId) + 1,
            ),
        )
    }

    suspend fun updateOutline(item: cl.catalina.cuaderno.data.db.OutlineEntity) = extras.updateOutline(item)

    suspend fun deleteOutline(id: Long) = extras.deleteOutline(id)

    // ------------------------------------------------------------------ grabaciones (Fase 19)

    fun recordingsFlow(notebookId: Long) = extras.recordingsFlow(notebookId)

    suspend fun addRecording(notebookId: Long, file: String, startedAt: Long, durationMs: Long) =
        extras.insertRecording(cl.catalina.cuaderno.data.db.RecordingEntity(notebookId = notebookId, file = file, startedAt = startedAt, durationMs = durationMs))

    suspend fun deleteRecording(id: Long) = withContext(Dispatchers.IO) {
        val r = extras.recording(id) ?: return@withContext
        extras.deleteRecording(id)
        java.io.File(audioDir, r.file).delete()
    }

    /** Borra audios sin grabación en la base de datos (p. ej., de cuadernos eliminados), con más de 1 h. */
    suspend fun cleanUnusedAudio() = withContext(Dispatchers.IO) {
        val used = extras.recordingFiles().toHashSet()
        val limit = System.currentTimeMillis() - 60 * 60 * 1000L
        audioDir.listFiles()?.forEach { f ->
            if (f.name !in used && f.lastModified() < limit) f.delete()
        }
    }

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

    /**
     * Crea una agenda completa: el cuaderno y todas sus páginas con fecha (ver [AgendaGenerator]),
     * con un marcador por mes. Todo en una transacción: o se crea entera o no se crea.
     */
    suspend fun createAgenda(name: String, categoryId: Long?, cover: Cover, paperColor: String, options: AgendaOptions): Long = db.withTransaction {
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
                // Las páginas nuevas que se agreguen a mano serán diarias sin fecha.
                paperType = cl.catalina.cuaderno.ink.PaperType.DAILY.name,
                paperColor = paperColor,
                createdAt = now,
                updatedAt = now,
            ),
        )
        pageDao.insertAll(AgendaGenerator.pages(id, options, now))
        id
    }

    suspend fun renameNotebook(id: Long, name: String) {
        val nb = lib.notebook(id) ?: return
        lib.updateNotebook(nb.copy(name = name.trim(), updatedAt = System.currentTimeMillis()))
    }

    suspend fun setCover(id: Long, cover: Cover) {
        val nb = lib.notebook(id) ?: return
        lib.updateNotebook(
            nb.copy(
                coverKind = if (cover.isImage) "IMAGE" else "COLOR",
                coverColor = cover.color,
                coverPattern = cover.pattern.name,
                coverImage = cover.imageFile,
            ),
        )
        if (nb.coverImage != cover.imageFile) releaseCover(nb.coverImage)
    }

    /**
     * Se deja de usar una portada: las imágenes propias quedan en la galería ("Mis imágenes");
     * solo se borran las automáticas de PDF que ya no usa ningún cuaderno.
     */
    private suspend fun releaseCover(name: String?) {
        if (name != null && files.isAutoCover(name) && lib.notebooksUsingCover(name) == 0) files.deleteCover(name)
    }

    suspend fun savedCovers(): List<String> = withContext(Dispatchers.IO) { files.savedCovers() }

    /** Quita una imagen de la galería. Devuelve false (y no la borra) si algún cuaderno la usa. */
    suspend fun forgetCover(name: String): Boolean {
        if (lib.notebooksUsingCover(name) > 0) return false
        files.deleteCover(name)
        return true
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
        val coverCopy = nb.coverImage // la copia comparte la imagen (las portadas ya no se borran al cambiarlas)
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
            val pageMap = HashMap<Long, Long>()
            for (page in pageDao.pages(id)) {
                val newPageId = pageDao.insert(page.copy(id = 0, notebookId = newId, updatedAt = now))
                pageMap[page.id] = newPageId
                copyElements(page.id, newPageId)
            }
            // El esquema también se copia, apuntando a las páginas nuevas.
            for (o in db.extrasDao().outline(id)) {
                val target = pageMap[o.pageId] ?: continue
                db.extrasDao().insertOutline(o.copy(id = 0, notebookId = newId, pageId = target))
            }
            newId
        }
    }

    suspend fun deleteNotebook(id: Long) {
        flush()
        val nb = lib.notebook(id) ?: return
        lib.deleteNotebook(id) // páginas y elementos se borran en cascada
        releaseCover(nb.coverImage)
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

    suspend fun setPageDirection(notebookId: Long, vertical: Boolean) =
        lib.setPageDirection(notebookId, if (vertical) "VERTICAL" else "HORIZONTAL")

    fun setLastPage(notebookId: Long, index: Int) = enqueue { lib.setLastPage(notebookId, index) }

    // ------------------------------------------------------------------ páginas

    fun pagesFlow(notebookId: Long): Flow<List<PageEntity>> = pageDao.pagesFlow(notebookId)

    suspend fun pages(notebookId: Long): List<PageEntity> = pageDao.pages(notebookId)

    suspend fun notebook(id: Long): NotebookEntity? = lib.notebook(id)

    suspend fun page(id: Long): PageEntity? = pageDao.page(id)

    /**
     * Copia el contenido del registro WAL al archivo principal de la base de datos, para poder
     * copiarlo entero en un respaldo. Antes espera a que se escriba todo lo pendiente.
     */
    suspend fun checkpointDatabase() = withContext(Dispatchers.IO) {
        flush()
        db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
    }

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

    /**
     * Mueve las páginas [ids] (en su orden actual) para que queden juntas a partir de la posición
     * [toIndex] de la lista final. Sirve para arrastrar una página y para "Mover a…" con varias.
     */
    suspend fun movePages(notebookId: Long, ids: List<Long>, toIndex: Int) {
        flush()
        db.withTransaction {
            val all = pageDao.pages(notebookId)
            val moving = all.filter { it.id in ids }
            if (moving.isEmpty()) return@withTransaction
            val rest = all.filterNot { it.id in ids }.toMutableList()
            rest.addAll(toIndex.coerceIn(0, rest.size), moving)
            renumber(all, rest)
        }
    }

    /** Elimina varias páginas (un cuaderno conserva al menos una). */
    suspend fun deletePages(notebookId: Long, ids: Collection<Long>) {
        flush()
        db.withTransaction {
            val all = pageDao.pages(notebookId)
            val keep = all.filterNot { it.id in ids }
            if (keep.isEmpty()) return@withTransaction
            for (p in all) if (p.id in ids) pageDao.delete(p.id)
            renumber(all, keep)
        }
    }

    /** Duplica varias páginas: cada copia queda justo después de su original. */
    suspend fun duplicatePages(notebookId: Long, ids: Collection<Long>) {
        flush()
        db.withTransaction {
            val all = pageDao.pages(notebookId)
            val now = System.currentTimeMillis()
            val result = ArrayList<PageEntity>()
            for (p in all) {
                result += p
                if (p.id in ids) {
                    val newId = pageDao.insert(p.copy(id = 0, position = all.size + result.size, updatedAt = now))
                    copyElements(p.id, newId)
                    result += p.copy(id = newId, position = -1)
                }
            }
            renumber(emptyList(), result)
        }
    }

    /** Escribe las posiciones 0, 1, 2... según el orden de [ordered] (solo las que cambiaron). */
    private suspend fun renumber(before: List<PageEntity>, ordered: List<PageEntity>) {
        val oldPos = before.associate { it.id to it.position }
        ordered.forEachIndexed { i, p -> if ((oldPos[p.id] ?: p.position) != i) pageDao.setPosition(p.id, i) }
    }

    /** Marcador de una página (nombre y color); null = quitarlo. */
    suspend fun setBookmark(pageId: Long, name: String?, color: Int?) =
        pageDao.setBookmark(pageId, name?.trim()?.takeIf { it.isNotEmpty() }, if (name.isNullOrBlank()) null else color)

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

    /** Borra de files/images/ las imágenes que ya no usa ningún elemento (al iniciar la app). */
    suspend fun cleanUnusedImages() = withContext(Dispatchers.IO) {
        flush()
        val used = elementDao.imageData().mapNotNullTo(HashSet()) { ElementCodec.imageFileOf(it) }
        files.deleteUnusedImages(used)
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
