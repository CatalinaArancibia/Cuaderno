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

    @Query("SELECT COUNT(*) FROM notebooks")
    suspend fun notebookCount(): Int
}

@Dao
interface PageDao {
    @Query("SELECT * FROM pages WHERE notebookId = :notebookId ORDER BY position")
    fun pagesFlow(notebookId: Long): Flow<List<PageEntity>>

    @Query("SELECT * FROM pages WHERE notebookId = :notebookId ORDER BY position")
    suspend fun pages(notebookId: Long): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id = :id")
    suspend fun page(id: Long): PageEntity?

    @Insert
    suspend fun insert(page: PageEntity): Long

    @Query("DELETE FROM pages WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE pages SET paperType = :type, paperColor = :color WHERE id = :id")
    suspend fun setPaper(id: Long, type: String?, color: String?)

    @Query("UPDATE pages SET paperType = NULL, paperColor = NULL WHERE notebookId = :notebookId")
    suspend fun clearPaperOverrides(notebookId: Long)

    /** Abre un hueco en [from] corriendo una posición las páginas siguientes. */
    @Query("UPDATE pages SET position = position + 1 WHERE notebookId = :notebookId AND position >= :from")
    suspend fun shiftForward(notebookId: Long, from: Int)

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
}
