package cl.catalina.cuaderno.input

import android.os.Build
import android.view.MotionEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * Registro de la secuencia de entrada, para verificar en la pantalla de diagnóstico qué llega
 * (p. ej., al apoyar la palma y después el lápiz) y qué decidió hacer el lienzo con cada puntero.
 *
 * Guarda dos tipos de línea:
 *  - "win": cada evento tal como llega a la ventana (acción, puntero de la acción, todos los
 *    punteros con su id y tipo, FLAG_CANCELED). Los MOVE seguidos se agrupan en una línea con contador.
 *  - "lienzo": la decisión del lienzo (trazo iniciado, dedo ignorado, trazo descartado...).
 *
 * Funciona siempre, también en el editor: se puede escribir y luego abrir el diagnóstico para leerlo.
 * Todo ocurre en el hilo principal.
 */
object InputLog {

    private const val MAX = 120

    private val _lines = MutableStateFlow<List<String>>(emptyList())
    /** Las líneas, la más reciente al final. */
    val lines: StateFlow<List<String>> = _lines

    private var moveKey: String? = null
    private var moveCount = 0

    fun clear() {
        moveKey = null
        moveCount = 0
        _lines.value = emptyList()
    }

    /** Evento crudo de la ventana. */
    fun window(ev: MotionEvent) {
        val action = ev.actionMasked
        if (action == MotionEvent.ACTION_HOVER_MOVE) return // demasiados; ENTER/EXIT sí se anotan
        val pointers = (0 until ev.pointerCount).joinToString(" ") { i -> "${ev.getPointerId(i)}:${tool(ev.getToolType(i))}" }
        if (action == MotionEvent.ACTION_MOVE) {
            val key = pointers
            if (key == moveKey && _lines.value.isNotEmpty()) {
                moveCount += 1 + ev.historySize
                replaceLast(line(ev.eventTime, "win", "MOVE ×$moveCount  [$pointers]"))
            } else {
                moveKey = key
                moveCount = 1 + ev.historySize
                add(line(ev.eventTime, "win", "MOVE ×$moveCount  [$pointers]"))
            }
            return
        }
        moveKey = null
        val idx = ev.actionIndex
        val actor = when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN,
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP,
            -> " id=${ev.getPointerId(idx)} ${tool(ev.getToolType(idx))}"
            else -> ""
        }
        val canceled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            (ev.flags and MotionEvent.FLAG_CANCELED) != 0
        val extra = buildString {
            if (canceled) append("  FLAG_CANCELED")
            if (ev.buttonState != 0) append("  btn=0x${Integer.toHexString(ev.buttonState)}")
        }
        add(line(ev.eventTime, "win", "${MotionEvent.actionToString(action).removePrefix("ACTION_")}$actor  [$pointers]$extra"))
    }

    /** Decisión del lienzo. */
    fun canvas(eventTime: Long, message: String) {
        moveKey = null
        add(line(eventTime, "lienzo", message))
    }

    fun tool(t: Int) = when (t) {
        MotionEvent.TOOL_TYPE_FINGER -> "FINGER"
        MotionEvent.TOOL_TYPE_STYLUS -> "STYLUS"
        MotionEvent.TOOL_TYPE_ERASER -> "ERASER"
        MotionEvent.TOOL_TYPE_MOUSE -> "MOUSE"
        else -> "UNKNOWN($t)"
    }

    private fun line(time: Long, src: String, text: String) =
        String.format(Locale.US, "%06d %-6s %s", time % 1_000_000, src, text)

    private fun add(l: String) {
        val cur = _lines.value
        _lines.value = if (cur.size >= MAX) cur.drop(cur.size - MAX + 1) + l else cur + l
    }

    private fun replaceLast(l: String) {
        val cur = _lines.value
        _lines.value = cur.dropLast(1) + l
    }
}
