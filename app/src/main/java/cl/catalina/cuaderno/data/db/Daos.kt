package cl.catalina.cuaderno.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/*
 * DAOs ("Data Access Objects"): interfaces con las consultas SQL. Room escribe la
 * implementación al compilar. Las funciones que devuelven Flow se vuelven a emitir solas
 * cada vez que cambia la tabla; las "suspend" se ejecutan fuera del hilo principal.
 */

@Dao
interface LibraryDao {
    @Query("SELECT * FROM categories ORDER BY position, id")
    fun categoriesFlow(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY position, id")
    suspend fun categories(): List<CategoryEntity>

    @Query("SELECT * FROM notebooks ORDER BY position, id")
    fun notebooksFlow(): Flow<List<NotebookEntity>>

    @Insert
    suspend fun insertCategory(category: CategoryEntity): Long

    @Update
    suspend fun updateCategories(categories: List<CategoryEntity>)

    @Query("UPDATE categories SET name = :name WHERE id = :id")
    suspend fun renameCategory(id: Long, name: String)

    @Query("UPDATE categories SET collapsed = :collapsed WHERE id = :id")
    suspend fun setCollapsed(id: Long, collapsed: Boolean)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteCategory(id: Long)

    /** Al borrar una carpeta, sus subcarpetas y cuadernos pasan a la carpeta de arriba. */
    @Query("UPDATE categories SET parentId = :newParent WHERE parentId = :id")
    suspend fun reparentChildren(id: Long, newParent: Long?)

    @Query("UPDATE notebooks SET categoryId = :newCategory WHERE categoryId = :id")
    suspend fun moveNotebooksOf(id: Long, newCategory: Long?)

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun category(id: Long): CategoryEntity?

    @Query("SELECT COALESCE(MAX(position), -1) FROM categories WHERE parentId IS :parentId")
    suspend fun maxChildPosition(parentId: Long?): Int

    @Query("SELECT COALESCE(MAX(position), -1) FROM categories")
    suspend fun maxCategoryPosition(): Int

    @Insert
    suspend fun insertNotebook(notebook: NotebookEntity): Long

    @Update
    suspend fun updateNotebook(notebook: NotebookEntity)

    @Query("SELECT * FROM notebooks WHERE id = :id")
    suspend fun notebook(id: Long): NotebookEntity?

    @Query("SELECT * FROM notebooks WHERE id = :id")
    fun notebookFlow(id: Long): Flow<NotebookEntity?>

    @Query("DELETE FROM notebooks WHERE id = :id")
    suspend fun deleteNotebook(id: Long)

    @Query("SELECT COALESCE(MAX(position), -1) FROM notebooks WHERE categoryId IS :categoryId")
    suspend fun maxNotebookPosition(categoryId: Long?): Int

    @Query("UPDATE notebooks SET lastPageIndex = :index WHERE id = :id")
    suspend fun setLastPage(id: Long, index: Int)

    @Query("UPDATE notebooks SET updatedAt = :time WHERE id = (SELECT notebookId FROM pages WHERE id = :pageId)")
    suspend fun touchNotebookOfPage(pageId: Long, time: Long)

    @Query("UPDATE notebooks SET paperType = :type, paperColor = :color WHERE id = :id")
    suspend fun setPaper(id: Long, type: String, color: String)

    @Query("UPDATE notebooks SET pageDirection = :direction WHERE id = :id")
    suspend fun setPageDirection(id: Long, direction: String)

    @Query("SELECT COUNT(*) FROM notebooks")
    suspend fun notebookCount(): Int

    /** Cuántos cuadernos usan este PDF (al duplicar un cuaderno, la copia comparte el archivo). */
    @Query("SELECT COUNT(*) FROM notebooks WHERE sourcePdf = :name")
    suspend fun notebooksUsingPdf(name: String): Int

    /** Cuántos cuadernos usan esta imagen de portada (la galería no borra las que están en uso). */
    @Query("SELECT COUNT(*) FROM notebooks WHERE coverImage = :name")
    suspend fun notebooksUsingCover(name: String): Int
}

@Dao
interface PageDao {
    /** Marca la página como modificada (para reindexarla en la búsqueda). */
    @Query("UPDATE pages SET updatedAt = :time WHERE id = :pageId")
    suspend fun touch(pageId: Long, time: Long)

