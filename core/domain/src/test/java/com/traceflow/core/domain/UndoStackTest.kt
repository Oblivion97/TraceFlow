package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UndoStackTest {
    @Test
    fun undoThenRedoReturnsSameItems() {
        val s = UndoStack<Int>()
        s.push(1)
        s.push(2)
        assertEquals(2, s.popUndo())
        assertEquals(1, s.popUndo())
        assertNull(s.popUndo())
        assertEquals(1, s.popRedo())
        assertEquals(2, s.popRedo())
        assertNull(s.popRedo())
    }

    @Test
    fun pushClearsRedo() {
        val s = UndoStack<Int>()
        s.push(1)
        s.popUndo()
        assertTrue(s.canRedo)
        s.push(2)
        assertFalse(s.canRedo)
    }

    @Test
    fun oldestItemDroppedAtLimit() {
        val s = UndoStack<Int>(limit = 3)
        (1..5).forEach(s::push)
        assertEquals(3, s.undoSize)
        assertEquals(5, s.popUndo())
        assertEquals(4, s.popUndo())
        assertEquals(3, s.popUndo())
        assertNull(s.popUndo())
    }

    @Test(expected = IllegalArgumentException::class)
    fun limitMustBePositive() {
        UndoStack<Int>(limit = 0)
    }

    @Test
    fun oldestStepsDroppedWhenOverWeight() {
        val s = UndoStack<Int>(limit = 100, maxWeight = 10, weigh = { it.toLong() })
        listOf(4, 4, 4).forEach(s::push)
        // 12 > 10, so the oldest 4 is dropped.
        assertEquals(2, s.undoSize)
        assertEquals(8L, s.weight)
    }

    @Test
    fun newestStepKeptEvenWhenItAloneIsTooHeavy() {
        val s = UndoStack<Int>(limit = 100, maxWeight = 10, weigh = { it.toLong() })
        s.push(3)
        s.push(50)
        assertEquals(1, s.undoSize)
        assertEquals(50, s.popUndo())
    }

    @Test
    fun weightCountsRedoUntilANewPushClearsIt() {
        val s = UndoStack<Int>(limit = 100, maxWeight = 100, weigh = { it.toLong() })
        s.push(5)
        s.push(7)
        s.popUndo()
        assertEquals(12L, s.weight)
        s.push(1)
        assertEquals(6L, s.weight)
        s.clear()
        assertEquals(0L, s.weight)
    }
}
