package cl.catalina.cuaderno.editor

import cl.catalina.cuaderno.ink.model.ShapeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Test

/** Pruebas con figuras sintéticas "temblorosas", como dibujadas a mano. */
class ShapeRecognizerTest {

    private val rnd = Random(42)
    private fun jitter(amount: Float) = (rnd.nextFloat() - 0.5f) * 2 * amount

    /** Recorre los vértices [poly] (cerrando o no) con muchos puntos y temblor. */
    private fun polyline(poly: List<Pair<Float, Float>>, closed: Boolean, steps: Int = 25, noise: Float = 1.5f): Pair<FloatArray, FloatArray> {
        val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
        val pts = if (closed) poly + poly.first() else poly
        for (k in 0 until pts.size - 1) {
            val (x1, y1) = pts[k]; val (x2, y2) = pts[k + 1]
            for (i in 0 until steps) {
                val t = i / steps.toFloat()
                xs += x1 + (x2 - x1) * t + jitter(noise)
                ys += y1 + (y2 - y1) * t + jitter(noise)
            }
        }
        xs += pts.last().first; ys += pts.last().second
        return xs.toFloatArray() to ys.toFloatArray()
    }

    private fun recognize(p: Pair<FloatArray, FloatArray>) = ShapeRecognizer.recognize(p.first, p.second)

    @Test
    fun circle() {
        val xs = FloatArray(80); val ys = FloatArray(80)
        for (i in 0 until 80) {
            val t = 2 * PI * i / 79
            xs[i] = 200f + 60f * cos(t).toFloat() + jitter(2f)
            ys[i] = 300f + 58f * sin(t).toFloat() + jitter(2f)
        }
        val r = ShapeRecognizer.recognize(xs, ys)!!
        assertEquals(ShapeKind.ELLIPSE, r.kind)
        assertEquals(r.geometry[2], r.geometry[3], 0.01f) // círculo: radios iguales
    }

    @Test
    fun flatEllipse() {
        val xs = FloatArray(80); val ys = FloatArray(80)
        for (i in 0 until 80) {
            val t = 2 * PI * i / 79
            xs[i] = 200f + 120f * cos(t).toFloat() + jitter(2f)
            ys[i] = 300f + 50f * sin(t).toFloat() + jitter(2f)
        }
        assertEquals(ShapeKind.ELLIPSE, ShapeRecognizer.recognize(xs, ys)!!.kind)
    }

    @Test
    fun rectangleStartingMidEdge() {
        val r = recognize(polyline(listOf(150f to 100f, 250f to 100f, 250f to 180f, 50f to 180f, 50f to 100f), closed = true))!!
        assertEquals(ShapeKind.RECTANGLE, r.kind)
        // Enderezado: los lados quedan horizontales
        assertEquals(r.geometry[1], r.geometry[3], 0.01f)
    }

    @Test
    fun triangle() {
        val r = recognize(polyline(listOf(100f to 300f, 200f to 120f, 300f to 300f), closed = true))!!
        assertEquals(ShapeKind.TRIANGLE, r.kind)
    }

    @Test
    fun nearlyHorizontalLineIsSnapped() {
        val r = recognize(polyline(listOf(50f to 200f, 300f to 212f), closed = false, steps = 60))!!
        assertEquals(ShapeKind.LINE, r.kind)
        assertEquals(r.geometry[1], r.geometry[3], 0f)
    }

    @Test
    fun arrow() {
        // Cuerpo hacia la derecha y luego una barba de la punta.
        val r = recognize(polyline(listOf(50f to 200f, 250f to 200f, 225f to 180f), closed = false, steps = 40, noise = 1f))!!
        assertEquals(ShapeKind.ARROW, r.kind)
        assertEquals(250f, r.geometry[2], 3f)
    }

    @Test
    fun smallScribbleIsIgnored() {
        assertNull(recognize(polyline(listOf(10f to 10f, 20f to 10f, 20f to 20f), closed = true, noise = 0.3f)))
    }

    @Test
    fun zigzagIsNotAShape() {
        assertNull(recognize(polyline(listOf(50f to 100f, 100f to 200f, 150f to 100f, 200f to 200f, 250f to 100f), closed = false)))
    }
}
