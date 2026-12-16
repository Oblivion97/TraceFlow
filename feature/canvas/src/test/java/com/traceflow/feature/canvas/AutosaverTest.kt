package com.traceflow.feature.canvas

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AutosaverTest {
    @Test
    fun `saves once after the last of several quick edits`() =
        runTest {
            var saves = 0
            val a = Autosaver(this, { 1_000 }) { saves++ }
            repeat(5) {
                a.schedule()
                advanceTimeBy(500)
            }
            assertEquals(0, saves)
            advanceTimeBy(600)
            runCurrent()
            assertEquals(1, saves)
        }

    @Test
    fun `an edit during a save does not cancel it`() =
        runTest {
            val writing = CompletableDeferred<Unit>()
            var started = 0
            var finished = 0
            val a =
                Autosaver(this, { 1_000 }) {
                    started++
                    if (started == 1) writing.await() // a long save, still writing to disk
                    finished++
                }
            a.schedule()
            advanceTimeBy(1_100)
            runCurrent()
            assertEquals(1, started)
            a.schedule() // the user draws another stroke mid-save
            writing.complete(Unit)
            runCurrent()
            assertEquals("first save completed, not cancelled", 1, finished)
            advanceTimeBy(1_100)
            runCurrent()
            assertEquals("the new edit is saved too", 2, finished)
        }

    @Test
    fun `cancelPending drops a countdown that has not fired`() =
        runTest {
            var saves = 0
            val a = Autosaver(this, { 1_000 }) { saves++ }
            a.schedule()
            advanceTimeBy(500)
            a.cancelPending()
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(0, saves)
        }

    @Test
    fun `drawing without pauses still saves at least every max wait`() =
        runTest {
            var saves = 0
            val a = Autosaver(this, { 1_000 }, { 5_000 }) { saves++ }
            // An edit every half second for 12 s: the quiet countdown never completes.
            repeat(24) {
                a.schedule()
                advanceTimeBy(500)
                runCurrent()
            }
            assertEquals("saved at 5 s and 10 s while drawing", 2, saves)
        }
}
