package com.traceflow.feature.canvas

import android.app.Activity
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import com.traceflow.core.domain.model.SideButtonAction
import com.traceflow.core.engine.Editor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/**
 * QA (tester) checks that UI-01 quick tools (finger long-press, S Pen hover button) don't break the
 * canvas gestures: panning, two-finger undo, palm rejection and side-button erase.
 * Real MotionEvents through the real DrawingView. See docs/qa/UI-01.md.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QaUi01QuickToolsTouchTest {
    private lateinit var view: DrawingView
    private val opened = mutableListOf<Pair<Float, Float>>()
    private var undos = 0
    private var redos = 0
    private var strokes = 0

    private val callbacks =
        object : DrawingView.Callbacks {
            override fun onStrokeStart() {
                strokes++
            }

            override fun onStrokeEnd() = Unit

            override fun onUndoGesture() {
                undos++
            }

            override fun onRedoGesture() {
                redos++
            }

            override fun onColorSampled(color: Int) = Unit

            override fun onBlocked(reason: String) = Unit

            override fun onPasteShortcut() = Unit

            override fun onFillAt(
                x: Float,
                y: Float,
            ) = Unit

            override fun onQuickTools(
                x: Float,
                y: Float,
            ) {
                opened += x to y
            }
        }

    private var t0 = 0L

    @Before
    fun setUp() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        view = DrawingView(activity, callbacks)
        activity.setContentView(view)
        view.editor = Editor(200, 200, "t").apply { addRasterLayer() }
        view.quickTools = true
        view.drawingSound = false
        view.lowLatency = false
        ShadowLooper.idleMainLooper()
        t0 = SystemClock.uptimeMillis()
    }

    private fun advance(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)

    private fun event(
        action: Int,
        at: Long,
        points: List<Triple<Float, Float, Int>>,
        buttons: Int = 0,
        source: Int = InputDevice.SOURCE_TOUCHSCREEN,
    ): MotionEvent {
        val props =
            points.mapIndexed { i, p ->
                MotionEvent.PointerProperties().apply {
                    id = i
                    toolType = p.third
                }
            }.toTypedArray()
        val coords =
            points.map { p ->
                MotionEvent.PointerCoords().apply {
                    x = p.first
                    y = p.second
                    pressure = 0.5f
                    size = 0.1f
                }
            }.toTypedArray()
        return MotionEvent.obtain(t0, t0 + at, action, points.size, props, coords, 0, buttons, 1f, 1f, 0, 0, source, 0)
    }

    private val finger = MotionEvent.TOOL_TYPE_FINGER
    private val pen = MotionEvent.TOOL_TYPE_STYLUS
    private val primary = MotionEvent.BUTTON_STYLUS_PRIMARY

    private fun touch(
        action: Int,
        at: Long,
        vararg p: Triple<Float, Float, Int>,
        buttons: Int = 0,
    ) = view.onTouchEvent(event(action, at, p.toList(), buttons))

    private fun hover(
        action: Int,
        at: Long,
        x: Float,
        y: Float,
        buttons: Int = 0,
    ) = view.onHoverEvent(event(action, at, listOf(Triple(x, y, pen)), buttons, InputDevice.SOURCE_STYLUS))

    private fun button(
        action: Int,
        at: Long,
        x: Float,
        y: Float,
        buttons: Int,
    ) = view.onGenericMotionEvent(event(action, at, listOf(Triple(x, y, pen)), buttons, InputDevice.SOURCE_STYLUS))

    // ------------------------------------------------------------ what should work

    @Test
    fun `a still finger held long enough opens quick tools at the finger`() {
        touch(MotionEvent.ACTION_DOWN, 0, Triple(50f, 60f, finger))
        advance(600)
        assertEquals(listOf(50f to 60f), opened)
        touch(MotionEvent.ACTION_UP, 700, Triple(50f, 60f, finger))
        assertEquals("lifting after quick tools is not a gesture", 0, undos + redos)
    }

    @Test
    fun `quick tools off - a long press does nothing`() {
        view.quickTools = false
        touch(MotionEvent.ACTION_DOWN, 0, Triple(50f, 60f, finger))
        advance(600)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `a short hold does not open it`() {
        touch(MotionEvent.ACTION_DOWN, 0, Triple(50f, 60f, finger))
        advance(300)
        touch(MotionEvent.ACTION_UP, 300, Triple(50f, 60f, finger))
        advance(600)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `panning (moving past the slop) cancels the long press`() {
        touch(MotionEvent.ACTION_DOWN, 0, Triple(50f, 60f, finger))
        touch(MotionEvent.ACTION_MOVE, 50, Triple(150f, 160f, finger))
        advance(600)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `two-finger tap still undoes and never opens quick tools`() {
        touch(MotionEvent.ACTION_DOWN, 0, Triple(50f, 60f, finger))
        touch(
            MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            30,
            Triple(50f, 60f, finger),
            Triple(120f, 60f, finger),
        )
        touch(
            MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            90,
            Triple(50f, 60f, finger),
            Triple(120f, 60f, finger),
        )
        touch(MotionEvent.ACTION_UP, 100, Triple(50f, 60f, finger))
        advance(600)
        assertEquals(1, undos)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `two fingers held still (pinch start) never open quick tools`() {
        touch(MotionEvent.ACTION_DOWN, 0, Triple(50f, 60f, finger))
        touch(
            MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            100,
            Triple(50f, 60f, finger),
            Triple(120f, 60f, finger),
        )
        advance(800)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `with finger drawing on, a held finger draws and does not open quick tools`() {
        view.fingerDrawing = true
        touch(MotionEvent.ACTION_DOWN, 0, Triple(50f, 60f, finger))
        advance(600)
        assertEquals(1, strokes)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `S Pen side button pressed and released while hovering opens quick tools`() {
        hover(MotionEvent.ACTION_HOVER_ENTER, 0, 80f, 90f)
        hover(MotionEvent.ACTION_HOVER_MOVE, 10, 80f, 90f)
        button(MotionEvent.ACTION_BUTTON_PRESS, 20, 80f, 90f, primary)
        hover(MotionEvent.ACTION_HOVER_MOVE, 30, 80f, 90f, primary)
        button(MotionEvent.ACTION_BUTTON_RELEASE, 120, 80f, 90f, 0)
        hover(MotionEvent.ACTION_HOVER_MOVE, 130, 80f, 90f)
        advance(600)
        assertEquals(1, opened.size)
    }

    @Test
    fun `quick tools off - the hover button does nothing`() {
        view.quickTools = false
        hover(MotionEvent.ACTION_HOVER_ENTER, 0, 80f, 90f)
        button(MotionEvent.ACTION_BUTTON_PRESS, 20, 80f, 90f, primary)
        hover(MotionEvent.ACTION_HOVER_MOVE, 30, 80f, 90f, primary)
        advance(600)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `a palm-rejected finger never opens quick tools (Strict, pen just lifted)`() {
        view.palmRejection = com.traceflow.core.domain.model.PalmRejection.STRICT
        hover(MotionEvent.ACTION_HOVER_MOVE, 0, 80f, 90f)
        touch(MotionEvent.ACTION_DOWN, 50, Triple(150f, 160f, finger))
        advance(800)
        assertTrue(opened.isEmpty())
    }

    // ------------------------------------------------------------ bugs

    @Test
    fun `holding the side button to erase does not pop quick tools over the canvas`() {
        // Default setting: side button = Eraser. The way to erase is: press the button while the pen
        // hovers, then touch down. Quick tools must not open in between (the popup is a focusable
        // full-window layer that would swallow the erase stroke).
        view.sideButtonAction = SideButtonAction.ERASER
        hover(MotionEvent.ACTION_HOVER_ENTER, 0, 80f, 90f)
        hover(MotionEvent.ACTION_HOVER_MOVE, 10, 80f, 90f)
        button(MotionEvent.ACTION_BUTTON_PRESS, 20, 80f, 90f, primary)
        hover(MotionEvent.ACTION_HOVER_MOVE, 40, 80f, 90f, primary)
        touch(MotionEvent.ACTION_DOWN, 80, Triple(80f, 90f, pen), buttons = primary)
        touch(MotionEvent.ACTION_MOVE, 100, Triple(90f, 95f, pen), buttons = primary)
        touch(MotionEvent.ACTION_UP, 120, Triple(90f, 95f, pen), buttons = primary)
        advance(600)
        assertEquals("erase stroke happened", 1, strokes)
        assertTrue("quick tools opened during a side-button erase: $opened", opened.isEmpty())
    }

    @Test
    fun `lifting the pen with the side button still held after erasing does not open quick tools`() {
        view.sideButtonAction = SideButtonAction.ERASER
        touch(MotionEvent.ACTION_DOWN, 0, Triple(80f, 90f, pen), buttons = primary)
        touch(MotionEvent.ACTION_MOVE, 20, Triple(90f, 95f, pen), buttons = primary)
        touch(MotionEvent.ACTION_UP, 40, Triple(90f, 95f, pen), buttons = primary)
        // Pen lifts a few millimetres between erase strokes; the button is still held.
        hover(MotionEvent.ACTION_HOVER_ENTER, 50, 90f, 95f, primary)
        hover(MotionEvent.ACTION_HOVER_MOVE, 60, 92f, 96f, primary)
        advance(600)
        assertTrue("quick tools opened between erase strokes: $opened", opened.isEmpty())
    }

    @Test
    fun `a palm resting while the S Pen hovers does not open quick tools (default palm rejection)`() {
        // Default palm rejection is Normal. The hand comes down with the pen hovering just above the
        // screen; the palm touches first and stays still. That's not a long-press.
        hover(MotionEvent.ACTION_HOVER_ENTER, 0, 300f, 300f)
        hover(MotionEvent.ACTION_HOVER_MOVE, 20, 300f, 300f)
        touch(MotionEvent.ACTION_DOWN, 30, Triple(150f, 160f, finger))
        for (i in 1..10) hover(MotionEvent.ACTION_HOVER_MOVE, 30L + i * 50, 300f + i, 300f)
        advance(800)
        assertTrue("a resting palm opened quick tools: $opened", opened.isEmpty())
    }

    // ------------------------------------------------------------ retest 2026-12-17 (click in the air, pen-near)

    private fun now() = SystemClock.uptimeMillis() - t0

    @Test
    fun `retest - a button held through many hover moves opens once, on release`() {
        hover(MotionEvent.ACTION_HOVER_ENTER, now(), 80f, 90f)
        button(MotionEvent.ACTION_BUTTON_PRESS, now(), 80f, 90f, primary)
        repeat(30) { hover(MotionEvent.ACTION_HOVER_MOVE, now(), 80f + it, 90f, primary) }
        advance(600)
        assertTrue("nothing opens while the button is still down", opened.isEmpty())
        button(MotionEvent.ACTION_BUTTON_RELEASE, now(), 110f, 90f, 0)
        repeat(5) { hover(MotionEvent.ACTION_HOVER_MOVE, now(), 110f, 90f) }
        assertEquals(1, opened.size)
        // A second click opens again.
        button(MotionEvent.ACTION_BUTTON_PRESS, now(), 110f, 90f, primary)
        button(MotionEvent.ACTION_BUTTON_RELEASE, now(), 110f, 90f, 0)
        assertEquals(2, opened.size)
    }

    @Test
    fun `retest - pressing in the air then touching without the button draws and opens nothing`() {
        hover(MotionEvent.ACTION_HOVER_ENTER, now(), 80f, 90f)
        button(MotionEvent.ACTION_BUTTON_PRESS, now(), 80f, 90f, primary)
        button(MotionEvent.ACTION_BUTTON_RELEASE, now(), 80f, 90f, 0)
        opened.clear() // that was a click: fine
        button(MotionEvent.ACTION_BUTTON_PRESS, now(), 80f, 90f, primary)
        touch(MotionEvent.ACTION_DOWN, now(), Triple(80f, 90f, pen), buttons = primary)
        touch(MotionEvent.ACTION_UP, now() + 20, Triple(85f, 90f, pen), buttons = 0)
        hover(MotionEvent.ACTION_HOVER_ENTER, now() + 30, 85f, 90f)
        hover(MotionEvent.ACTION_HOVER_MOVE, now() + 40, 86f, 90f)
        assertTrue("released during/after a touch is not a click: $opened", opened.isEmpty())
    }

    @Test
    fun `retest - pressing in the air, leaving range and coming back released does not open quick tools`() {
        // Press the button over the canvas, change your mind, take the pen away, let go of the button
        // out of range, and come back later: no click happened over the canvas.
        hover(MotionEvent.ACTION_HOVER_ENTER, now(), 80f, 90f)
        button(MotionEvent.ACTION_BUTTON_PRESS, now(), 80f, 90f, primary)
        hover(MotionEvent.ACTION_HOVER_MOVE, now(), 80f, 90f, primary)
        hover(MotionEvent.ACTION_HOVER_EXIT, now(), 80f, 90f, primary)
        advance(3000)
        hover(MotionEvent.ACTION_HOVER_ENTER, now(), 300f, 300f)
        hover(MotionEvent.ACTION_HOVER_MOVE, now(), 301f, 300f)
        assertTrue("quick tools opened on hover re-entry: $opened", opened.isEmpty())
    }

    @Test
    fun `retest - side button set to Undo or Eyedropper - press and touch never opens quick tools`() {
        for (action in listOf(SideButtonAction.UNDO, SideButtonAction.EYEDROPPER)) {
            view.sideButtonAction = action
            hover(MotionEvent.ACTION_HOVER_ENTER, now(), 80f, 90f)
            button(MotionEvent.ACTION_BUTTON_PRESS, now(), 80f, 90f, primary)
            touch(MotionEvent.ACTION_DOWN, now(), Triple(80f, 90f, pen), buttons = primary)
            touch(MotionEvent.ACTION_UP, now() + 10, Triple(80f, 90f, pen), buttons = primary)
            hover(MotionEvent.ACTION_HOVER_MOVE, now() + 20, 80f, 90f, primary)
            button(MotionEvent.ACTION_BUTTON_RELEASE, now() + 30, 80f, 90f, 0)
            advance(100)
        }
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `retest - finger long-press works again once the pen has been away for over a second`() {
        hover(MotionEvent.ACTION_HOVER_ENTER, now(), 300f, 300f)
        hover(MotionEvent.ACTION_HOVER_EXIT, now(), 300f, 300f)
        advance(1200)
        touch(MotionEvent.ACTION_DOWN, now(), Triple(50f, 60f, finger))
        advance(600)
        assertEquals(1, opened.size)
    }

    @Test
    fun `retest - a still finger shortly after the pen left is treated as a palm`() {
        hover(MotionEvent.ACTION_HOVER_ENTER, now(), 300f, 300f)
        hover(MotionEvent.ACTION_HOVER_EXIT, now(), 300f, 300f)
        advance(300)
        touch(MotionEvent.ACTION_DOWN, now(), Triple(50f, 60f, finger))
        advance(800)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `retest - the pen arriving while a finger is held cancels the long press`() {
        touch(MotionEvent.ACTION_DOWN, now(), Triple(50f, 60f, finger))
        advance(200)
        hover(MotionEvent.ACTION_HOVER_ENTER, now(), 300f, 300f)
        hover(MotionEvent.ACTION_HOVER_MOVE, now(), 301f, 300f)
        advance(600)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `retest 2 - after leaving range with the button held, the next real click still opens`() {
        hover(MotionEvent.ACTION_HOVER_ENTER, now(), 80f, 90f)
        button(MotionEvent.ACTION_BUTTON_PRESS, now(), 80f, 90f, primary)
        hover(MotionEvent.ACTION_HOVER_EXIT, now(), 80f, 90f, primary)
        advance(500)
        // Comes back still holding the button, then lets go in the air: not a click over the canvas.
        hover(MotionEvent.ACTION_HOVER_ENTER, now(), 200f, 200f, primary)
        button(MotionEvent.ACTION_BUTTON_RELEASE, now(), 200f, 200f, 0)
        assertTrue(opened.isEmpty())
        // State isn't stuck: a proper click opens once.
        button(MotionEvent.ACTION_BUTTON_PRESS, now(), 200f, 200f, primary)
        button(MotionEvent.ACTION_BUTTON_RELEASE, now(), 200f, 200f, 0)
        assertEquals(1, opened.size)
    }

    @Test
    fun `retest 2 - a hover exit before touching keeps side-button erase working`() {
        hover(MotionEvent.ACTION_HOVER_ENTER, now(), 80f, 90f)
        button(MotionEvent.ACTION_BUTTON_PRESS, now(), 80f, 90f, primary)
        hover(MotionEvent.ACTION_HOVER_EXIT, now(), 80f, 90f, primary) // the platform sends this before DOWN
        touch(MotionEvent.ACTION_DOWN, now(), Triple(80f, 90f, pen), buttons = primary)
        touch(MotionEvent.ACTION_UP, now() + 20, Triple(85f, 90f, pen), buttons = primary)
        hover(MotionEvent.ACTION_HOVER_ENTER, now() + 30, 85f, 90f, primary)
        button(MotionEvent.ACTION_BUTTON_RELEASE, now() + 40, 85f, 90f, 0)
        advance(600)
        assertEquals(1, strokes)
        assertTrue(opened.isEmpty())
    }
}
