package cl.catalina.cuaderno.input

import android.view.MotionEvent

/**
 * Estado del lápiz que decide si los dedos pueden actuar (rechazo de palma).
 *
 * Recibe TODOS los MotionEvent de la ventana (los reenvía MainActivity a través de
 * [StylusInput]), incluidos los de hover, que en Compose no siempre llegan a las vistas.
 *
 * Reglas:
 *  - Los dedos se bloquean mientras el lápiz toca la pantalla o está en hover,
 *    y durante [FINGER_GRACE_MS] después de levantarlo o alejarlo.
 *  - Solo dibujan TOOL_TYPE_STYLUS (y borra TOOL_TYPE_ERASER, desde la Fase 3),
 *    salvo que [allowFingerDrawing] esté activo.
 */
class PalmRejection {

    companion object {
        const val FINGER_GRACE_MS = 300L

        /**
         * Seguro contra un HOVER_EXIT perdido: si no llegan eventos de hover en este tiempo,
         * se considera que el lápiz ya no está cerca (para no bloquear los dedos para siempre).
         */
        const val HOVER_STALE_MS = 2_000L

        fun isStylusTool(toolType: Int) =
            toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER
    }

    @Volatile
    var allowFingerDrawing = false

    private var hovering = false
    private var lastHoverEventTime = 0L
    private val stylusPointersDown = HashSet<Int>()
    private var lastStylusActivity = Long.MIN_VALUE / 2

    val stylusDown: Boolean get() = stylusPointersDown.isNotEmpty()

    fun isHovering(eventTime: Long) = hovering && eventTime - lastHoverEventTime < HOVER_STALE_MS

    fun onMotionEvent(ev: MotionEvent) {
        val t = ev.eventTime
        when (ev.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE ->
                if (isStylusTool(ev.getToolType(0))) {
                    hovering = true
                    lastHoverEventTime = t
                    lastStylusActivity = t
                }

            MotionEvent.ACTION_HOVER_EXIT ->
                if (isStylusTool(ev.getToolType(0))) {
                    hovering = false
                    lastStylusActivity = t
                }

            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = ev.actionIndex
                if (isStylusTool(ev.getToolType(i))) {
                    stylusPointersDown += ev.getPointerId(i)
                    hovering = false
                    lastStylusActivity = t
                }
            }

            MotionEvent.ACTION_MOVE -> if (stylusDown) lastStylusActivity = t

            MotionEvent.ACTION_POINTER_UP -> {
                val i = ev.actionIndex
                if (stylusPointersDown.remove(ev.getPointerId(i))) lastStylusActivity = t
            }

            // UP = se levantó el último puntero; CANCEL = el sistema anuló el gesto.
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (stylusDown || isStylusTool(ev.getToolType(ev.actionIndex))) lastStylusActivity = t
                stylusPointersDown.clear()
            }
        }
    }

    /** ¿Hay que ignorar los dedos en este instante? */
    fun fingersBlocked(eventTime: Long): Boolean =
        stylusDown || isHovering(eventTime) || eventTime - lastStylusActivity < FINGER_GRACE_MS

    /** Texto para la pantalla de diagnóstico. */
    fun describe(eventTime: Long): String = when {
        stylusDown -> "Lápiz tocando → dedos ignorados"
        isHovering(eventTime) -> "Lápiz en hover → dedos ignorados"
        eventTime - lastStylusActivity < FINGER_GRACE_MS -> "Lápiz recién levantado (< 300 ms) → dedos ignorados"
        allowFingerDrawing -> "Sin lápiz cerca → el dedo puede dibujar (opción activada)"
        else -> "Sin lápiz cerca → el dedo no dibuja (solo gestos)"
    }
}
