package cl.catalina.cuaderno.ui.library

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cl.catalina.cuaderno.CuadernoApplication
import cl.catalina.cuaderno.data.Cover
import cl.catalina.cuaderno.data.CoverPattern
import cl.catalina.cuaderno.data.db.CategoryEntity
import cl.catalina.cuaderno.data.db.NotebookEntity
import cl.catalina.cuaderno.ink.PaperSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Un grupo de la biblioteca. [category] = null es "Sin categoría". */
data class CategoryGroup(val category: CategoryEntity?, val notebooks: List<NotebookEntity>)

data class LibraryUiState(
    val groups: List<CategoryGroup> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val query: String = "",
    val loaded: Boolean = false,
)

fun NotebookEntity.cover(): Cover = Cover(
    color = coverColor,
    pattern = CoverPattern.entries.firstOrNull { it.name == coverPattern } ?: CoverPattern.NONE,
    imageFile = if (coverKind == "IMAGE") coverImage else null,
)

/** Estado y acciones de la biblioteca de cuadernos. */
class LibraryViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as CuadernoApplication).repository
    private val query = MutableStateFlow("")

    val state: StateFlow<LibraryUiState> =
        combine(repo.categories, repo.notebooks, query) { cats, notebooks, q ->
            val searching = q.isNotBlank()
            val visible = if (searching) notebooks.filter { it.name.contains(q.trim(), ignoreCase = true) } else notebooks
            val groups = buildList {
                for (c in cats) add(CategoryGroup(c, visible.filter { it.categoryId == c.id }))
                val loose = visible.filter { it.categoryId == null }
                if (loose.isNotEmpty()) add(CategoryGroup(null, loose))
            }.let { list -> if (searching) list.filter { it.notebooks.isNotEmpty() } else list }
            LibraryUiState(groups, cats, q, loaded = true)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    init {
        viewModelScope.launch { repo.seedIfNeeded() }
    }

    fun setQuery(q: String) { query.value = q }

    // Categorías
    fun createCategory(name: String) = launch { repo.createCategory(name) }
    fun renameCategory(id: Long, name: String) = launch { repo.renameCategory(id, name) }
    fun toggleCollapsed(c: CategoryEntity) = launch { repo.setCategoryCollapsed(c.id, !c.collapsed) }
    fun moveCategory(id: Long, delta: Int) = launch { repo.moveCategory(id, delta) }
    fun deleteCategory(id: Long) = launch { repo.deleteCategory(id) }

    // Cuadernos
    fun createNotebook(name: String, categoryId: Long?, cover: Cover, paper: PaperSpec, onCreated: (Long) -> Unit) = launch {
        onCreated(repo.createNotebook(name, categoryId, cover, paper))
    }
    fun renameNotebook(id: Long, name: String) = launch { repo.renameNotebook(id, name) }
    fun setCover(id: Long, cover: Cover) = launch { repo.setCover(id, cover) }
    fun moveNotebook(id: Long, categoryId: Long?) = launch { repo.moveNotebook(id, categoryId) }
    fun duplicateNotebook(id: Long) = launch { repo.duplicateNotebook(id) }
    fun deleteNotebook(id: Long) = launch { repo.deleteNotebook(id) }

    /** Copia una imagen del Photo Picker al almacenamiento interno; null si falla. */
    suspend fun importCoverImage(uri: Uri): String? = runCatching { repo.files.importCoverImage(uri) }.getOrNull()

    /** Borra imágenes importadas que al final no se usaron (diálogo cancelado). */
    fun discardCoverImages(names: Collection<String>) = names.forEach { repo.files.deleteCover(it) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
