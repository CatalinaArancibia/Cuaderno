package cl.catalina.cuaderno.ui.diagnostics

import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cl.catalina.cuaderno.input.StylusInput
import java.util.Locale

/** Copia de los datos de un puntero (el MotionEvent original se recicla). */
data class PointerSample(
    val id: Int,
    val toolType: Int,
    val x: Float,
    val y: Float,
    val pressure: Float,
    val touchMajor: Float,
    val touchMinor: Float,
    val size: Float,
    val tiltRad: Float,
    val orientationRad: Float,
    val distance: Float,
)

data class EventSnapshot(
    val action: Int,
    val buttonState: Int,
    val historySize: Int,
    val pointers: List<PointerSample>,
    val palmStatus: String,
) {
    /** ¿Los punteros siguen sobre la pantalla (tocando o en hover)? */
    val active: Boolean
        get() = action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL &&
            action != MotionEvent.ACTION_HOVER_EXIT
    val isHover: Boolean
        get() = action == MotionEvent.ACTION_HOVER_ENTER || action == MotionEvent.ACTION_HOVER_MOVE ||
            action == MotionEvent.ACTION_HOVER_EXIT
}

/** Punto del rastro dibujado por el lápiz, en coordenadas de ventana. */
data class TrailPoint(val x: Float, val y: Float, val pressure: Float, val hover: Boolean, val newSegment: Boolean)

/**
 * Convierte el flujo de MotionEvent en estado observable por Compose.
 * Compose agrupa los cambios y redibuja como máximo una vez por cuadro.
 */
class DiagnosticsState {
    var snapshot by mutableStateOf<EventSnapshot?>(null)
        private set
    var log by mutableStateOf<List<String>>(emptyList())
        private set
    var trail by mutableStateOf<List<TrailPoint>>(emptyList())
        private set
    var samplesPerSecond by mutableStateOf(0)
        private set
    var devices by mutableStateOf<Map<Int, String>>(emptyMap())
        private set

    private var rateWindowStart = 0L
    private var rateCount = 0
    private var lastButtonState = 0
    private var lastAction = -1
    /** Para medir el cambio dedo ↔ lápiz: tipo y hora del último evento de cada clase. */
    private var lastKindIsStylus: Boolean? = null
    private var lastKindTime = 0L
    /** Texto del último cambio medido (ej. "dedo → lápiz: 1840 ms"). */
    var lastSwitch by mutableStateOf<String?>(null)
        private set

    fun clearTrail() { trail = emptyList() }

    fun onEvent(ev: MotionEvent) {
        val action = ev.actionMasked
        val pointers = (0 until ev.pointerCount).map { i ->
            PointerSample(
                id = ev.getPointerId(i),
                toolType = ev.getToolType(i),
                x = ev.getX(i),
                y = ev.getY(i),
                pressure = ev.getPressure(i),
                touchMajor = ev.getTouchMajor(i),
                touchMinor = ev.getTouchMinor(i),
                size = ev.getSize(i),
                tiltRad = ev.getAxisValue(MotionEvent.AXIS_TILT, i),
                orientationRad = ev.getAxisValue(MotionEvent.AXIS_ORIENTATION, i),
                distance = ev.getAxisValue(MotionEvent.AXIS_DISTANCE, i),
            )
        }
        snapshot = EventSnapshot(
            action = action,
            buttonState = ev.buttonState,
            historySize = ev.historySize,
            pointers = pointers,
            palmStatus = StylusInput.palmRejection.describe(ev.eventTime),
        )

        // Muestras por segundo (contando las históricas) mientras hay movimiento.
        if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_HOVER_MOVE) {
            rateCount += 1 + ev.historySize
            if (ev.eventTime - rateWindowStart >= 1000) {
                samplesPerSecond = (rateCount * 1000 / (ev.eventTime - rateWindowStart).coerceAtLeast(1)).toInt()
                rateWindowStart = ev.eventTime
                rateCount = 0
            }
        }

