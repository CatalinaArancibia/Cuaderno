package cl.catalina.cuaderno.editor

import cl.catalina.cuaderno.ink.model.ShapeKind
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Resultado del reconocimiento: tipo de figura y su geometría (ver ShapeElement). */
class RecognizedShape(val kind: ShapeKind, val geometry: FloatArray)

/**
 * Reconoce una figura dibujada a mano a partir de sus puntos (coordenadas de página).
 *
 * Idea general:
 *  - Trazo ABIERTO: casi recto → línea; recto y con un "gancho" al final → flecha.
 *  - Trazo CERRADO: se simplifica el contorno (Ramer-Douglas-Peucker) para encontrar las
 *    esquinas. Si se ajusta bien a una elipse → elipse/círculo; si no, 3 esquinas → triángulo
 *    y 4 esquinas casi rectas → rectángulo.
 * Devuelve null si no se parece lo suficiente a nada (el trazo queda como está).
 */
object ShapeRecognizer {

    /** Tamaño mínimo (pt): evita convertir letras como "o" o "l" si se hace una pausa al escribir. */
    const val MIN_SIZE = 28f

    /** Ángulo (grados) dentro del cual una línea se endereza a horizontal o vertical. */
    const val SNAP_DEGREES = 7f

    fun recognize(xs: FloatArray, ys: FloatArray): RecognizedShape? {
        val n = xs.size
        if (n < 4) return null
        var minX = xs[0]; var maxX = xs[0]; var minY = ys[0]; var maxY = ys[0]
        for (i in 0 until n) {
            if (xs[i] < minX) minX = xs[i]
            if (xs[i] > maxX) maxX = xs[i]
            if (ys[i] < minY) minY = ys[i]
            if (ys[i] > maxY) maxY = ys[i]
        }
        val diag = hypot(maxX - minX, maxY - minY)
        if (diag < MIN_SIZE) return null
        val length = pathLength(xs, ys, 0, n - 1)
        val gap = hypot(xs[n - 1] - xs[0], ys[n - 1] - ys[0])

        if (gap > 0.2f * diag) {
            recognizeArrow(xs, ys)?.let { return it }
            if (gap / length >= 0.94f) {
                val g = snapLine(xs[0], ys[0], xs[n - 1], ys[n - 1])
                return RecognizedShape(ShapeKind.LINE, g)
            }
            return null
        }
        return recognizeClosed(xs, ys, minX, minY, maxX, maxY, diag)
    }

    // ------------------------------------------------------------------ abiertas

    private fun recognizeArrow(xs: FloatArray, ys: FloatArray): RecognizedShape? {
        val n = xs.size
        // La punta es el punto más lejano del inicio.
        var tip = 0
        var best = 0f
        for (i in 0 until n) {
            val d = hypot(xs[i] - xs[0], ys[i] - ys[0])
            if (d > best) { best = d; tip = i }
        }
        val shaft = best
        if (tip >= n - 2 || shaft < MIN_SIZE) return null
        if (shaft / pathLength(xs, ys, 0, tip) < 0.9f) return null // el cuerpo debe ser recto
        val tail = pathLength(xs, ys, tip, n - 1)
        if (tail < 0.12f * shaft || tail > 1.3f * shaft) return null
        // La cola (la punta de flecha) debe quedarse cerca de la punta y salirse de la línea del cuerpo.
        val ux = (xs[tip] - xs[0]) / shaft
        val uy = (ys[tip] - ys[0]) / shaft
        var lateral = 0f
        for (i in tip until n) {
            if (hypot(xs[i] - xs[tip], ys[i] - ys[tip]) > 0.5f * shaft) return null
            val px = xs[i] - xs[0]
            val py = ys[i] - ys[0]
            lateral = maxOf(lateral, abs(px * uy - py * ux))
        }
        if (lateral < 0.06f * shaft) return null
        return RecognizedShape(ShapeKind.ARROW, snapLine(xs[0], ys[0], xs[tip], ys[tip]))
    }

