package cl.catalina.cuaderno.input

import android.view.MotionEvent
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Punto central por donde pasan todos los eventos táctiles y de hover de la ventana.
 * MainActivity los entrega aquí ANTES de que los procese Compose, así el rechazo de palma
 * y la pantalla de diagnóstico ven exactamente lo que reporta el hardware.
 *
 * Los listeners deben copiar lo que necesiten en el momento: Android recicla el MotionEvent.
 */
object StylusInput {
    val palmRejection = PalmRejection()

    private val listeners = CopyOnWriteArrayList<(MotionEvent) -> Unit>()

    fun addListener(listener: (MotionEvent) -> Unit) { listeners += listener }
    fun removeListener(listener: (MotionEvent) -> Unit) { listeners -= listener }

    fun dispatch(ev: MotionEvent) {
        palmRejection.onMotionEvent(ev)
        InputLog.window(ev) // no hace nada si el diagnóstico no está registrando
        val a = ev.actionMasked
        if ((a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) &&
            PalmRejection.isStylusTool(ev.getToolType(ev.actionIndex))
        ) LatencyMeter.stylusDown(ev.eventTime)
        for (l in listeners) l(ev)
    }
}
