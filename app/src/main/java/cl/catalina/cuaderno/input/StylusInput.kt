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
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN ->
                if (PalmRejection.isStylusTool(ev.getToolType(ev.actionIndex))) InputLog.stylusDownArrived(ev.eventTime)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL ->
                if (PalmRejection.isStylusTool(ev.getToolType(ev.actionIndex))) InputLog.stylusUpArrived()
        }
        InputLog.window(ev) // no hace nada si el diagnóstico no está registrando
        for (l in listeners) l(ev)
    }
}
