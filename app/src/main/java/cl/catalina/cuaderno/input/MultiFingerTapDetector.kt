package cl.catalina.cuaderno.input

import android.view.MotionEvent

/**
 * Detecta un toque rápido con 2 o 3 dedos (sin arrastrar): 2 = deshacer, 3 = rehacer.
 *
 * Para no confundirse con el zoom/desplazamiento de dos dedos (Fase 3), el gesto se descarta si:
 *  - algún dedo se mueve más de [slopPx],
 *  - dura más de [MAX_DURATION_MS] desde el primer dedo hasta que se levanta el último,
 *  - participa el lápiz o el rechazo de palma está bloqueando los dedos.
 */
class MultiFingerTapDetector(
    private val slopPx: Float,
    private val onTap: (fingers: Int) -> Unit,
) {
    private var tracking = false
    private var invalid = false
    private var maxPointers = 0
    private var downTime = 0L
    private val startX = HashMap<Int, Float>()
    private val startY = HashMap<Int, Float>()

    fun onTouchEvent(ev: MotionEvent, fingersBlocked: Boolean) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tracking = true
                invalid = false
                maxPointers = 1
                downTime = ev.eventTime
                startX.clear()
                startY.clear()
                remember(ev, ev.actionIndex)
            }

            MotionEvent.ACTION_POINTER_DOWN -> if (tracking) {
                maxPointers = maxOf(maxPointers, ev.pointerCount)
                remember(ev, ev.actionIndex)
            }

            MotionEvent.ACTION_MOVE -> if (tracking && !invalid) {
                for (i in 0 until ev.pointerCount) {
                    val id = ev.getPointerId(i)
                    val sx = startX[id] ?: continue
                    val sy = startY[id] ?: continue
                    val dx = ev.getX(i) - sx
                    val dy = ev.getY(i) - sy
                    if (dx * dx + dy * dy > slopPx * slopPx) {
                        invalid = true
                        break
                    }
                }
            }

            MotionEvent.ACTION_UP -> {
                if (tracking && !invalid && maxPointers in 2..3 &&
                    ev.eventTime - downTime <= MAX_DURATION_MS
                ) {
                    onTap(maxPointers)
                }
                tracking = false
            }

            MotionEvent.ACTION_CANCEL -> tracking = false
        }
        if (tracking) {
            if (fingersBlocked || ev.eventTime - downTime > MAX_DURATION_MS) invalid = true
            for (i in 0 until ev.pointerCount) {
                if (ev.getToolType(i) != MotionEvent.TOOL_TYPE_FINGER) invalid = true
            }
        }
    }

    private fun remember(ev: MotionEvent, index: Int) {
        val id = ev.getPointerId(index)
        startX[id] = ev.getX(index)
        startY[id] = ev.getY(index)
    }

    private companion object {
        const val MAX_DURATION_MS = 350L
    }
}
