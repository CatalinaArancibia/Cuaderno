package cl.catalina.cuaderno.editor

/**
 * Historial de deshacer/rehacer basado en "fotos" del estado completo de una página.
 *
 * Como los elementos son inmutables, cada foto es solo una lista de referencias (8 bytes por
 * elemento): 200 pasos de una página con 1.000 trazos ocupan ~1,6 MB. La ventaja es que
 * TODA acción (trazo, borrado, mover, cambiar color, convertir a texto, pegar...) se deshace
 * igual, sin escribir código de "deshacer" para cada una.
 */
class UndoHistory<T>(initial: T, private val limit: Int = 200) {

    var current: T = initial
        private set

    private val undoStack = ArrayDeque<T>()
    private val redoStack = ArrayDeque<T>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** Registra un nuevo estado. Borra lo que se podía rehacer, como en cualquier editor. */
    fun push(newState: T) {
        undoStack.addLast(current)
        if (undoStack.size > limit) undoStack.removeFirst()
        redoStack.clear()
        current = newState
    }

    fun undo(): Boolean {
        val previous = undoStack.removeLastOrNull() ?: return false
        redoStack.addLast(current)
        current = previous
        return true
    }

    fun redo(): Boolean {
        val next = redoStack.removeLastOrNull() ?: return false
        undoStack.addLast(current)
        current = next
        return true
    }
}
