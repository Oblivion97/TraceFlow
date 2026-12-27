package com.traceflow.feature.canvas

import org.junit.Assert.assertFalse
import org.robolectric.shadows.ShadowLooper

/**
 * Closes the drawing and waits until its save has finished. Saves hold a process-wide lock and copy
 * pixels on the main thread; Robolectric drops the main queue between tests, so a save left running
 * would keep the lock for ever and hang every later save in the same JVM.
 */
internal fun EditorViewModel.closeAndWait(timeoutMs: Long = 10_000) {
    close()
    val end = System.currentTimeMillis() + timeoutMs
    ShadowLooper.idleMainLooper()
    while (state.value.open && System.currentTimeMillis() < end) {
        Thread.sleep(5)
        ShadowLooper.idleMainLooper()
    }
    assertFalse("the drawing closes once it is saved", state.value.open)
}
