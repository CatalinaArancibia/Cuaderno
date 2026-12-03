package cl.catalina.cuaderno.data

import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.LineStyle
import cl.catalina.cuaderno.ink.model.ShapeElement
import cl.catalina.cuaderno.ink.model.ShapeKind
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.StrokePoint
import cl.catalina.cuaderno.ink.model.StrokeStyle
import cl.catalina.cuaderno.ink.model.TextElement
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ElementCodecTest {

    @Test
    fun strokeSurvivesRoundTrip() {
        val points = List(50) { i ->
            StrokePoint(i * 1.5f, 100f - i, i / 50f, i * 7L, 0.3f, -1.2f)
        }
        val original = Stroke(StrokeStyle(InkTool.FOUNTAIN, 0xFF1A237E.toInt(), 3.5f, 33f), points)
        val decoded = ElementCodec.decodeStroke(original.id, ElementCodec.encodeStroke(original))
        assertEquals(original.id, decoded.id)
        assertEquals(original.style, decoded.style)
        assertEquals(original.points, decoded.points)
    }

    @Test
    fun idsAreStrictlyIncreasing() {
        var prev = Ids.next()
        repeat(10_000) {
            val n = Ids.next()
            assertTrue(n > prev)
            prev = n
        }
    }

    @Test
    fun shapeSurvivesRoundTrip() {
        val original = ShapeElement(
            ShapeKind.RECTANGLE, floatArrayOf(10f, 10f, 90f, 10f, 90f, 60f, 10f, 60f),
            color = 0xFFD32F2F.toInt(), width = 2f, lineStyle = LineStyle.DASHED,
            highlighter = true, fillColor = 0x5500FF00,
        )
        val decoded = ElementCodec.decode(original.id, ElementCodec.typeOf(original), ElementCodec.encode(original)) as ShapeElement
        assertEquals(original.kind, decoded.kind)
        assertArrayEquals(original.geometry, decoded.geometry, 0f)
        assertEquals(original.color, decoded.color)
        assertEquals(original.lineStyle, decoded.lineStyle)
        assertEquals(original.highlighter, decoded.highlighter)
        assertEquals(original.fillColor, decoded.fillColor)
    }

    @Test
    fun textSurvivesRoundTrip() {
        val original = TextElement("Hola, señora\nsegunda línea ✓", "dancing_script", 18.5f, 0xFF1A237E.toInt(), 40f, 120f, 12f)
        val decoded = ElementCodec.decode(original.id, ElementCodec.typeOf(original), ElementCodec.encode(original)) as TextElement
        assertEquals(original.text, decoded.text)
        assertEquals(original.font, decoded.font)
        assertEquals(original.size, decoded.size, 0f)
        assertEquals(original.color, decoded.color)
        assertEquals(original.x, decoded.x, 0f)
        assertEquals(original.y, decoded.y, 0f)
        assertEquals(original.rotation, decoded.rotation, 0f)
    }
}
