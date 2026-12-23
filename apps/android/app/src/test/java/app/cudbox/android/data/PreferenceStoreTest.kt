package app.cudbox.android.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PreferenceStoreTest {
    @Test fun `presentation preferences persist independently from sessions`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        context.getSharedPreferences("cudbox.appearance", 0).edit().clear().commit()
        PreferenceStore(context).update { it.copy(theme = ThemeChoice.Dark, glassPanels = false, animations = false, wifiOnly = true) }
        val restored = PreferenceStore(context).values.value
        assertEquals(ThemeChoice.Dark, restored.theme)
        assertFalse(restored.glassPanels)
        assertFalse(restored.animations)
        assertTrue(restored.wifiOnly)
    }

    @Test fun `invalid stored preferences recover to a usable default`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        context.getSharedPreferences("cudbox.appearance", 0).edit().putString("preferences", "{broken}").commit()
        assertEquals(AppPreferences(), PreferenceStore(context).values.value)
    }

    @Test fun `old visual preferences migrate to flat icons while keeping account independent choices`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        context.getSharedPreferences("cudbox.appearance", 0).edit().putString("preferences", """{"theme":"Dark","artwork":"Glass","glassPanels":true,"wifiOnly":true,"animations":false}""").commit()
        val migrated = PreferenceStore(context).values.value
        assertEquals(ArtworkPack.Flat, migrated.artwork)
        assertEquals(ThemeChoice.Dark, migrated.theme)
        assertFalse(migrated.glassPanels)
        assertFalse(migrated.animations)
        assertTrue(migrated.wifiOnly)
    }
}
