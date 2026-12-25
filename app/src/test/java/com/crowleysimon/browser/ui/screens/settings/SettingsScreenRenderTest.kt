package com.crowleysimon.browser.ui.screens.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.FakeHistorySource
import com.crowleysimon.browser.R
import com.crowleysimon.browser.block.BlocklistLoader
import com.crowleysimon.browser.block.BlocklistUpdater
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.robots.legacyviewmodels.SettingsScreenRobot
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.web.SearchEngine
import kotlinx.coroutines.flow.first
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * SettingsScreen had no test that rendered it. Its whole job is turning
 * ViewModel state into readable "Label: value" rows, so this drives the real
 * ViewModel and checks the labels, the values behind them, the blocklist
 * status detail line, and that OK on a row carries the ViewModel's action.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SettingsScreenRenderTest {
    @get:Rule
    val screen = SettingsScreenRobot()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val scope = CoroutineScope(testDispatcher + SupervisorJob())
    private lateinit var settings: SettingsStore
    private var tempFile: File? = null

    private val history = FakeHistorySource()
    private val navigator = Navigator()
    private val clock = Clock.fixed(Instant.parse("2026-09-20T12:00:00Z"), ZoneId.of("UTC"))

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val file = File.createTempFile("settings-render-", ".preferences_pb")
        file.delete()
        tempFile = file
        val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { file },
        )
        settings = SettingsStore(dataStore)
    }

    @After
    fun tearDown() {
        tempFile?.delete()
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun viewModel() = SettingsViewModel(
        settings = settings,
        history = history,
        navigator = navigator,
        updater = BlocklistUpdater(
            OkHttpClient.Builder()
                .connectTimeout(2, TimeUnit.SECONDS)
                .readTimeout(2, TimeUnit.SECONDS)
                .build(),
            File.createTempFile("upd-render-", "-dir").apply { delete(); mkdirs() },
            clock,
            BlocklistLoader(ApplicationProvider.getApplicationContext()),
            minHosts = 3,
        ),
        clock = clock,
    )

    private fun show(vm: SettingsViewModel = viewModel()) {
        screen.show(vm, navigator)
    }

    @Test
    fun settingsScreen_rendersEveryRowWithItsLabelAndValue() {
        show()

        screen.assertDisplayed(str(R.string.settings_title))
        // Rows are numbered for the digit shortcuts, and each reads
        // "Label: value" — the value is the part the user is checking.
        screen.assertDisplayed(
            "1 ${str(R.string.settings_search_engine)}: ${str(R.string.engine_duckduckgo)}",
        )
        screen.assertDisplayed("2 ${str(R.string.settings_text_zoom)}: 100%")
        screen.assertDisplayed("3 ${str(R.string.settings_page_zoom)}: 100%")
        screen.assertDisplayed("4 ${str(R.string.settings_blocklist)}: ${str(R.string.settings_on)}")
        screen.assertDisplayed("6 ${str(R.string.settings_night_mode)}: ${str(R.string.settings_off)}")
        // Action rows carry no value, just the label.
        screen.assertDisplayedAfterScroll("8 ${str(R.string.settings_clear_history)}")
        screen.assertDisplayedAfterScroll("9 ${str(R.string.settings_licences)}")
    }

    @Test
    fun settingsScreen_blocklistRowShowsTheNeverUpdatedDetailUntilAnUpdateRuns() {
        show()

        // The update row's detail line is the user's only answer to "is my
        // blocklist current?" — with no update on record it must say so.
        screen.assertDisplayed(str(R.string.settings_blocklist_never))
        screen.assertNoNodesWithText(str(R.string.settings_blocklist_failed))
    }

    @Test
    fun settingsScreen_tappingTheBlocklistRowFlipsTheRenderedValue() {
        val vm = viewModel()
        show(vm)

        screen.click("4 ${str(R.string.settings_blocklist)}: ${str(R.string.settings_on)}")

        // The label alone staying put would hide the toggle; the value beside
        // it is what tells the user the blocklist is now off.
        screen.assertDisplayed("4 ${str(R.string.settings_blocklist)}: ${str(R.string.settings_off)}")
    }

    @Test
    fun settingsScreen_licencesRowPushesTheLicencesScreen() {
        show()

        screen.clickAfterScroll("9 ${str(R.string.settings_licences)}")

        assertEquals(Screen.Licences, navigator.top)
    }

    @Test
    fun settingsScreen_clearHistoryRowAsksBeforeWiping() {
        history.rows.value = listOf(
            com.crowleysimon.browser.data.HistoryEntity("h1", "https://a.com", "A", 1),
        )
        show()

        screen.clickAfterScroll("8 ${str(R.string.settings_clear_history)}")

        screen.assertDisplayed(str(R.string.clear_history_confirm_title))
        // Nothing may be wiped until the confirm lands.
        assertEquals(0, history.cleared)

        screen.click(str(R.string.clear_history_confirm_button))

        assertEquals(1, history.cleared)
    }

    @Test
    fun settingsScreen_pageZoomRowStepsIndependentlyFromTextZoom() = runTest(testDispatcher) {
        val vm = viewModel()
        show(vm)

        screen.click("3 ${str(R.string.settings_page_zoom)}: 100%")

        assertEquals(105, settings.pageZoomPercent.first())
        assertEquals(100, settings.textZoomPercent.first())
        screen.assertDisplayed("3 ${str(R.string.settings_page_zoom)}: 105%")
    }

    @Test
    fun settingsScreen_hintBarSitsAtTheBottom() {
        show()

        screen.assertDisplayed(str(R.string.hint_adjust))
        screen.assertHintBarPinned(str(R.string.hint_adjust))
    }

    @Test
    fun settingsScreen_engineRowRendersWhicheverEngineIsStored() = runTest(testDispatcher) {
        val vm = viewModel()
        show(vm)

        screen.adjustSearchEngine(vm)

        // The engine row must follow the store, not a hard-coded label.
        assertEquals(SearchEngine.STARTPAGE, settings.searchEngine.first())
        screen.assertDisplayed(
            "1 ${str(R.string.settings_search_engine)}: ${str(R.string.engine_startpage)}",
        )
    }
}
