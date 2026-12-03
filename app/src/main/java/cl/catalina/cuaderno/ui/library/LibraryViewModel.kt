package cl.catalina.cuaderno.ui.library

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cl.catalina.cuaderno.CuadernoApplication
import cl.catalina.cuaderno.data.Cover
import cl.catalina.cuaderno.data.CoverPattern
import cl.catalina.cuaderno.data.PdfImportException
import cl.catalina.cuaderno.data.db.CategoryEntity
import cl.catalina.cuaderno.data.db.NotebookEntity
import cl.catalina.cuaderno.ink.PaperSpec
import cl.catalina.cuaderno.search.IndexWorker
import cl.catalina.cuaderno.search.SearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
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

/** Importación de un PDF en curso o con error. */
data class PdfImportState(val importing: Boolean = false, val error: String? = null)

/** Búsqueda dentro de las notas (escritura reconocida y bloques de texto). */
data class ContentSearchState(
    val results: List<SearchResult> = emptyList(),
    val searching: Boolean = false,
    /** Páginas que aún faltan por indexar. */
    val pending: Int = 0,
    /** ¿Está el modelo de escritura? (sin él solo se busca en los bloques de texto). */
    val modelReady: Boolean = true,
    val downloading: Boolean = false,
    val downloadError: String? = null,
)

fun NotebookEntity.cover(): Cover = Cover(
    color = coverColor,
    pattern = CoverPattern.entries.firstOrNull { it.name == coverPattern } ?: CoverPattern.NONE,
    imageFile = if (coverKind == "IMAGE") coverImage else null,
)

/** Estado y acciones de la biblioteca de cuadernos. */
class LibraryViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as CuadernoApplication).repository
    private val recognizer = (app as CuadernoApplication).recognizer
    private val query = MutableStateFlow("")

    private val _content = MutableStateFlow(ContentSearchState())
    val content: StateFlow<ContentSearchState> = _content

    private val _pdfImport = MutableStateFlow(PdfImportState())
    val pdfImport: StateFlow<PdfImportState> = _pdfImport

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
        viewModelScope.launch {
            val ready = runCatching { recognizer.isModelDownloaded() }.getOrDefault(false)
            _content.update { it.copy(modelReady = ready) }
        }
        viewModelScope.launch { repo.pendingIndexCount.collect { n -> _content.update { it.copy(pending = n) } } }
        // Busca en las notas mientras se escribe (con una pequeña pausa para no buscar letra por letra).
        viewModelScope.launch {
            @OptIn(FlowPreview::class)
            query.debounce(250).collectLatest { q ->
                if (q.isBlank()) {
                    _content.update { it.copy(results = emptyList(), searching = false) }
                    return@collectLatest
                }
                _content.update { it.copy(searching = true) }
                val results = runCatching { repo.search(q) }.getOrDefault(emptyList())
                _content.update { it.copy(results = results, searching = false) }
            }
        }
    }

    /** Descarga el modelo de escritura y reindexa las páginas con tinta. */
    fun downloadModel() {
        if (_content.value.downloading) return
        _content.update { it.copy(downloading = true, downloadError = null) }
        viewModelScope.launch {
            try {
                recognizer.downloadModel()
                _content.update { it.copy(downloading = false, modelReady = true) }
                IndexWorker.schedule(getApplication(), delaySeconds = 0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _content.update { it.copy(downloading = false, downloadError = "No se pudo descargar. Revisa la conexión.") }
            }
        }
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

    /**
     * Crea un cuaderno a partir del PDF elegido (en la primera categoría) y lo abre.
     * El texto del PDF se indexa después en segundo plano, para la búsqueda global.
     */
    fun importPdf(uri: Uri, onCreated: (Long) -> Unit) {
        if (_pdfImport.value.importing) return
        _pdfImport.value = PdfImportState(importing = true)
        viewModelScope.launch {
            try {
                val id = repo.importPdf(uri, state.value.categories.firstOrNull()?.id)
                _pdfImport.value = PdfImportState()
                IndexWorker.schedule(getApplication(), delaySeconds = 2)
                onCreated(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: PdfImportException) {
                _pdfImport.value = PdfImportState(error = e.message)
            } catch (e: Exception) {
                _pdfImport.value = PdfImportState(error = "No se pudo importar el PDF.")
            }
        }
    }

    fun dismissPdfError() { _pdfImport.value = PdfImportState() }

    /** Copia una imagen del Photo Picker al almacenamiento interno; null si falla. */
    suspend fun importCoverImage(uri: Uri): String? = runCatching { repo.files.importCoverImage(uri) }.getOrNull()

    /** Borra imágenes importadas que al final no se usaron (diálogo cancelado). */
    fun discardCoverImages(names: Collection<String>) = names.forEach { repo.files.deleteCover(it) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
