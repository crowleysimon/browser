package com.crowleysimon.browser.ui.screens.address

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.crowleysimon.browser.FakeBookmarkSource
import com.crowleysimon.browser.FakeHistorySource
import com.crowleysimon.browser.R
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.robots.v2screens.AddressFieldFocusRingRobot
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Address field is the primary typing target, but it used to render as
 * bare text: the focused cursor was the only thing saying the keypad would
 * type rather than move through the suggestions. The kit's other focus
 * targets draw a 2 dp primary ring around a surfaceContainerLow container, so
 * this samples the real rendering left of the field to prove the same ring is
 * there while focused and gone once focus leaves.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class AddressFieldFocusRingTest {
    @get:Rule
    val addressField = AddressFieldFocusRingRobot()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val scope = CoroutineScope(testDispatcher + SupervisorJob())
    private lateinit var settings: SettingsStore
    private var tempFile: File? = null

    private val history = FakeHistorySource()
    private val bookmarks = FakeBookmarkSource()
    private val navigator = Navigator()
    private lateinit var controller: AppController

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val file = File.createTempFile("settings-address-ring-", ".preferences_pb")
        file.delete()
        tempFile = file
        val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { file },
        )
        settings = SettingsStore(dataStore)
        controller = AppController(navigator)
    }

    @After
    fun tearDown() {
        tempFile?.delete()
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun show() {
        addressField.show(history, bookmarks, settings, navigator, controller)
    }

    @Test
    fun focusedFieldDrawsTheFocusContainerAndUnfocusedDoesNot() {
        navigator.push(Screen.Address)
        show()

        addressField.assertFocusRingFollowsKeyboardDismissal(str(R.string.address_hint))
    }
}
