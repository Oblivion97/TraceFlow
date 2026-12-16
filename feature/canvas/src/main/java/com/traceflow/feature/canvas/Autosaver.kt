package com.traceflow.feature.canvas

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Saves a while after the last edit, and at least every [maxWaitMs] while edits keep coming (so
 * drawing without pauses is still saved). Each edit restarts the quiet countdown, but a save that has
 * already started is never cancelled: cancelling it half-way used to surface as a false "Save failed"
 * when the user kept drawing during a long save.
 */
class Autosaver(
    private val scope: CoroutineScope,
    private val delayMs: () -> Long,
    private val maxWaitMs: () -> Long = { DEFAULT_MAX_WAIT_MS },
    private val save: suspend () -> Unit,
) {
    private var pending: Job? = null
    private var deadline: Job? = null

    /** Restarts the quiet countdown and, for the first unsaved edit, starts the max-wait clock. */
    fun schedule() {
        pending?.cancel()
        pending =
            scope.launch {
                delay(delayMs())
                runSave()
            }
        if (deadline == null) {
            deadline =
                scope.launch {
                    delay(maxOf(maxWaitMs(), delayMs()))
                    runSave()
                }
        }
    }

    /** Drops countdowns that haven't fired yet (e.g. the caller is about to save anyway). */
    fun cancelPending() {
        pending?.cancel()
        deadline?.cancel()
        deadline = null
    }

    private suspend fun runSave() {
        // Whichever timer fires first saves; the other is no longer needed.
        val me = coroutineContext[Job]
        if (pending !== me) pending?.cancel()
        if (deadline !== me) deadline?.cancel()
        deadline = null
        withContext(NonCancellable) { save() }
    }

    companion object {
        const val DEFAULT_MAX_WAIT_MS = 30_000L
    }
}