    @Query("SELECT * FROM pages WHERE notebookId = :notebookId ORDER BY position")
    fun pagesFlow(notebookId: Long): Flow<List<PageEntity>>

    @Query("SELECT * FROM pages WHERE notebookId = :notebookId ORDER BY position")
    suspend fun pages(notebookId: Long): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id = :id")
    suspend fun page(id: Long): PageEntity?

    @Insert
    suspend fun insert(page: PageEntity): Long

    @Insert
    suspend fun insertAll(pages: List<PageEntity>)

    /** PDF de fondo de una página (para indexar su texto); null si es una hoja normal. */
    @Query(
        """SELECT n.sourcePdf AS pdfFile, p.pdfPageIndex AS pdfPageIndex FROM pages p
           JOIN notebooks n ON n.id = p.notebookId
           WHERE p.id = :pageId AND p.pdfPageIndex IS NOT NULL AND n.sourcePdf IS NOT NULL""",
    )
    suspend fun pdfOfPage(pageId: Long): PagePdf?

    @Query("DELETE FROM pages WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE pages SET paperType = :type, paperColor = :color WHERE id = :id")
    suspend fun setPaper(id: Long, type: String?, color: String?)

    @Query("UPDATE pages SET width = :width, height = :height WHERE id = :id")
    suspend fun setSize(id: Long, width: Float, height: Float)

    // Las páginas de agenda (con fecha) conservan su tipo: su diseño depende de la fecha.
    @Query("UPDATE pages SET paperType = CASE WHEN agendaDate IS NULL THEN NULL ELSE paperType END, paperColor = NULL WHERE notebookId = :notebookId")
    suspend fun clearPaperOverrides(notebookId: Long)

    /** Abre un hueco en [from] corriendo una posición las páginas siguientes. */
    @Query("UPDATE pages SET position = position + 1 WHERE notebookId = :notebookId AND position >= :from")
    suspend fun shiftForward(notebookId: Long, from: Int)

    @Query("UPDATE pages SET position = :position WHERE id = :id")
    suspend fun setPosition(id: Long, position: Int)

    @Query("UPDATE pages SET bookmarkName = :name, bookmarkColor = :color WHERE id = :id")
    suspend fun setBookmark(id: Long, name: String?, color: Int?)

    /** Cierra el hueco que dejó una página eliminada en [from]. */
    @Query("UPDATE pages SET position = position - 1 WHERE notebookId = :notebookId AND position > :from")
    suspend fun shiftBack(notebookId: Long, from: Int)
}

@Dao
interface ElementDao {
    @Query("SELECT * FROM elements WHERE pageId = :pageId ORDER BY id")
    suspend fun forPage(pageId: Long): List<ElementEntity>

    @Upsert
    suspend fun upsert(elements: List<ElementEntity>)

    @Query("DELETE FROM elements WHERE id IN (:ids)")
    suspend fun delete(ids: List<Long>)

    @Query("SELECT MAX(id) FROM elements")
    suspend fun maxId(): Long?

    /** Datos de todas las imágenes (para saber qué archivos de files/images/ se usan). */
    @Query("SELECT data FROM elements WHERE type = 'image'")
    suspend fun imageData(): List<ByteArray>
}

/** El PDF (nombre en files/pdfs/) y la página que van de fondo en una página del cuaderno. */
class PagePdf(val pdfFile: String, val pdfPageIndex: Int)

/** Un resultado de la búsqueda global. */
class SearchHit(
    val pageId: Long,
    val notebookId: Long,
    val notebookName: String,
    val pageNumber: Int,
    val text: String,
    val regions: ByteArray,
)

@Dao
interface SearchDao {
    /**
     * Páginas que hay que (re)indexar: sin índice, modificadas después de indexarse, o con tinta
     * indexada sin el modelo cuando el modelo ya está disponible.
     */
    @Query(
        """SELECT p.id FROM pages p LEFT JOIN page_index i ON i.pageId = p.id
           WHERE i.pageId IS NULL OR i.indexedAt < p.updatedAt
              OR (:modelReady AND i.withHandwriting = 0 AND i.hasInk = 1)
           LIMIT :limit""",
    )
    suspend fun pagesToIndex(modelReady: Boolean, limit: Int): List<Long>

    @Query("SELECT COUNT(*) FROM pages p LEFT JOIN page_index i ON i.pageId = p.id WHERE i.pageId IS NULL OR i.indexedAt < p.updatedAt")
    fun pendingCount(): Flow<Int>

