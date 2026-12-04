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

/**
 * Un grupo de la biblioteca. [category] = null es "Sin categoría". [depth] = 0 para una categoría,
 * 1 o más para subcarpetas (Fase 16). [visible] = false si alguna carpeta de arriba está plegada.
 */
data class CategoryGroup(
    val category: CategoryEntity?,
    val notebooks: List<NotebookEntity>,
    val depth: Int = 0,
    val visible: Boolean = true,
    val canMoveUp: Boolean = false,
    val canMoveDown: Boolean = false,
    /** Subcarpetas directas (para el aviso al eliminar). */
    val childCount: Int = 0,
)

/**
 * Ordena las carpetas como árbol (cada una seguida de sus subcarpetas) y devuelve también un
 * nombre con la ruta ("Semestre 7 › Cálculo") para los selectores.
 */
fun categoryTree(cats: List<CategoryEntity>): List<Pair<CategoryEntity, Int>> {
    val byParent = cats.groupBy { it.parentId }
    val ids = cats.map { it.id }.toSet()
    val out = ArrayList<Pair<CategoryEntity, Int>>()
    fun walk(parent: Long?, depth: Int) {
        for (c in byParent[parent].orEmpty().sortedBy { it.position }) {
            if (out.any { it.first.id == c.id }) continue // protección contra ciclos
            out += c to depth
            walk(c.id, depth + 1)
        }
    }
    walk(null, 0)
    // Carpetas cuyo padre ya no existe: se muestran en la raíz.
    for (c in cats) if (c.parentId != null && c.parentId !in ids && out.none { it.first.id == c.id }) {
        out += c to 0
        walk(c.id, 1)
    }
    return out
}

fun categoryPathNames(cats: List<CategoryEntity>): Map<Long, String> {
    val byId = cats.associateBy { it.id }
    return cats.associate { c ->
        val parts = ArrayList<String>()
        var cur: CategoryEntity? = c
        var guard = 0
        while (cur != null && guard++ < 10) { parts.add(0, cur.name); cur = cur.parentId?.let(byId::get) }
        c.id to parts.joinToString(" › ")
    }
}

data class LibraryUiState(
    val groups: List<CategoryGroup> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val query: String = "",
    val loaded: Boolean = false,
)

