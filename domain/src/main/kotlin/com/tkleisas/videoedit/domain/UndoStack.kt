package com.tkleisas.videoedit.domain

/**
 * Snapshot undo/redo. Projects are immutable, so storing whole project values
 * is cheap and avoids an error-prone inverse-command implementation.
 */
class UndoStack<T>(private val limit: Int = 100) {

    private val undo = ArrayDeque<T>()
    private val redo = ArrayDeque<T>()

    val canUndo: Boolean get() = undo.isNotEmpty()
    val canRedo: Boolean get() = redo.isNotEmpty()

    /** Record the state before an edit. Clears the redo branch. */
    fun record(snapshot: T) {
        undo.addLast(snapshot)
        while (undo.size > limit) undo.removeFirst()
        redo.clear()
    }

    fun undo(current: T): T? {
        val previous = undo.removeLastOrNull() ?: return null
        redo.addLast(current)
        while (redo.size > limit) redo.removeFirst()
        return previous
    }

    fun redo(current: T): T? {
        val next = redo.removeLastOrNull() ?: return null
        undo.addLast(current)
        while (undo.size > limit) undo.removeFirst()
        return next
    }

    fun clear() {
        undo.clear()
        redo.clear()
    }
}
