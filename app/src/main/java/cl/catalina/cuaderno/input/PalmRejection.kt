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
        const val FINGER_GRACE_MS = 500L

        /**
         * Seguro contra un HOVER_EXIT perdido: si no llegan eventos de hover en este tiempo,
         * se considera que el lápiz ya no está cerca (para no bloquear los dedos para siempre).
         */
        const val HOVER_STALE_MS = 1_000L

        fun isStylusTool(toolType: Int) =
            toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER
    }

    @Volatile
    var allowFingerDrawing = false

    /**
     * Si es false, el lápiz en hover NO bloquea los dedos: solo el lápiz tocando y los
     * [FINGER_GRACE_MS] siguientes (Ajustes → "Bloquear dedos con el lápiz cerca").
     */
    @Volatile
    var hoverBlocksFingers = true

    private var hovering = false
    private var lastHoverEventTime = 0L
    private val stylusPointersDown = HashSet<Int>()
    private var lastStylusActivity = Long.MIN_VALUE / 2
    /** Último evento del lápiz TOCANDO la pantalla (sin contar el hover). */
    private var lastStylusContact = Long.MIN_VALUE / 2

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
                    lastStylusContact = t
                }
            }

            MotionEvent.ACTION_MOVE -> if (stylusDown) { lastStylusActivity = t; lastStylusContact = t }

            MotionEvent.ACTION_POINTER_UP -> {
                val i = ev.actionIndex
                if (stylusPointersDown.remove(ev.getPointerId(i))) { lastStylusActivity = t; lastStylusContact = t }
            }

            // UP = se levantó el último puntero; CANCEL = el sistema anuló el gesto.
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (stylusDown || isStylusTool(ev.getToolType(ev.actionIndex))) { lastStylusActivity = t; lastStylusContact = t }
                stylusPointersDown.clear()
            }
        }
    }

    /** ¿Hay que ignorar los dedos en este instante? */
    fun fingersBlocked(eventTime: Long): Boolean =
        contactBlocked(eventTime) ||
            (hoverBlocksFingers && (isHovering(eventTime) || eventTime - lastStylusActivity < FINGER_GRACE_MS))

    /**
     * Bloqueo "fuerte": el lápiz toca la pantalla o se levantó hace menos de [FINGER_GRACE_MS].
     * Un contacto de dedo que aparece en ese momento es la palma durante toda su vida; uno que
     * aparece solo con el lápiz en hover se libera en cuanto el lápiz se aleja (ver DrawingView).
     */
    fun contactBlocked(eventTime: Long): Boolean =
        stylusDown || eventTime - lastStylusContact < FINGER_GRACE_MS

    /** Texto para la pantalla de diagnóstico. */
    fun describe(eventTime: Long): String = when {
        stylusDown -> "Lápiz tocando → dedos ignorados"
        eventTime - lastStylusContact < FINGER_GRACE_MS -> "Lápiz recién levantado (< 500 ms) → dedos ignorados"
        hoverBlocksFingers && isHovering(eventTime) -> "Lápiz en hover → dedos en espera"
        hoverBlocksFingers && eventTime - lastStylusActivity < FINGER_GRACE_MS -> "Lápiz recién alejado (< 500 ms) → dedos en espera"
        isHovering(eventTime) -> "Lápiz en hover (no bloquea los dedos)"
        allowFingerDrawing -> "Sin lápiz cerca → el dedo puede dibujar (opción activada)"
        else -> "Sin lápiz cerca → el dedo no dibuja (solo gestos)"
    }
}
