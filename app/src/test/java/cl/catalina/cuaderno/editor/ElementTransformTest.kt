package cl.catalina.cuaderno.editor

import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.ShapeElement
import cl.catalina.cuaderno.ink.model.ShapeKind
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.StrokePoint
import cl.catalina.cuaderno.ink.model.StrokeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ElementTransformTest {

    private fun stroke() = Stroke(
        StrokeStyle(InkTool.BALLPOINT, 0, 2f),
        listOf(StrokePoint(10f, 10f, 0.5f, 0, 0f, 0f), StrokePoint(20f, 10f, 0.5f, 8, 0f, 0f)),
    )

    @Test
    fun rotate90AroundOrigin() {
        val t = Affine.rotate(90f, 0f, 0f)
        // En pantalla (Y hacia abajo) un giro horario lleva el eje X positivo al eje Y positivo.
        assertEquals(0f, t.mapX(10f, 0f), 1e-4f)
        assertEquals(10f, t.mapY(10f, 0f), 1e-4f)
    }

    @Test
    fun scaleKeepsPivotFixedAndScalesWidth() {
        val s = stroke()
        val out = ElementTransform.apply(s, Affine.scale(2f, 10f, 10f)) as Stroke
        assertEquals(10f, out.points[0].x, 1e-4f)
        assertEquals(30f, out.points[1].x, 1e-4f)
        assertEquals(4f, out.style.width, 1e-4f)
        assertEquals(s.id, out.id) // mismo elemento
    }

    @Test
    fun copyGetsNewIdAndOffset() {
        val s = stroke()
        val c = ElementTransform.copy(s, 12f, 12f) as Stroke
        assertNotEquals(s.id, c.id)
        assertEquals(22f, c.points[0].x, 1e-4f)
    }

    @Test
    fun ellipseRotationAccumulates() {
        val e = ShapeElement(ShapeKind.ELLIPSE, floatArrayOf(50f, 50f, 20f, 10f, 0f), 0, 1f)
        val out = ElementTransform.apply(e, Affine.rotate(30f, 50f, 50f)) as ShapeElement
        assertEquals(30f, out.geometry[4], 1e-4f)
        assertEquals(50f, out.geometry[0], 1e-3f)
    }
}
