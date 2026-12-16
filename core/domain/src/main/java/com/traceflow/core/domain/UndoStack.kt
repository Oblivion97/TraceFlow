package com.traceflow.core.domain

/**
 * Bounded undo/redo history. Pushing a new item clears the redo side.
 *
 * Two bounds apply: at most [limit] steps, and at most [maxWeight] in total [weigh] (bytes of
 * pixel copies, in the editor). The oldest undo steps are dropped first; the newest step is always
 * kept even if it alone is over the weight budget, so the last action can still be undone.
 */
class UndoStack<T>(
    private val limit: Int = 100,
    private val maxWeight: Long = Long.MAX_VALUE,
    private val weigh: (T) -> Long = { 0L },
) {
    init {
        require(limit > 0) { "limit must be positive" }
        require(maxWeight >= 0) { "maxWeight must not be negative" }
    }

    private val undo = ArrayDeque<T>()
    private val redo = ArrayDeque<T>()

    val canUndo: Boolean get() = undo.isNotEmpty()
    val canRedo: Boolean get() = redo.isNotEmpty()
    val undoSize: Int get() = undo.size
    val redoSize: Int get() = redo.size

    /** Total weight currently held on both sides. */
    var weight: Long = 0L
        private set

    fun push(item: T) {
        for (r in redo) weight -= weigh(r)
        redo.clear()
        undo.addLast(item)
        weight += weigh(item)
        trim()
    }

    private fun trim() {
        while (undo.size > limit || (weight > maxWeight && undo.size > 1)) {
            weight -= weigh(undo.removeFirst())
        }
    }

    /** Returns the item to undo (now moved to the redo side), or null. */
    fun popUndo(): T? {
        val item = undo.removeLastOrNull() ?: return null
        redo.addLast(item)
        return item
    }

    /** Returns the item to redo (now moved back to the undo side), or null. */
    fun popRedo(): T? {
        val item = redo.removeLastOrNull() ?: return null
        undo.addLast(item)
        return item
    }

    fun clear() {
        undo.clear()
        redo.clear()
        weight = 0L
    }
}
