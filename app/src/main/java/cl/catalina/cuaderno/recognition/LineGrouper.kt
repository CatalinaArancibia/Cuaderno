package cl.catalina.cuaderno.recognition

import kotlin.math.max
import kotlin.math.min

/** Rectángulo simple en Kotlin puro (para poder probar sin Android). */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val height get() = bottom - top
    val centerY get() = (top + bottom) / 2f
    fun union(o: Box) = Box(min(left, o.left), min(top, o.top), max(right, o.right), max(bottom, o.bottom))
}

/**
 * Agrupa trazos en líneas de escritura según su posición y el orden en que se escribieron.
 *
 * Los trazos llegan en el orden en que se escribieron. Cada uno se suma a la línea cuyo centro
 * vertical esté más cerca (si está a menos de ~0,75 alturas de letra y no muy lejos en horizontal);
 * si no, empieza una línea nueva. Así los puntos de las íes y las tildes se quedan con su línea.
 * Devuelve índices de los trazos, con las líneas ordenadas de arriba hacia abajo.
 */
object LineGrouper {

    private class Line(var box: Box, val members: MutableList<Int>, val heights: MutableList<Float>) {
        /** Altura típica de letra en la línea (mediana de los trazos "grandes"). */
        fun letterHeight(): Float {
            val sorted = heights.sorted()
            return sorted[sorted.size / 2].coerceAtLeast(MIN_LETTER)
        }
        /** Centro de la banda de escritura (sin dejar que tildes o colas lo muevan mucho). */
        var bandCenter = box.centerY
    }

    fun group(boxes: List<Box>): List<List<Int>> {
        val lines = ArrayList<Line>()
        for ((i, b) in boxes.withIndex()) {
            val small = b.height < MIN_LETTER
            var best: Line? = null
            var bestDist = Float.MAX_VALUE
            for (l in lines) {
                val h = l.letterHeight()
                val dy = kotlin.math.abs(b.centerY - l.bandCenter)
                // Un trazo pequeño (punto, tilde) puede quedar algo más arriba de la línea.
                val maxDy = if (small) h * 1.1f else h * 0.75f
                val gapX = max(0f, max(b.left - l.box.right, l.box.left - b.right))
                if (dy <= maxDy && gapX <= h * MAX_GAP_LETTERS && dy < bestDist) {
                    best = l
                    bestDist = dy
                }
            }
            if (best == null) {
                lines += Line(b, mutableListOf(i), mutableListOf(max(b.height, MIN_LETTER)))
            } else {
                best.members += i
                best.box = best.box.union(b)
                if (!small) {
                    best.heights += b.height
                    // Promedio móvil del centro, con más peso a lo ya acumulado.
                    best.bandCenter += (b.centerY - best.bandCenter) / best.heights.size
                }
            }
        }
        return lines.sortedBy { it.box.top }.map { it.members }
    }

    private const val MIN_LETTER = 6f
    /** Separación horizontal máxima (en alturas de letra) para seguir en la misma línea. */
    private const val MAX_GAP_LETTERS = 4f
}
