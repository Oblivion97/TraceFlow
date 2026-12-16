package com.traceflow

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.traceflow.feature.canvas.EditorUiState
import com.traceflow.feature.canvas.ExportSheet
import com.traceflow.ui.glass.GlassMenuItem
import com.traceflow.ui.glass.LiquidSegmented
import com.traceflow.ui.glass.LiquidSwitch
import com.traceflow.ui.glass.LiquidToastHost
import com.traceflow.ui.theme.TraceFlowTheme
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * QA (tester) accessibility checks for the UI-01 liquid controls. Needs a device or emulator:
 * `./gradlew :app:connectedDebugAndroidTest`. See docs/qa/UI-01.md.
 */
@RunWith(AndroidJUnit4::class)
class QaUi01SemanticsTest {
    @get:Rule
    val rule = createComposeRule()

    private val hasToggleState = SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)

    @Test
    fun liquidSwitchWithHandlerReportsOnOff() {
        rule.setContent { TraceFlowTheme { LiquidSwitch(checked = true, onCheckedChange = {}) } }
        rule.onNode(isToggleable()).assert(hasToggleState)
    }

    @Test
    fun menuRowWithSwitchReportsOnOff() {
        // "Finger drawing" / "Lite interface" in the ••• menu: TalkBack must say on or off.
        rule.setContent {
            TraceFlowTheme { GlassMenuItem("Finger drawing", Icons.Rounded.TouchApp, {}, checked = true) }
        }
        rule.onNodeWithText("Finger drawing").assert(hasToggleState)
    }

    @Test
    fun segmentedMarksTheSelectedOption() {
        rule.setContent { TraceFlowTheme { LiquidSegmented(listOf("Wheel", "Square"), 1, {}) } }
        rule.onNodeWithText("Square").assertIsSelected()
    }

    @Test
    fun exportTransparentSwitchIsLabelled() {
        rule.setContent {
            TraceFlowTheme {
                Column { ExportSheet(EditorUiState(), preview = { null }, onExport = { _, _ -> }, onDismiss = {}) }
            }
        }
        // The switch must carry its label, otherwise TalkBack reads only "On, switch".
        rule.onNode(isToggleable()).assert(hasText("Transparent background", substring = true))
    }

    @Test
    fun toastIsAnnouncedAsALiveRegion() {
        // System toasts were announced by TalkBack; the glass capsule must be too ("Couldn't save…").
        rule.setContent { TraceFlowTheme { LiquidToastHost(flowOf("Couldn't save")) } }
        rule.waitUntil(3_000) {
            rule.onAllNodes(hasText("Couldn't save")).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodes(hasText("Couldn't save")).onFirst()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
    }
}