        updateTrail(ev, action)
        updateLog(ev, action)
        updateDevice(ev)
        lastAction = action
    }

    private fun updateTrail(ev: MotionEvent, action: Int) {
        // Solo el primer puntero de tipo lápiz/borrador deja rastro.
        val i = (0 until ev.pointerCount).firstOrNull {
            val t = ev.getToolType(it)
            t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER
        } ?: return
        val hover = action == MotionEvent.ACTION_HOVER_MOVE || action == MotionEvent.ACTION_HOVER_ENTER
        val touching = action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE ||
            action == MotionEvent.ACTION_POINTER_DOWN
        if (!hover && !touching) return
        val startsSegment = action != lastAction &&
            (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_HOVER_ENTER ||
                action == MotionEvent.ACTION_POINTER_DOWN || (hover && lastAction == MotionEvent.ACTION_UP))
        val added = ArrayList<TrailPoint>(ev.historySize + 1)
        for (h in 0 until ev.historySize) {
            added += TrailPoint(ev.getHistoricalX(i, h), ev.getHistoricalY(i, h), ev.getHistoricalPressure(i, h), hover,
                newSegment = startsSegment && h == 0)
        }
        added += TrailPoint(ev.getX(i), ev.getY(i), ev.getPressure(i), hover, newSegment = startsSegment && added.isEmpty())
        trail = (trail + added).takeLast(MAX_TRAIL)
    }

    private fun updateLog(ev: MotionEvent, action: Int) {
        // Cambio de dedo a lápiz o al revés: cuánto pasó desde el último evento del otro tipo.
        // Si el lápiz se apoyó enseguida pero el número es grande, el retraso viene del
        // controlador táctil (antes de llegar a la app).
        val isStylus = (0 until ev.pointerCount).any {
            val t = ev.getToolType(it)
            t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER
        }
        val prevKind = lastKindIsStylus
        if (prevKind != null && prevKind != isStylus) {
            val gap = ev.eventTime - lastKindTime
            val text = (if (isStylus) "dedo → lápiz" else "lápiz → dedo") + ": $gap ms (${actionName(action)})"
            lastSwitch = text
            log = (listOf("  ── cambio $text") + log).take(MAX_LOG)
        }
        lastKindIsStylus = isStylus
        lastKindTime = ev.eventTime
        val buttonsChanged = ev.buttonState != lastButtonState
        lastButtonState = ev.buttonState
        // Los MOVE inundarían el registro: solo se anotan si cambian los botones.
        val isMove = action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_HOVER_MOVE
        if (isMove && !buttonsChanged) return
        val tools = (0 until ev.pointerCount).joinToString(",") { toolTypeShort(ev.getToolType(it)) }
        val line = String.format(
            Locale.US, "%6d  %-22s %-14s btn=%s",
            ev.eventTime % 1_000_000, actionName(action), tools, buttonStateNames(ev.buttonState),
        )
        log = (listOf(line) + log).take(MAX_LOG)
    }

    private fun updateDevice(ev: MotionEvent) {
        val dev = ev.device ?: return
        if (devices.containsKey(dev.id)) return
        devices = devices + (dev.id to describeDevice(dev, ev.source))
    }

    private fun describeDevice(dev: InputDevice, source: Int): String {
        fun range(axis: Int): String {
            val r = dev.getMotionRange(axis, source) ?: dev.getMotionRange(axis) ?: return "no reportado"
            return String.format(Locale.US, "%.2f…%.2f (res %.3f)", r.min, r.max, r.resolution)
        }
        return buildString {
            appendLine("${dev.name}  (id ${dev.id}, fuentes 0x${Integer.toHexString(dev.sources)})")
            appendLine("  presión:     ${range(MotionEvent.AXIS_PRESSURE)}")
            appendLine("  inclinación: ${range(MotionEvent.AXIS_TILT)}")
            appendLine("  orientación: ${range(MotionEvent.AXIS_ORIENTATION)}")
            append("  distancia:   ${range(MotionEvent.AXIS_DISTANCE)}")
        }
    }

    private companion object {
        const val MAX_TRAIL = 1500
        const val MAX_LOG = 40
    }
}

fun toolTypeName(t: Int) = when (t) {
    MotionEvent.TOOL_TYPE_FINGER -> "dedo (FINGER)"
    MotionEvent.TOOL_TYPE_STYLUS -> "lápiz (STYLUS)"
    MotionEvent.TOOL_TYPE_ERASER -> "borrador (ERASER)"
    MotionEvent.TOOL_TYPE_MOUSE -> "mouse (MOUSE)"
    else -> "desconocido ($t)"
}

fun toolTypeShort(t: Int) = when (t) {
    MotionEvent.TOOL_TYPE_FINGER -> "FINGER"
    MotionEvent.TOOL_TYPE_STYLUS -> "STYLUS"
    MotionEvent.TOOL_TYPE_ERASER -> "ERASER"
    MotionEvent.TOOL_TYPE_MOUSE -> "MOUSE"
    else -> "UNKNOWN"
}

fun actionName(action: Int): String = MotionEvent.actionToString(action).removePrefix("ACTION_")

fun buttonStateNames(state: Int): String {
    if (state == 0) return "0"
    val names = listOf(
        MotionEvent.BUTTON_PRIMARY to "PRIMARY",
        MotionEvent.BUTTON_SECONDARY to "SECONDARY",
        MotionEvent.BUTTON_TERTIARY to "TERTIARY",
        MotionEvent.BUTTON_BACK to "BACK",
        MotionEvent.BUTTON_FORWARD to "FORWARD",
        MotionEvent.BUTTON_STYLUS_PRIMARY to "STYLUS_PRIMARY",
        MotionEvent.BUTTON_STYLUS_SECONDARY to "STYLUS_SECONDARY",
    ).filter { (bit, _) -> state and bit != 0 }.map { it.second }
    return "0x${Integer.toHexString(state)} ${names.joinToString("|")}"
}