    @Query("SELECT updatedAt FROM pages WHERE id = :pageId")
    suspend fun pageUpdatedAt(pageId: Long): Long?

    @Upsert
    suspend fun upsertIndex(index: PageIndexEntity)

    @Query("DELETE FROM page_text_fts WHERE rowid = :pageId")
    suspend fun deleteFts(pageId: Long)

    @Insert
    suspend fun insertFts(row: PageTextFts)

    /** Filas de búsqueda de páginas que ya no existen (las borradas no se limpian solas en FTS). */
    @Query("DELETE FROM page_text_fts WHERE rowid NOT IN (SELECT id FROM pages)")
    suspend fun deleteOrphanFts()

    @Query("SELECT * FROM page_index WHERE pageId = :pageId")
    suspend fun index(pageId: Long): PageIndexEntity?

    @Query(
        """SELECT i.pageId AS pageId, p.notebookId AS notebookId, n.name AS notebookName,
                  (SELECT COUNT(*) FROM pages q WHERE q.notebookId = p.notebookId AND q.position < p.position) + 1 AS pageNumber,
                  i.text AS text, i.regions AS regions
           FROM page_text_fts
           JOIN page_index i ON i.pageId = page_text_fts.rowid
           JOIN pages p ON p.id = i.pageId
           JOIN notebooks n ON n.id = p.notebookId
           WHERE page_text_fts MATCH :match
           ORDER BY n.updatedAt DESC, p.position
           LIMIT 200""",
    )
    suspend fun search(match: String): List<SearchHit>
}

/** Esquema, stickers, plantillas y grabaciones (Fases 16, 17 y 19). */
@Dao
interface ExtrasDao {
    // Esquema del cuaderno
    @Query("SELECT * FROM outline WHERE notebookId = :notebookId ORDER BY position, id")
    fun outlineFlow(notebookId: Long): Flow<List<OutlineEntity>>

    @Query("SELECT COALESCE(MAX(position), -1) FROM outline WHERE notebookId = :notebookId")
    suspend fun maxOutlinePosition(notebookId: Long): Int

    @Insert
    suspend fun insertOutline(item: OutlineEntity): Long

    @Update
    suspend fun updateOutline(item: OutlineEntity)

    @Query("DELETE FROM outline WHERE id = :id")
    suspend fun deleteOutline(id: Long)

    @Query("SELECT * FROM outline WHERE notebookId = :notebookId")
    suspend fun outline(notebookId: Long): List<OutlineEntity>

    // Stickers
    @Query("SELECT * FROM stickers ORDER BY favorite DESC, createdAt DESC")
    fun stickersFlow(): Flow<List<StickerEntity>>

    @Insert
    suspend fun insertSticker(s: StickerEntity): Long

    @Query("UPDATE stickers SET favorite = :favorite WHERE id = :id")
    suspend fun setStickerFavorite(id: Long, favorite: Boolean)

    @Query("SELECT * FROM stickers WHERE id = :id")
    suspend fun sticker(id: Long): StickerEntity?

    @Query("DELETE FROM stickers WHERE id = :id")
    suspend fun deleteSticker(id: Long)

    // Plantillas
    @Query("SELECT * FROM templates ORDER BY createdAt DESC")
    fun templatesFlow(): Flow<List<TemplateEntity>>

    @Insert
    suspend fun insertTemplate(t: TemplateEntity): Long

    @Query("SELECT * FROM templates WHERE id = :id")
    suspend fun template(id: Long): TemplateEntity?

    @Query("DELETE FROM templates WHERE id = :id")
    suspend fun deleteTemplate(id: Long)

    // Grabaciones
    @Query("SELECT * FROM recordings WHERE notebookId = :notebookId ORDER BY startedAt")
    fun recordingsFlow(notebookId: Long): Flow<List<RecordingEntity>>

    @Insert
    suspend fun insertRecording(r: RecordingEntity): Long

    @Query("SELECT * FROM recordings WHERE notebookId = :notebookId")
    suspend fun recordings(notebookId: Long): List<RecordingEntity>

    @Query("SELECT * FROM recordings WHERE id = :id")
    suspend fun recording(id: Long): RecordingEntity?

    @Query("DELETE FROM recordings WHERE id = :id")
    suspend fun deleteRecording(id: Long)

    @Query("SELECT file FROM recordings")
    suspend fun recordingFiles(): List<String>
}
