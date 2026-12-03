package cl.catalina.cuaderno.recognition

import org.junit.Assert.assertEquals
import org.junit.Test

class LineGrouperTest {

    /** Una "letra" de 20 pt de alto en la columna [col] de la línea [row]. */
    private fun letter(row: Int, col: Int) = Box(col * 14f, row * 40f, col * 14f + 12f, row * 40f + 20f)

    @Test
    fun twoLinesWrittenInOrder() {
        val boxes = (0 until 5).map { letter(0, it) } + (0 until 4).map { letter(1, it) }
        assertEquals(listOf((0 until 5).toList(), (5 until 9).toList()), LineGrouper.group(boxes))
    }

    @Test
    fun accentStaysWithItsLine() {
        val boxes = listOf(letter(0, 0), letter(0, 1), Box(15f, -6f, 19f, -1f), letter(0, 2))
        assertEquals(listOf(listOf(0, 1, 2, 3)), LineGrouper.group(boxes))
    }

    @Test
    fun linesAreSortedTopToBottom() {
        // Se escribe primero la línea de abajo.
        val boxes = listOf(letter(1, 0), letter(1, 1), letter(0, 0))
        assertEquals(listOf(listOf(2), listOf(0, 1)), LineGrouper.group(boxes))
    }

    @Test
    fun farAwayWordOnSameHeightIsSeparate() {
        val boxes = listOf(letter(0, 0), letter(0, 1), Box(400f, 0f, 412f, 20f))
        assertEquals(2, LineGrouper.group(boxes).size)
    }
}
