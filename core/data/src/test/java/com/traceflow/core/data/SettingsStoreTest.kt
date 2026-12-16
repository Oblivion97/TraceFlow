package com.traceflow.core.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.traceflow.core.domain.model.UiMode
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsStoreTest {
    @Test
    fun `updates are visible immediately and persisted`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = SettingsStore.get(ctx)
        store.update { it.copy(uiMode = UiMode.LITE, autosaveSeconds = 60) }
        assertEquals(UiMode.LITE, store.settings.value.uiMode)
        val saved = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("app_settings", null)
        assertEquals(60, SettingsCodec.decode(saved).autosaveSeconds)
    }
}
