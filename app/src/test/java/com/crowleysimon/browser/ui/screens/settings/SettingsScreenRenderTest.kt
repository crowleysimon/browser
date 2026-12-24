package com.crowleysimon.browser.ui.screens.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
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
import com.crowleysimon.browser.testing.assertHintBarPinned
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.LocalNavigator
import com.crowleysimon.browser.ui.nav.AppController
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
    val compose = createComposeRule()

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

    /**
     * The settings list is a LazyColumn and only the visible rows are
     * composed, so reaching a row the user would have to scroll to needs an
     * explicit scroll.
     */
    private fun scrollTo(text: String): SemanticsNodeInteraction {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))
        compose.waitForIdle()
        return compose.onNodeWithText(text)
    }

    private fun show(vm: SettingsViewModel = viewModel()) {
        val controller = AppController(navigator)
        compose.setContent {
            CompositionLocalProvider(
                LocalNavigator provides navigator,
                LocalAppController provides controller,
            ) {
                SettingsScreen(viewModel = vm)
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun settingsScreen_rendersEveryRowWithItsLabelAndValue() {
        show()

        compose.onNodeWithText(str(R.string.settings_title)).assertIsDisplayed()
        // Rows are numbered for the digit shortcuts, and each reads
        // "Label: value" — the value is the part the user is checking.
        compose.onNodeWithText("1 ${str(R.string.settings_search_engine)}: ${str(R.string.engine_duckduckgo)}")
            .assertIsDisplayed()
        compose.onNodeWithText("2 ${str(R.string.settings_text_zoom)}: 100%").assertIsDisplayed()
        compose.onNodeWithText("3 ${str(R.string.settings_page_zoom)}: 100%").assertIsDisplayed()
        compose.onNodeWithText("4 ${str(R.string.settings_blocklist)}: ${str(R.string.settings_on)}")
            .assertIsDisplayed()
        compose.onNodeWithText("6 ${str(R.string.settings_night_mode)}: ${str(R.string.settings_off)}")
            .assertIsDisplayed()
        // Action rows carry no value, just the label.
        scrollTo("8 ${str(R.string.settings_clear_history)}").assertIsDisplayed()
        scrollTo("9 ${str(R.string.settings_licences)}").assertIsDisplayed()
    }

    @Test
    fun settingsScreen_blocklistRowShowsTheNeverUpdatedDetailUntilAnUpdateRuns() {
        show()

        // The update row's detail line is the user's only answer to "is my
        // blocklist current?" — with no update on record it must say so.
        compose.onNodeWithText(str(R.string.settings_blocklist_never)).assertIsDisplayed()
        compose.onAllNodesWithText(str(R.string.settings_blocklist_failed))
            .assertCountEquals(0)
    }

    @Test
    fun settingsScreen_tappingTheBlocklistRowFlipsTheRenderedValue() {
        val vm = viewModel()
        show(vm)

        compose.onNodeWithText("4 ${str(R.string.settings_blocklist)}: ${str(R.string.settings_on)}")
            .performClick()
        compose.waitForIdle()

        // The label alone staying put would hide the toggle; the value beside
        // it is what tells the user the blocklist is now off.
        compose.onNodeWithText("4 ${str(R.string.settings_blocklist)}: ${str(R.string.settings_off)}")
            .assertIsDisplayed()
    }

    @Test
    fun settingsScreen_licencesRowPushesTheLicencesScreen() {
        show()

        scrollTo("9 ${str(R.string.settings_licences)}").performClick()
        compose.waitForIdle()

        assertEquals(Screen.Licences, navigator.top)
    }

    @Test
    fun settingsScreen_clearHistoryRowAsksBeforeWiping() {
        history.rows.value = listOf(
            com.crowleysimon.browser.data.HistoryEntity("h1", "https://a.com", "A", 1),
        )
        show()

        scrollTo("8 ${str(R.string.settings_clear_history)}").performClick()
        compose.waitForIdle()

        compose.onNodeWithText(str(R.string.clear_history_confirm_title)).assertIsDisplayed()
        // Nothing may be wiped until the confirm lands.
        assertEquals(0, history.cleared)

        compose.onNodeWithText(str(R.string.clear_history_confirm_button)).performClick()
        compose.waitForIdle()

        assertEquals(1, history.cleared)
    }

    @Test
    fun settingsScreen_pageZoomRowStepsIndependentlyFromTextZoom() = runTest(testDispatcher) {
        val vm = viewModel()
        show(vm)

        compose.onNodeWithText("3 ${str(R.string.settings_page_zoom)}: 100%").performClick()
        compose.waitForIdle()

        assertEquals(105, settings.pageZoomPercent.first())
        assertEquals(100, settings.textZoomPercent.first())
        compose.onNodeWithText("3 ${str(R.string.settings_page_zoom)}: 105%").assertIsDisplayed()
    }

    @Test
    fun settingsScreen_hintBarSitsAtTheBottom() {
        show()

        compose.onNodeWithText(str(R.string.hint_adjust)).assertIsDisplayed()
        compose.assertHintBarPinned(str(R.string.hint_adjust))
    }

    @Test
    fun settingsScreen_engineRowRendersWhicheverEngineIsStored() = runTest(testDispatcher) {
        val vm = viewModel()
        show(vm)

        vm.adjust(SettingsKind.SEARCH_ENGINE, left = false)
        compose.waitForIdle()

        // The engine row must follow the store, not a hard-coded label.
        assertEquals(SearchEngine.STARTPAGE, settings.searchEngine.first())
        compose.onNodeWithText(
            "1 ${str(R.string.settings_search_engine)}: ${str(R.string.engine_startpage)}",
        ).assertIsDisplayed()
    }
}
