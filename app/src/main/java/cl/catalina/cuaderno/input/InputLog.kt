package cl.catalina.cuaderno.input

import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import java.util.Locale

/**
 * Registro de la secuencia de entrada, para la pantalla de diagnóstico.
 *
 * Registro de texto: cada evento crudo de la ventana ("win").
 *    - Solo registra si [recording] es true: la pantalla de diagnóstico lo activa mientras está
 *      abierta. Si no, cada llamada sale en la primera línea.
 *    - Se guarda en un buffer circular de [MAX] líneas, SIN estado observado por Compose:
 *      escribir no provoca recomposiciones. La pantalla lo lee con [snapshot] como máximo
 *      10 veces por segundo y solo copia si cambió [version].
 *
 * Todo ocurre en el hilo principal: no necesita sincronización.
 */
object InputLog {

    private const val MAX = 200

    // ------------------------------------------------------------------ registro de texto

    /** true = se registran líneas de texto. Lo controla la pantalla de diagnóstico. */
    var recording = false

    private val ring = arrayOfNulls<String>(MAX)
    private var head = 0 // posición donde va la próxima línea
    private var count = 0

    /** Cambia con cada línea nueva o reemplazada: la pantalla copia solo si cambió. */
    var version = 0L
        private set

    private var moveKey: String? = null
    private var moveCount = 0

    fun clear() {
        ring.fill(null)
        head = 0
        count = 0
        moveKey = null
        moveCount = 0
        version++
    }

    /** Copia de las líneas, la más reciente al final. */
    fun snapshot(): List<String> {
        val out = ArrayList<String>(count)
        val start = (head - count + MAX) % MAX
        for (i in 0 until count) ring[(start + i) % MAX]?.let { out += it }
        return out
    }

    /** Evento crudo de la ventana. */
    fun window(ev: MotionEvent) {
        if (!recording) return
        val action = ev.actionMasked
        if (action == MotionEvent.ACTION_HOVER_MOVE) return // demasiados; ENTER/EXIT sí se anotan
        val pointers = (0 until ev.pointerCount).joinToString(" ") { i -> "${ev.getPointerId(i)}:${tool(ev.getToolType(i))}" }
        if (action == MotionEvent.ACTION_MOVE) {
            if (pointers == moveKey && count > 0) {
                moveCount += 1 + ev.historySize
                replaceLast(line(ev.eventTime, "win", "MOVE ×$moveCount  [$pointers]"))
            } else {
                moveKey = pointers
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
        val delivery = SystemClock.uptimeMillis() - ev.eventTime
        val extra = buildString {
            if (canceled) append("  FLAG_CANCELED")
            if (ev.buttonState != 0) append("  btn=0x${Integer.toHexString(ev.buttonState)}")
            if (delivery > 30) append("  ¡llegó ${delivery} ms tarde!")
        }
        add(line(ev.eventTime, "win", "${MotionEvent.actionToString(action).removePrefix("ACTION_")}$actor  [$pointers]$extra"))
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
        ring[head] = l
        head = (head + 1) % MAX
        if (count < MAX) count++
        version++
    }

    private fun replaceLast(l: String) {
        ring[(head - 1 + MAX) % MAX] = l
        version++
    }
}
