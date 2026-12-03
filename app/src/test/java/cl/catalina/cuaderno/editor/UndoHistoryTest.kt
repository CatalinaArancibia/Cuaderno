package cl.catalina.cuaderno.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UndoHistoryTest {

    @Test
    fun undoAndRedoRestoreStates() {
        val h = UndoHistory(0)
        h.push(1); h.push(2)
        assertTrue(h.undo()); assertEquals(1, h.current)
        assertTrue(h.undo()); assertEquals(0, h.current)
        assertFalse(h.undo())
        assertTrue(h.redo()); assertEquals(1, h.current)
    }

    @Test
    fun newActionClearsRedo() {
        val h = UndoHistory(0)
        h.push(1); h.undo(); h.push(5)
        assertFalse(h.canRedo)
        assertEquals(5, h.current)
    }

    @Test
    fun keepsAtLeastHundredSteps() {
        val h = UndoHistory(0, limit = 200)
        repeat(300) { h.push(it + 1) }
        var steps = 0
        while (h.undo()) steps++
        assertEquals(200, steps)
        assertEquals(100, h.current) // 300 - 200
    }
}
