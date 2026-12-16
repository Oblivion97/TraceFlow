package com.traceflow.feature.canvas

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import com.traceflow.ui.glass.Backdrop
import com.traceflow.ui.glass.LocalScreenBackdrop
import com.traceflow.ui.glass.PublishScreenBackdrop
import com.traceflow.ui.glass.ScreenBackdrop
import com.traceflow.ui.glass.rememberBackdrop
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Messages drawn above every screen bend whichever screen is showing (and frost when none is). */
@RunWith(RobolectricTestRunner::class)
class ScreenBackdropTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the shown screen's backdrop is published and handed over on a screen change`() {
        val slot = ScreenBackdrop()
        var screen by mutableIntStateOf(1)
        val seen = arrayOfNulls<Backdrop>(3)
        compose.setContent {
            CompositionLocalProvider(LocalScreenBackdrop provides slot) {
                when (screen) {
                    1 -> rememberBackdrop().also { seen[1] = it; PublishScreenBackdrop(it) }
                    2 -> rememberBackdrop().also { seen[2] = it; PublishScreenBackdrop(it) }
                    else -> {}
                }
            }
        }
        compose.waitForIdle()
        assertSame(seen[1], slot.current)

        screen = 2
        compose.waitForIdle()
        assertSame(seen[2], slot.current)

        screen = 0
        compose.waitForIdle()
        assertNull(slot.current)
    }
}
