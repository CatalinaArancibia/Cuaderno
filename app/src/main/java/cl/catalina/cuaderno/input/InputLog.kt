package cl.catalina.cuaderno.input

import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import java.util.Locale

/**
 * Registro de la secuencia de entrada y medición de latencia, para la pantalla de diagnóstico.
 *
 * 1) Registro de texto ("win" = evento crudo de la ventana, "lienzo" = decisión del lienzo).
 *    - Solo registra si [recording] es true: la pantalla de diagnóstico lo activa mientras está
 *      abierta (y, si se pide ahí, también en el editor). Si no, cada llamada sale en la primera línea.
 *    - Se guarda en un buffer circular de [MAX] líneas, SIN estado observado por Compose:
 *      escribir no provoca recomposiciones. La pantalla lo lee con [snapshot] como máximo
 *      10 veces por segundo y solo copia si cambió [version].
 *
 * 2) Latencia del primer punto (siempre activa: son unos pocos números, sin textos).
 *    Mide desde event.eventTime del DOWN del lápiz hasta el primer onDraw del lienzo que ya
 *    incluye ese punto, separando "entrega" (sistema → app) de "app" (app → onDraw).
 *
 * Todo ocurre en el hilo principal: no necesita sincronización.
 */
object InputLog {

    private const val MAX = 200

    // ------------------------------------------------------------------ registro de texto

    /** true = se registran líneas de texto. Lo controla la pantalla de diagnóstico. */
    var recording = false

    /** También registrar mientras se usa el editor (interruptor del diagnóstico; dura la sesión). */
    var recordInEditor = false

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

    /**
     * Decisión del lienzo. Recibe una función para que el texto solo se arme si se está registrando.
     */
    inline fun canvas(eventTime: Long, message: () -> String) {
        if (recording) canvasLine(eventTime, message())
    }

    fun canvasLine(eventTime: Long, message: String) {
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
        ring[head] = l
        head = (head + 1) % MAX
        if (count < MAX) count++
        version++
    }

    private fun replaceLast(l: String) {
        ring[(head - 1 + MAX) % MAX] = l
        version++
    }

    // ------------------------------------------------------------------ latencia del primer punto

    /** Una medición: total = entrega + app (ms). */
    data class Latency(val totalMs: Long, val deliveryMs: Long, val appMs: Long)

    private const val LAT_MAX = 20
    private val latencies = arrayOfNulls<Latency>(LAT_MAX)
    private var latHead = 0
    private var latCount = 0

    /** true mientras el lienzo está visible (lo mantiene DrawingView): solo entonces se mide. */
    var measuring = false

    /** Toques del lápiz que llegaron al lienzo pero cuyo primer punto nunca se dibujó. */
    var strokesNotDrawn = 0
        private set

    /** Cambia con cada medición nueva. */
    var latencyVersion = 0L
        private set

    private var pendingEventTime = -1L  // eventTime del DOWN del lápiz que aún no se dibuja
    private var pendingReceivedAt = 0L  // cuándo llegó a la app (uptimeMillis)
    private var pendingQueued = false   // el lienzo ya inició el trazo y pidió invalidate()
    private var pendingCanvasGot = false // el DOWN llegó al lienzo (no a un botón de la barra)

    /** StylusInput: llegó a la ventana el DOWN de un lápiz (lo primero que ve la app). */
    fun stylusDownArrived(eventTime: Long) {
        if (!measuring) return
        if (pendingEventTime >= 0 && pendingCanvasGot) strokesNotDrawn++ // el anterior nunca se dibujó
        pendingEventTime = eventTime
        pendingReceivedAt = SystemClock.uptimeMillis()
        pendingQueued = false
        pendingCanvasGot = false
    }

    /** StylusInput: se levantó el lápiz. Si su primer punto no se dibujó, se cuenta. */
    fun stylusUpArrived() {
        if (pendingEventTime >= 0) {
            if (pendingCanvasGot) strokesNotDrawn++
            pendingEventTime = -1
            latencyVersion++
        }
    }

    /** Lienzo: le llegó el DOWN del lápiz (si no llega, el toque fue a un botón de la barra). */
    fun canvasGotStylusDown(eventTime: Long) {
        if (eventTime == pendingEventTime) pendingCanvasGot = true
    }

    /** Lienzo: inició un trazo con este DOWN y ya dibujó su primer punto en la capa en vivo. */
    fun firstPointQueued(eventTime: Long) {
        if (eventTime == pendingEventTime) pendingQueued = true
    }

    /** Lienzo: comienzo de onDraw. Si hay un primer punto pendiente, este cuadro lo muestra. */
    fun onCanvasDraw() {
        if (!pendingQueued || pendingEventTime < 0) return
        val now = SystemClock.uptimeMillis()
        add(
            Latency(
                totalMs = now - pendingEventTime,
                deliveryMs = pendingReceivedAt - pendingEventTime,
                appMs = now - pendingReceivedAt,
            ),
        )
        pendingEventTime = -1
        pendingQueued = false
    }

    private fun add(l: Latency) {
        latencies[latHead] = l
        latHead = (latHead + 1) % LAT_MAX
        if (latCount < LAT_MAX) latCount++
        latencyVersion++
    }

    /** Mediciones, la más reciente al final. */
    fun latencySnapshot(): List<Latency> {
        val out = ArrayList<Latency>(latCount)
        val start = (latHead - latCount + LAT_MAX) % LAT_MAX
        for (i in 0 until latCount) latencies[(start + i) % LAT_MAX]?.let { out += it }
        return out
    }

    fun clearLatency() {
        latencies.fill(null)
        latHead = 0
        latCount = 0
        strokesNotDrawn = 0
        pendingEventTime = -1
        pendingQueued = false
        latencyVersion++
    }
}
