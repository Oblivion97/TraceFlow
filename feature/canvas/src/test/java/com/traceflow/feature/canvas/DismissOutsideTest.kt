package com.traceflow.feature.canvas

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The brush panel closes when the user taps outside it, without that tap reaching what's underneath. */
@RunWith(RobolectricTestRunner::class)
class DismissOutsideTest {
    @get:Rule
    val compose = createComposeRule()

    private var open by mutableStateOf(true)
    private var canvasTaps by mutableIntStateOf(0)
    private var panelTaps by mutableIntStateOf(0)

    private fun setUp() {
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().testTag("canvas").clickable { canvasTaps++ })
                DismissOutside(open) { open = false }
                if (open) {
                    Box(
                        Modifier.align(Alignment.BottomStart).size(80.dp).testTag("panel")
                            .clickable { panelTaps++ },
                    )
                }
            }
        }
    }

    @Test
    fun `a tap outside closes the panel and does not reach the canvas`() {
        setUp()
        compose.onNodeWithTag(DISMISS_OUTSIDE_TAG).performTouchInput { click(center) }
        compose.waitForIdle()
        assertFalse(open)
        assertEquals(0, canvasTaps)
    }

    @Test
    fun `a tap inside the panel keeps it open`() {
        setUp()
        compose.onNodeWithTag("panel").performClick()
        compose.waitForIdle()
        assertTrue(open)
        assertEquals(1, panelTaps)
    }

    @Test
    fun `once closed the canvas gets taps again`() {
        setUp()
        compose.onNodeWithTag(DISMISS_OUTSIDE_TAG).performTouchInput { click(center) }
        compose.waitForIdle()
        compose.onNodeWithTag("canvas").performClick()
        compose.waitForIdle()
        assertEquals(1, canvasTaps)
    }
}
