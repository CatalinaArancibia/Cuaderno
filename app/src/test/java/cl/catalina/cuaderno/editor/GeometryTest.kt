package cl.catalina.cuaderno.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeometryTest {

    @Test
    fun pointToSegmentDistance() {
        assertEquals(4f, Geometry.pointSegmentDistSq(1f, 2f, 0f, 0f, 10f, 0f), 1e-4f)
        // Más allá del extremo: distancia al extremo
        assertEquals(25f, Geometry.pointSegmentDistSq(13f, 4f, 0f, 0f, 10f, 0f), 1e-4f)
    }

    @Test
    fun crossingSegmentsHaveZeroDistance() {
        assertTrue(Geometry.segmentsIntersect(0f, 0f, 10f, 10f, 0f, 10f, 10f, 0f))
        assertEquals(0f, Geometry.segmentSegmentDistSq(0f, 0f, 10f, 10f, 0f, 10f, 10f, 0f), 0f)
    }

    @Test
    fun parallelSegmentsDistance() {
        assertFalse(Geometry.segmentsIntersect(0f, 0f, 10f, 0f, 0f, 3f, 10f, 3f))
        assertEquals(9f, Geometry.segmentSegmentDistSq(0f, 0f, 10f, 0f, 0f, 3f, 10f, 3f), 1e-4f)
    }

    @Test
    fun pointInPolygon() {
        val square = floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, 0f, 10f)
        assertTrue(Geometry.pointInPolygon(5f, 5f, square))
        assertFalse(Geometry.pointInPolygon(15f, 5f, square))
        // Polígono en forma de "U": el hueco del medio queda fuera
        val u = floatArrayOf(0f, 0f, 3f, 0f, 3f, 7f, 7f, 7f, 7f, 0f, 10f, 0f, 10f, 10f, 0f, 10f)
        assertFalse(Geometry.pointInPolygon(5f, 3f, u))
        assertTrue(Geometry.pointInPolygon(5f, 9f, u))
    }
}
