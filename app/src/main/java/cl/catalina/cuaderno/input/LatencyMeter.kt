package cl.catalina.cuaderno.input

import android.os.SystemClock

/**
 * Medición de la "latencia del primer punto" para la pantalla de diagnóstico: desde que el lápiz
 * toca la pantalla (event.eventTime del DOWN) hasta el primer onDraw del lienzo que ya muestra ese
 * punto. Separa "entrega" (sistema → app) de "app" (app → onDraw).
 *
 * Es barata (unos pocos números por trazo, sin textos ni objetos nuevos al dibujar) y solo mide
 * mientras el lienzo está a la vista. Se volvió a agregar en el rediseño (paso 3) para confirmar
 * que el vidrio no afecta la latencia del lápiz (antes del rediseño: 8–24 ms).
 */
object LatencyMeter {

    data class Latency(val totalMs: Long, val deliveryMs: Long, val appMs: Long)

    private const val MAX = 30
    private val values = arrayOfNulls<Latency>(MAX)
    private var head = 0
    private var count = 0

    /** true mientras el lienzo está visible (lo mantiene DrawingView). */
    @Volatile var measuring = false

    /** Cambia con cada medición nueva. */
    @Volatile var version = 0L
        private set

    private var pendingEventTime = -1L
    private var pendingReceivedAt = 0L
    private var pendingQueued = false

    /** StylusInput: llegó a la ventana el DOWN de un lápiz. */
    fun stylusDown(eventTime: Long) {
        if (!measuring) return
        pendingEventTime = eventTime
        pendingReceivedAt = SystemClock.uptimeMillis()
        pendingQueued = false
    }

    /** Lienzo: empezó un trazo con ese DOWN y ya lo puso en la capa en vivo. */
    fun firstPointQueued(eventTime: Long) {
        if (eventTime == pendingEventTime) pendingQueued = true
    }

    /** Lienzo: comienzo de onDraw. Si hay un primer punto pendiente, este cuadro lo muestra. */
    fun onCanvasDraw() {
        if (!pendingQueued || pendingEventTime < 0) return
        val now = SystemClock.uptimeMillis()
        values[head] = Latency(now - pendingEventTime, pendingReceivedAt - pendingEventTime, now - pendingReceivedAt)
        head = (head + 1) % MAX
        if (count < MAX) count++
        pendingEventTime = -1
        pendingQueued = false
        version++
    }

    fun snapshot(): List<Latency> {
        val out = ArrayList<Latency>(count)
        val start = (head - count + MAX) % MAX
        for (i in 0 until count) values[(start + i) % MAX]?.let { out += it }
        return out
    }

    fun clear() {
        values.fill(null)
        head = 0
        count = 0
        pendingEventTime = -1
        pendingQueued = false
        version++
    }
}
