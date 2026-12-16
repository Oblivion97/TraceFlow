package com.traceflow.feature.canvas

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.traceflow.core.data.SettingsStore
import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.DockSide
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

/** The tool rail and the layer strip each keep their own edge, and may share one. */
@RunWith(RobolectricTestRunner::class)
class SidePanelsViewModelTest {
    private lateinit var app: Application
    private lateinit var vm: EditorViewModel

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        SettingsStore.get(app).update { AppSettings() }
        vm = EditorViewModel(app)
        ShadowLooper.idleMainLooper()
    }

    private val stored get() = SettingsStore.get(app).current

    @Test
    fun `by default the strip sits on the side away from the rail`() {
        assertEquals(DockSide.LEFT, stored.railSide)
        assertEquals(DockSide.RIGHT, stored.stripEdge)
    }

    @Test
    fun `the strip can join the rail on the same edge`() {
        vm.moveStrip(DockSide.LEFT, 0.8f)
        assertEquals(DockSide.LEFT, stored.railSide)
        assertEquals(DockSide.LEFT, stored.stripEdge)
        assertEquals(0.8f, stored.stripOffset, 0f)
    }

    @Test
    fun `moving the rail onto the strip's edge leaves the strip where it is`() {
        vm.moveRail(DockSide.RIGHT, 0.3f)
        assertEquals(DockSide.RIGHT, stored.railSide)
        assertEquals(DockSide.RIGHT, stored.stripEdge)
    }
}
