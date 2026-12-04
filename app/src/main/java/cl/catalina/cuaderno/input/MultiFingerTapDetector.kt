package cl.catalina.cuaderno.input

import android.view.MotionEvent

/**
 * Detecta un toque rápido con 2 o 3 dedos (sin arrastrar): 2 = deshacer, 3 = rehacer.
 *
 * Solo cuenta los dedos: el lápiz y los contactos marcados como palma ([isPalm]) se ignoran,
 * así una palma apoyada (o que el controlador táctil retiene unos segundos) no impide el gesto.
 * El gesto termina cuando se levantan todos los dedos que participaron.
 *
 * Para no confundirse con el zoom/desplazamiento de dos dedos, se descarta si:
 *  - algún dedo se mueve más de [slopPx],
 *  - dura más de [MAX_DURATION_MS] desde el primer dedo hasta que se levanta el último,
 *  - el rechazo de palma está bloqueando los dedos (lápiz tocando o cerca).
 */
class MultiFingerTapDetector(
    private val slopPx: Float,
    private val isPalm: (pointerId: Int) -> Boolean = { false },
    private val onTap: (fingers: Int) -> Unit,
) {
    private var invalid = false
    private var maxFingers = 0
    private var downTime = 0L
    private val startX = HashMap<Int, Float>()
    private val startY = HashMap<Int, Float>()
    /** Dedos (no palma) que siguen en la pantalla en el gesto actual. */
    private val down = HashSet<Int>()

    private fun isFinger(ev: MotionEvent, i: Int) =
        ev.getToolType(i) == MotionEvent.TOOL_TYPE_FINGER && !isPalm(ev.getPointerId(i))

    fun onTouchEvent(ev: MotionEvent, fingersBlocked: Boolean) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = ev.actionIndex
                if (ev.actionMasked == MotionEvent.ACTION_DOWN) reset()
                if (!isFinger(ev, i)) {
                    if (PalmRejection.isStylusTool(ev.getToolType(i))) invalid = true
                } else {
                    if (down.isEmpty()) { reset(); downTime = ev.eventTime }
                    val id = ev.getPointerId(i)
                    down += id
                    startX[id] = ev.getX(i)
                    startY[id] = ev.getY(i)
                    maxFingers = maxOf(maxFingers, down.size)
                }
            }

            MotionEvent.ACTION_MOVE -> if (!invalid) {
                for (i in 0 until ev.pointerCount) {
                    val id = ev.getPointerId(i)
                    if (id !in down) continue
                    val sx = startX[id] ?: continue
                    val sy = startY[id] ?: continue
                    val dx = ev.getX(i) - sx
                    val dy = ev.getY(i) - sy
                    if (dx * dx + dy * dy > slopPx * slopPx) { invalid = true; break }
                }
            }

            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                val id = ev.getPointerId(ev.actionIndex)
                if (down.remove(id) && down.isEmpty()) {
                    if (!invalid && maxFingers in 2..3 && ev.eventTime - downTime <= MAX_DURATION_MS) onTap(maxFingers)
                    reset()
                }
                if (ev.actionMasked == MotionEvent.ACTION_UP) reset()
            }

            MotionEvent.ACTION_CANCEL -> reset()
        }
        if (down.isNotEmpty()) {
            if (fingersBlocked || ev.eventTime - downTime > MAX_DURATION_MS) invalid = true
            // Un dedo del gesto que pasó a ser palma lo anula.
            if (down.any { isPalm(it) }) invalid = true
        }
    }

    private fun reset() {
        invalid = false
        maxFingers = 0
        down.clear()
        startX.clear()
        startY.clear()
    }

    private companion object {
        const val MAX_DURATION_MS = 350L
    }
}

