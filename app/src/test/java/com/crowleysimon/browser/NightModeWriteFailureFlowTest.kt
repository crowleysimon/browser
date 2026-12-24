package com.crowleysimon.browser

import android.view.KeyEvent
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The global pound shortcut must surface an injected durable-write failure. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class NightModeWriteFailureFlowTest : FlowTestBase() {
    @BindValue
    @JvmField
    val failingDataStore: DataStore<Preferences> = FailingSettingsDataStore()

    @Test
    fun globalPoundFailureOpensSettingsOnceAndShowsTheFailure() {
        key(KeyEvent.KEYCODE_POUND)

        assertTop(Screen.Settings)
        awaitText(str(R.string.settings_write_failed))
        val size = stackSize()

        // Another shortcut consumes its own failure, but must not stack duplicate Settings screens.
        key(KeyEvent.KEYCODE_POUND)
        assertEquals(size, stackSize())
        awaitText(str(R.string.settings_write_failed))
    }
}