/** Copia de seguridad o restauración en curso, y su resultado. */
data class BackupUi(
    val running: String? = null,
    val result: String? = null,
    val error: String? = null,
    /** El respaldo se revisó y está listo: falta reiniciar la app para aplicarlo. */
    val restoreReady: Boolean = false,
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

    private val _backup = MutableStateFlow(BackupUi())
    val backup: StateFlow<BackupUi> = _backup

    private val _pdfImport = MutableStateFlow(PdfImportState())
    val pdfImport: StateFlow<PdfImportState> = _pdfImport

    val state: StateFlow<LibraryUiState> =
        combine(repo.categories, repo.notebooks, query) { cats, notebooks, q ->
            val searching = q.isNotBlank()
            val visible = if (searching) notebooks.filter { it.name.contains(q.trim(), ignoreCase = true) } else notebooks
            val tree = categoryTree(cats)
            val byId = cats.associateBy { it.id }
            val groups = buildList {
                for ((c, depth) in tree) {
                    val siblings = cats.filter { it.parentId == c.parentId }.sortedBy { it.position }
                    val pos = siblings.indexOfFirst { it.id == c.id }
                    var shown = true
                    var p = c.parentId?.let(byId::get)
                    var guard = 0
                    while (p != null && guard++ < 10) { if (p.collapsed) shown = false; p = p.parentId?.let(byId::get) }
                    add(
                        CategoryGroup(
                            c, visible.filter { it.categoryId == c.id }, depth, shown || searching,
                            canMoveUp = pos > 0, canMoveDown = pos < siblings.size - 1,
                            childCount = cats.count { it.parentId == c.id },
                        ),
                    )
                }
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

    /**
     * Fondo de la biblioteca: puntos, liso o una imagen propia (preferencia "fondoBiblioteca").
     * La imagen se copia reducida a files/fondo/biblioteca.jpg. [backgroundVersion] cambia
     * cada vez que se elige otra imagen (para recargarla).
     */
    private val uiPrefs = app.getSharedPreferences("interfaz", android.content.Context.MODE_PRIVATE)
    private val backgroundFile = java.io.File(java.io.File(app.filesDir, "fondo"), "biblioteca.jpg")
    private val _background = MutableStateFlow(
        LibraryBackground.entries.firstOrNull { it.name == uiPrefs.getString("fondoBiblioteca", null) }
            ?.takeIf { it != LibraryBackground.IMAGE || backgroundFile.exists() }
            ?: if (uiPrefs.getBoolean("puntosBiblioteca", true)) LibraryBackground.DOTS else LibraryBackground.PLAIN,
    )
    val background: StateFlow<LibraryBackground> = _background
    private val _backgroundVersion = MutableStateFlow(uiPrefs.getLong("fondoVersion", 0L))
    val backgroundVersion: StateFlow<Long> = _backgroundVersion
    val backgroundImage: java.io.File get() = backgroundFile

    fun setBackground(b: LibraryBackground) {
        _background.value = b
        uiPrefs.edit().putString("fondoBiblioteca", b.name).apply()
    }

    /** Copia la imagen elegida en el Photo Picker (reducida a 2560 px) y la deja de fondo. */
    fun importBackground(uri: Uri) = launch {
        val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val resolver = getApplication<android.app.Application>().contentResolver
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2560) sample *= 2
                val bmp = resolver.openInputStream(uri)?.use {
                    android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
                } ?: error("imagen ilegible")
                backgroundFile.parentFile?.mkdirs()
                backgroundFile.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
                bmp.recycle()
            }.isSuccess
        }
        if (ok) {
            val v = System.currentTimeMillis()
            _backgroundVersion.value = v
            uiPrefs.edit().putLong("fondoVersion", v).apply()
            setBackground(LibraryBackground.IMAGE)
        }
    }

    // Categorías
    fun createCategory(name: String, parentId: Long? = null) = launch { repo.createCategory(name, parentId) }
    fun renameCategory(id: Long, name: String) = launch { repo.renameCategory(id, name) }
    fun toggleCollapsed(c: CategoryEntity) = launch { repo.setCategoryCollapsed(c.id, !c.collapsed) }
    fun moveCategory(id: Long, delta: Int) = launch { repo.moveCategory(id, delta) }
    fun deleteCategory(id: Long) = launch { repo.deleteCategory(id) }

    // Cuadernos
    fun createNotebook(name: String, categoryId: Long?, cover: Cover, paper: PaperSpec, onCreated: (Long) -> Unit) = launch {
        onCreated(repo.createNotebook(name, categoryId, cover, paper))
    }
    fun createAgenda(name: String, categoryId: Long?, cover: Cover, paperColor: String, options: cl.catalina.cuaderno.data.AgendaOptions, onCreated: (Long) -> Unit) = launch {
        onCreated(repo.createAgenda(name, categoryId, cover, paperColor, options))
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

    fun createBackup() {
        if (_backup.value.running != null) return
        _backup.value = BackupUi(running = "Creando copia de seguridad…")
        viewModelScope.launch {
            _backup.value = try {
                BackupUi(result = "Copia guardada en ${cl.catalina.cuaderno.export.BackupManager.create(getApplication(), repo)}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("Backup", "Falló el respaldo", e)
                BackupUi(error = "No se pudo crear la copia de seguridad.")
            }
        }
    }

    fun prepareRestore(uri: Uri) {
        if (_backup.value.running != null) return
        _backup.value = BackupUi(running = "Revisando la copia de seguridad…")
        viewModelScope.launch {
            _backup.value = try {
                cl.catalina.cuaderno.export.BackupManager.prepareRestore(getApplication(), uri)
                BackupUi(restoreReady = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BackupUi(error = e.message ?: "No se pudo leer la copia de seguridad.")
            }
        }
    }

    fun restartToRestore() = cl.catalina.cuaderno.export.BackupManager.restartApp(getApplication())

    fun dismissBackup() { _backup.value = BackupUi() }

    fun dismissPdfError() { _pdfImport.value = PdfImportState() }

    /** Copia una imagen del Photo Picker al almacenamiento interno; null si falla. */
    /** Imágenes de portada: importar y galería "Mis imágenes" (quedan guardadas para reusarlas). */
    val coverImages = object : CoverImages {
        override suspend fun import(uri: Uri): String? = runCatching { repo.files.importCoverImage(uri) }.getOrNull()
        override suspend fun saved(): List<String> = repo.savedCovers()
        override suspend fun forget(name: String): Boolean = repo.forgetCover(name)
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}

/** Fondos posibles de la biblioteca. */
enum class LibraryBackground(val label: String) {
    DOTS("Fondo con puntos"),
    PLAIN("Fondo liso"),
    IMAGE("Imagen propia"),
}