    /** Endereza la línea a horizontal o vertical si está a menos de [SNAP_DEGREES]. */
    fun snapLine(x1: Float, y1: Float, x2: Float, y2: Float): FloatArray {
        val angle = Math.toDegrees(atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())).toFloat()
        val mod = ((angle % 90f) + 90f) % 90f
        return when {
            mod < SNAP_DEGREES || mod > 90f - SNAP_DEGREES -> {
                val horizontal = abs(x2 - x1) >= abs(y2 - y1)
                if (horizontal) floatArrayOf(x1, y1, x2, y1) else floatArrayOf(x1, y1, x1, y2)
            }
            else -> floatArrayOf(x1, y1, x2, y2)
        }
    }

    // ------------------------------------------------------------------ cerradas

    private fun recognizeClosed(
        xs: FloatArray, ys: FloatArray,
        minX: Float, minY: Float, maxX: Float, maxY: Float, diag: Float,
    ): RecognizedShape? {
        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f
        val rx = ((maxX - minX) / 2f).coerceAtLeast(1f)
        val ry = ((maxY - minY) / 2f).coerceAtLeast(1f)
        // Error medio respecto de la elipse inscrita en el rectángulo que contiene el trazo.
        var err = 0f
        for (i in xs.indices) err += abs(hypot((xs[i] - cx) / rx, (ys[i] - cy) / ry) - 1f)
        err /= xs.size

        val corners = findCorners(xs, ys, diag)

        if (err < 0.09f || (corners.size >= 5 && err < 0.16f)) {
            val ratio = rx / ry
            val g = if (ratio in 0.85f..1.18f) {
                val r = (rx + ry) / 2f
                floatArrayOf(cx, cy, r, r, 0f)
            } else floatArrayOf(cx, cy, rx, ry, 0f)
            return RecognizedShape(ShapeKind.ELLIPSE, g)
        }
        return when (corners.size) {
            3 -> RecognizedShape(ShapeKind.TRIANGLE, corners.flatMap { listOf(xs[it], ys[it]) }.toFloatArray())
            4 -> regularRectangle(corners.map { xs[it] }, corners.map { ys[it] })
            else -> null
        }
    }

    /** Índices de las esquinas del contorno cerrado (en orden). */
    fun findCorners(xs: FloatArray, ys: FloatArray, diag: Float): List<Int> {
        val n = xs.size
        val eps = 0.07f * diag
        // Se parte el contorno en dos mitades por el punto más lejano del inicio.
        var far = 0
        var best = 0f
        for (i in 0 until n) {
            val d = hypot(xs[i] - xs[0], ys[i] - ys[0])
            if (d > best) { best = d; far = i }
        }
        val keep = sortedSetOf(0, far)
        rdp(xs, ys, 0, far, eps, keep)
        rdp(xs, ys, far, n - 1, eps, keep)
        val v = keep.toMutableList()
        // El último punto coincide (casi) con el primero en una figura cerrada.
        if (v.size > 1 && hypot(xs[v.last()] - xs[0], ys[v.last()] - ys[0]) < 0.15f * diag) v.removeAt(v.size - 1)

        // Quitar vértices "planos" (ángulo casi llano) y vértices demasiado juntos.
        var changed = true
        while (changed && v.size > 3) {
            changed = false
            for (k in v.indices) {
                val a = v[(k - 1 + v.size) % v.size]
                val b = v[k]
                val c = v[(k + 1) % v.size]
                val tooClose = hypot(xs[b] - xs[a], ys[b] - ys[a]) < 0.12f * diag
                if (tooClose || turnDegrees(xs, ys, a, b, c) < 30f) {
                    v.removeAt(k)
                    changed = true
                    break
                }
            }
        }
        return v
    }

    /** Cuánto gira el contorno en b (0° = sigue recto). */
    private fun turnDegrees(xs: FloatArray, ys: FloatArray, a: Int, b: Int, c: Int): Float {
        val a1 = atan2(ys[b] - ys[a], xs[b] - xs[a])
        val a2 = atan2(ys[c] - ys[b], xs[c] - xs[b])
        var d = Math.toDegrees((a2 - a1).toDouble()).toFloat()
        while (d > 180f) d -= 360f
        while (d < -180f) d += 360f
        return abs(d)
    }

    private fun rdp(xs: FloatArray, ys: FloatArray, from: Int, to: Int, eps: Float, keep: MutableSet<Int>) {
        if (to <= from + 1) return
        var idx = -1
        var maxD = 0f
        val ax = xs[from]; val ay = ys[from]; val bx = xs[to]; val by = ys[to]
        for (i in from + 1 until to) {
            val d = Geometry.pointSegmentDistSq(xs[i], ys[i], ax, ay, bx, by)
            if (d > maxD) { maxD = d; idx = i }
        }
        if (idx >= 0 && maxD > eps * eps) {
            keep += idx
            rdp(xs, ys, from, idx, eps, keep)
            rdp(xs, ys, idx, to, eps, keep)
        }
    }

    /**
     * Convierte 4 esquinas aproximadas en un rectángulo perfecto: toma la orientación promedio
     * de los lados (enderezada si está cerca de 0°) y el rectángulo mínimo con esa orientación.
     */
    private fun regularRectangle(cx: List<Float>, cy: List<Float>): RecognizedShape? {
        // Los 4 ángulos interiores deben ser cercanos a 90°.
        for (k in 0 until 4) {
            val a = (k + 3) % 4; val b = k; val c = (k + 1) % 4
            val v1x = cx[a] - cx[b]; val v1y = cy[a] - cy[b]
            val v2x = cx[c] - cx[b]; val v2y = cy[c] - cy[b]
            val cos = (v1x * v2x + v1y * v2y) / (hypot(v1x, v1y) * hypot(v2x, v2y)).coerceAtLeast(1e-3f)
            if (abs(cos) > 0.42f) return null // fuera de 90° ± 25°
        }
        // Orientación promedio de los lados, plegada a (-45°, 45°].
        var sumSin = 0.0
        var sumCos = 0.0
        for (k in 0 until 4) {
            val j = (k + 1) % 4
            val ang = atan2((cy[j] - cy[k]).toDouble(), (cx[j] - cx[k]).toDouble())
            sumSin += sin(4 * ang); sumCos += cos(4 * ang)
        }
        var theta = atan2(sumSin, sumCos) / 4
        if (abs(Math.toDegrees(theta)) < 10) theta = 0.0
        val c = cos(theta).toFloat()
        val s = sin(theta).toFloat()
        var minU = Float.MAX_VALUE; var maxU = -Float.MAX_VALUE
        var minV = Float.MAX_VALUE; var maxV = -Float.MAX_VALUE
        for (k in 0 until 4) {
            val u = cx[k] * c + cy[k] * s
            val v = -cx[k] * s + cy[k] * c
            minU = minOf(minU, u); maxU = maxOf(maxU, u)
            minV = minOf(minV, v); maxV = maxOf(maxV, v)
        }
        fun back(u: Float, v: Float) = listOf(u * c - v * s, u * s + v * c)
        val g = (back(minU, minV) + back(maxU, minV) + back(maxU, maxV) + back(minU, maxV)).toFloatArray()
        return RecognizedShape(ShapeKind.RECTANGLE, g)
    }

    private fun pathLength(xs: FloatArray, ys: FloatArray, from: Int, to: Int): Float {
        var len = 0f
        for (i in from + 1..to) len += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
        return len.coerceAtLeast(1e-3f)
    }
}
