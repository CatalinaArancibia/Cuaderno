package cl.catalina.cuaderno.ui.canvas

import androidx.lifecycle.ViewModel
import cl.catalina.cuaderno.input.StylusInput
import cl.catalina.cuaderno.ink.model.Stroke
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Estado de la pantalla del lienzo. El ViewModel sobrevive a la rotación de la tablet,
 * así que los trazos no se pierden al girarla. (En la Fase 4 se guardarán en Room.)
 */
class CanvasViewModel : ViewModel() {

    private val _strokes = MutableStateFlow<List<Stroke>>(emptyList())
    val strokes: StateFlow<List<Stroke>> = _strokes.asStateFlow()

    private val _allowFingerDrawing = MutableStateFlow(StylusInput.palmRejection.allowFingerDrawing)
    val allowFingerDrawing: StateFlow<Boolean> = _allowFingerDrawing.asStateFlow()

    fun addStroke(stroke: Stroke) = _strokes.update { it + stroke }

    fun clearPage() { _strokes.value = emptyList() }

    fun setAllowFingerDrawing(allow: Boolean) {
        StylusInput.palmRejection.allowFingerDrawing = allow
        _allowFingerDrawing.value = allow
    }
}
