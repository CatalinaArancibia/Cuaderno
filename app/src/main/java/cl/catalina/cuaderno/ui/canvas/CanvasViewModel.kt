package cl.catalina.cuaderno.ui.canvas

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import cl.catalina.cuaderno.editor.UndoHistory
import cl.catalina.cuaderno.input.StylusInput
import cl.catalina.cuaderno.ink.EraserMode
import cl.catalina.cuaderno.ink.ToolDefaults
import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.Stroke
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lo que la UI necesita saber de la página: sus trazos y si se puede deshacer/rehacer. */
data class PageUiState(
    val strokes: List<Stroke> = emptyList(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
)

/**
 * Estado de la pantalla del lienzo. Sobrevive a la rotación de la tablet.
 * (En la Fase 4 los trazos se guardarán en Room y habrá un historial por página.)
 */
class CanvasViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = ToolPreferences(app)

    private val _tools = MutableStateFlow(prefs.load())
    val tools: StateFlow<ToolState> = _tools.asStateFlow()

    private val history = UndoHistory<List<Stroke>>(emptyList())
    private val _page = MutableStateFlow(PageUiState())
    val page: StateFlow<PageUiState> = _page.asStateFlow()

    init {
        StylusInput.palmRejection.allowFingerDrawing = _tools.value.allowFingerDrawing
    }

    // ------------------------------------------------------------------ página

    fun addStroke(stroke: Stroke) = commit(history.current + stroke)

    /** Un gesto de borrado completo = un solo paso de deshacer. */
    fun eraseStrokes(erased: Set<Stroke>) {
        if (erased.isEmpty()) return
        commit(history.current.filterNot { it in erased })
    }

    fun clearPage() {
        if (history.current.isNotEmpty()) commit(emptyList())
    }

    fun undo() { if (history.undo()) publishPage() }

    fun redo() { if (history.redo()) publishPage() }

    /** Toda modificación de la página pasa por aquí, así queda en el historial. */
    private fun commit(newStrokes: List<Stroke>) {
        history.push(newStrokes)
        publishPage()
    }

    private fun publishPage() {
        _page.value = PageUiState(history.current, history.canUndo, history.canRedo)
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
