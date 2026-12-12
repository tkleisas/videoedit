package com.tkleisas.videoedit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class UndoStackLimitTest {

    @Test
    fun history_is_bounded_and_drops_oldest_entries() {
        val stack = UndoStack<Int>(limit = 3)
        stack.record(1)
        stack.record(2)
        stack.record(3)
        stack.record(4)
        stack.record(5)

        assertEquals(5, stack.undo(6))
        assertEquals(4, stack.undo(5))
        assertEquals(3, stack.undo(4))
        assertNull(stack.undo(3))
        assertFalse(stack.canUndo)
        assertEquals(4, stack.redo(3))
    }

    @Test
    fun clear_removes_both_branches() {
        val stack = UndoStack<String>()
        stack.record("a")
        stack.record("b")
        stack.undo("c")
        stack.clear()
        assertFalse(stack.canUndo)
        assertFalse(stack.canRedo)
    }
}
