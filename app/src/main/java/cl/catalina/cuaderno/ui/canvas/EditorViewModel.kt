package cl.catalina.cuaderno.ui.canvas

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cl.catalina.cuaderno.CuadernoApplication
import cl.catalina.cuaderno.data.db.NotebookEntity
import cl.catalina.cuaderno.data.db.PageEntity
import cl.catalina.cuaderno.editor.UndoHistory
import cl.catalina.cuaderno.input.StylusInput
import cl.catalina.cuaderno.ink.EraserMode
import cl.catalina.cuaderno.ink.ToolDefaults
import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.Stroke
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Lo que la UI necesita saber de la página abierta. */
data class PageUiState(
    val pageId: Long? = null,
    val strokes: List<Stroke> = emptyList(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** false mientras se leen los trazos de la base de datos (no se puede escribir aún). */
    val loaded: Boolean = false,
)

data class NotebookUiState(
    val notebook: NotebookEntity? = null,
    val pageCount: Int = 0,
    val pageIndex: Int = 0,
)

/**
 * Estado del editor: cuaderno abierto, página actual, historial de cada página y herramientas.
 *
 * Vive a nivel de la Activity (sobrevive a la rotación). Se abre un cuaderno con [open] y se
 * libera la memoria con [close] al volver a la biblioteca.
 *
 * Guardado automático: cada cambio (trazo, borrado, deshacer...) se envía de inmediato al
 * repositorio como una diferencia respecto del estado anterior.
 */
class EditorViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as CuadernoApplication).repository
    private val prefs = ToolPreferences(app)

    private val _tools = MutableStateFlow(prefs.load())
    val tools: StateFlow<ToolState> = _tools.asStateFlow()

    private val _page = MutableStateFlow(PageUiState())
    val page: StateFlow<PageUiState> = _page.asStateFlow()

    private val _notebook = MutableStateFlow(NotebookUiState())
    val notebook: StateFlow<NotebookUiState> = _notebook.asStateFlow()

    private var notebookId: Long? = null
    private var pages: List<PageEntity> = emptyList()
    private var currentPageId: Long? = null
    /** Una página recién creada que hay que mostrar en cuanto aparezca en la lista. */
    private var pendingSelectPageId: Long? = null
    /** Historial de deshacer de cada página visitada (en memoria mientras el cuaderno está abierto). */
    private val histories = HashMap<Long, UndoHistory<List<Stroke>>>()
    private var openJob: Job? = null
    private var loadJob: Job? = null

    init {
        StylusInput.palmRejection.allowFingerDrawing = _tools.value.allowFingerDrawing
    }

    // ------------------------------------------------------------------ cuaderno y páginas

    fun open(id: Long) {
        if (notebookId == id) return
        close()
        notebookId = id
        openJob = viewModelScope.launch {
            val first = repo.notebookFlow(id).first() ?: return@launch
            launch { repo.notebookFlow(id).collect { nb -> _notebook.update { it.copy(notebook = nb) } } }
            var initial = true
            repo.pagesFlow(id).collect { list ->
                pages = list
                if (list.isEmpty()) return@collect
                val pending = pendingSelectPageId
                val index = when {
                    pending != null && list.any { it.id == pending } -> {
                        pendingSelectPageId = null
                        list.indexOfFirst { it.id == pending }
                    }
                    initial -> first.lastPageIndex
                    list.any { it.id == currentPageId } -> list.indexOfFirst { it.id == currentPageId }
                    else -> _notebook.value.pageIndex // la página actual se eliminó: queda la siguiente
                }
                initial = false
                showPage(index)
            }
        }
    }

    fun close() {
        openJob?.cancel()
        loadJob?.cancel()
        histories.clear()
        notebookId = null
        currentPageId = null
        pendingSelectPageId = null
        pages = emptyList()
        _page.value = PageUiState()
        _notebook.value = NotebookUiState()
    }

    private fun showPage(requested: Int) {
        if (pages.isEmpty()) return
        val index = requested.coerceIn(0, pages.size - 1)
        _notebook.update { it.copy(pageCount = pages.size, pageIndex = index) }
        val page = pages[index]
        if (page.id == currentPageId) return
        currentPageId = page.id
        notebookId?.let { repo.setLastPage(it, index) }
        if (histories.containsKey(page.id)) {
            publishPage()
        } else {
            _page.value = PageUiState(pageId = page.id, loaded = false)
            loadJob?.cancel()
            loadJob = viewModelScope.launch {
                val strokes = repo.loadStrokes(page.id)
                histories[page.id] = UndoHistory(strokes)
                if (currentPageId == page.id) publishPage()
            }
        }
    }

    fun goToPage(index: Int) = showPage(index)
    fun nextPage() = showPage(_notebook.value.pageIndex + 1)
    fun previousPage() = showPage(_notebook.value.pageIndex - 1)

    fun addPageAfterCurrent() {
        val nb = notebookId ?: return
        viewModelScope.launch {
            val newId = repo.addPage(nb, _notebook.value.pageIndex + 1)
            selectWhenAvailable(newId)
        }
    }

    fun duplicateCurrentPage() {
        val id = currentPageId ?: return
        viewModelScope.launch {
            val newId = repo.duplicatePage(id) ?: return@launch
            selectWhenAvailable(newId)
        }
    }

    /** Un cuaderno siempre conserva al menos una página. */
    fun deleteCurrentPage() {
        val id = currentPageId ?: return
        if (pages.size <= 1) return
        viewModelScope.launch {
            histories.remove(id)
            repo.deletePage(id)
        }
    }

    private fun selectWhenAvailable(pageId: Long) {
        val index = pages.indexOfFirst { it.id == pageId }
        if (index >= 0) showPage(index) else pendingSelectPageId = pageId
    }

    // ------------------------------------------------------------------ contenido de la página

    private fun currentHistory(): UndoHistory<List<Stroke>>? = currentPageId?.let { histories[it] }

    fun addStroke(stroke: Stroke) {
        val h = currentHistory() ?: return
        commit(h, h.current + stroke)
    }

    /** Un gesto de borrado completo = un solo paso de deshacer. */
    fun eraseStrokes(erased: Set<Stroke>) {
        val h = currentHistory() ?: return
        if (erased.isEmpty()) return
        commit(h, h.current.filterNot { it in erased })
    }

    fun clearPage() {
        val h = currentHistory() ?: return
        if (h.current.isNotEmpty()) commit(h, emptyList())
    }

    fun undo() {
        val h = currentHistory() ?: return
        val before = h.current
        if (h.undo()) saveAndPublish(before, h.current)
    }

    fun redo() {
        val h = currentHistory() ?: return
        val before = h.current
        if (h.redo()) saveAndPublish(before, h.current)
    }

    /** Toda modificación de la página pasa por aquí: queda en el historial y se guarda. */
    private fun commit(h: UndoHistory<List<Stroke>>, newStrokes: List<Stroke>) {
        val before = h.current
        h.push(newStrokes)
        saveAndPublish(before, newStrokes)
    }

    private fun saveAndPublish(before: List<Stroke>, after: List<Stroke>) {
        currentPageId?.let { repo.savePageDiff(it, before, after) }
        publishPage()
    }

    private fun publishPage() {
        val id = currentPageId ?: return
        val h = histories[id] ?: return
        _page.value = PageUiState(id, h.current, h.canUndo, h.canRedo, loaded = true)
    }

    // ------------------------------------------------------------------ herramientas

    private fun updateTools(transform: (ToolState) -> ToolState) {
        val new = transform(_tools.value)
        _tools.value = new
        prefs.save(new)
    }

    fun selectTool(tool: InkTool) = updateTools { it.copy(currentTool = tool, eraserSelected = false) }

    fun selectEraser() = updateTools { it.copy(eraserSelected = true) }

    fun setEraserMode(mode: EraserMode) = updateTools { it.copy(eraserMode = mode) }

    fun setEraserSize(sizeDp: Float) = updateTools {
        it.copy(eraserSizeDp = sizeDp.coerceIn(ToolDefaults.eraserSizeRange))
    }

    /** Elegir un color vuelve a la herramienta de tinta (si estaba el borrador). */
    fun setColor(color: Int) = updateTools {
        it.withStyle(it.currentTool, it.styleOf(it.currentTool).copy(color = color)).copy(eraserSelected = false)
    }

    fun setWidth(width: Float) = updateTools {
        val w = width.coerceIn(ToolDefaults.widthRange(it.currentTool))
        it.withStyle(it.currentTool, it.styleOf(it.currentTool).copy(width = w))
    }

    /** Fija el color actual de la herramienta en la casilla de favorito [slot]. */
    fun pinFavorite(slot: Int) = updateTools {
        val color = it.styleOf(it.currentTool).color
        it.copy(favorites = it.favorites.toMutableList().also { list -> list[slot] = color })
    }

    fun setNibAngle(deg: Float) = updateTools { it.copy(nibAngleDeg = deg.coerceIn(0f, 180f)) }

    fun setSmoothing(level: Int) = updateTools {
        it.copy(smoothing = level.coerceIn(0, ToolDefaults.MAX_SMOOTHING))
    }

    fun setAllowFingerDrawing(allow: Boolean) {
        StylusInput.palmRejection.allowFingerDrawing = allow
        updateTools { it.copy(allowFingerDrawing = allow) }
    }
}
