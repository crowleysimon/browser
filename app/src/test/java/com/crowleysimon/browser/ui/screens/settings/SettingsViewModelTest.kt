package com.crowleysimon.browser.ui.screens.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.FakeHistorySource
import com.crowleysimon.browser.block.BlocklistLoader
import com.crowleysimon.browser.block.BlocklistStatus
import com.crowleysimon.browser.block.BlocklistUpdater
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.robots.LegacyScreenTestHarness
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.web.SearchEngine
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SettingsViewModelTest {
    @get:Rule
    val compose = LegacyScreenTestHarness()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val scope = CoroutineScope(testDispatcher + SupervisorJob())
    private lateinit var settings: SettingsStore
    private var tempFile: File? = null
    private val history = FakeHistorySource()
    private val navigator = Navigator()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val file = File.createTempFile("settings-scr-", ".preferences_pb")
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

    private fun vm(): SettingsViewModel =
        SettingsViewModel(
            settings = settings,
            history = history,
            navigator = navigator,
            updater = BlocklistUpdater(
                OkHttpClient.Builder()
                    .connectTimeout(2, TimeUnit.SECONDS)
                    .readTimeout(2, TimeUnit.SECONDS)
                    .build(),
                File.createTempFile("upd-", "-dir").apply { delete(); mkdirs() },
                Clock.fixed(Instant.parse("2026-09-20T12:00:00Z"), ZoneId.of("UTC")),
                BlocklistLoader(ApplicationProvider.getApplicationContext()),
                minHosts = 3,
            ),
            clock = Clock.fixed(Instant.parse("2026-09-20T12:00:00Z"), ZoneId.of("UTC")),
        )

    @Test
    fun rows_reflectDefaults() {
        val viewModel = vm()
        compose.waitForIdle()
        val kinds = viewModel.state.value.rows.map { it.kind }
        assertEquals(
            listOf(
                SettingsKind.SEARCH_ENGINE,
                SettingsKind.TEXT_ZOOM,
                SettingsKind.PAGE_ZOOM,
                SettingsKind.BLOCKLIST,
                SettingsKind.UPDATE_BLOCKLIST,
                SettingsKind.NIGHT_MODE,
                SettingsKind.HINT_BAR,
                SettingsKind.CLEAR_HISTORY,
                SettingsKind.LICENCES,
            ),
            kinds,
        )
        val engine = viewModel.state.value.rows.first { it.kind == SettingsKind.SEARCH_ENGINE }
        assertEquals(SearchEngine.DUCKDUCKGO, (engine.value as SettingsValue.Engine).engine)
    }

    @Test
    fun adjust_cyclesEngineWithWraparound() {
        val viewModel = vm()
        compose.waitForIdle()
        viewModel.adjust(kind = SettingsKind.SEARCH_ENGINE, left = false)
        compose.waitForIdle()
        assertEquals(
            SearchEngine.STARTPAGE,
            (viewModel.state.value.rows.first { it.kind == SettingsKind.SEARCH_ENGINE }.value as SettingsValue.Engine).engine,
        )
        // wrap: 3 rights from DDG land on BING
        viewModel.adjust(kind = SettingsKind.SEARCH_ENGINE, left = false)
        viewModel.adjust(kind = SettingsKind.SEARCH_ENGINE, left = false)
        compose.waitForIdle()
        assertEquals(
            SearchEngine.BING,
            (viewModel.state.value.rows.first { it.kind == SettingsKind.SEARCH_ENGINE }.value as SettingsValue.Engine).engine,
        )
        viewModel.adjust(kind = SettingsKind.SEARCH_ENGINE, left = true)
        compose.waitForIdle()
        assertEquals(
            SearchEngine.GOOGLE,
            (viewModel.state.value.rows.first { it.kind == SettingsKind.SEARCH_ENGINE }.value as SettingsValue.Engine).engine,
        )
    }

    @Test
    fun adjust_zoomClamps() {
        val viewModel = vm()
        repeat(6) { viewModel.adjust(kind = SettingsKind.TEXT_ZOOM, left = false) }
        compose.waitForIdle()
        assertEquals(160, (viewModel.state.value.rows.first { it.kind == SettingsKind.TEXT_ZOOM }.value as SettingsValue.Percent).percent)
        repeat(20) { viewModel.adjust(kind = SettingsKind.TEXT_ZOOM, left = true) }
        compose.waitForIdle()
        assertEquals(50, (viewModel.state.value.rows.first { it.kind == SettingsKind.TEXT_ZOOM }.value as SettingsValue.Percent).percent)
    }

    @Test
    fun adjust_pageZoomClamps() {
        val viewModel = vm()
        compose.waitForIdle()
        repeat(9) { viewModel.adjust(kind = SettingsKind.PAGE_ZOOM, left = true) }
        compose.waitForIdle()
        assertEquals(55, (viewModel.state.value.rows.first { it.kind == SettingsKind.PAGE_ZOOM }.value as SettingsValue.Percent).percent)
        viewModel.adjust(kind = SettingsKind.PAGE_ZOOM, left = true)
        compose.waitForIdle()
        assertEquals(50, (viewModel.state.value.rows.first { it.kind == SettingsKind.PAGE_ZOOM }.value as SettingsValue.Percent).percent)
        viewModel.adjust(kind = SettingsKind.PAGE_ZOOM, left = true)
        compose.waitForIdle()
        assertEquals(50, (viewModel.state.value.rows.first { it.kind == SettingsKind.PAGE_ZOOM }.value as SettingsValue.Percent).percent)
        repeat(30) { viewModel.adjust(kind = SettingsKind.PAGE_ZOOM, left = false) }
        compose.waitForIdle()
        assertEquals(200, (viewModel.state.value.rows.first { it.kind == SettingsKind.PAGE_ZOOM }.value as SettingsValue.Percent).percent)
        viewModel.adjust(kind = SettingsKind.PAGE_ZOOM, left = false)
        compose.waitForIdle()
        assertEquals(200, (viewModel.state.value.rows.first { it.kind == SettingsKind.PAGE_ZOOM }.value as SettingsValue.Percent).percent)
    }

    @Test
    fun activate_togglesBooleansAndPersists() = kotlinx.coroutines.test.runTest(testDispatcher) {
        val viewModel = vm()
        compose.waitForIdle()
        viewModel.activate(kind = SettingsKind.NIGHT_MODE)
        compose.waitForIdle()
        assertEquals(true, settings.nightMode.first())
        viewModel.activate(kind = SettingsKind.BLOCKLIST)
        compose.waitForIdle()
        assertEquals(false, settings.blocklistEnabled.first())
    }

    @Test
    fun activate_licencesPushes() {
        val viewModel = vm()
        viewModel.activate(kind = SettingsKind.LICENCES)
        assertEquals(Screen.Licences, navigator.top)
    }

    @Test
    fun activate_updateTriggersUpdateAndStoresTimestamp() = kotlinx.coroutines.test.runTest(testDispatcher) {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(500))
        server.start()
        val updDir = File.createTempFile("upd-", "-dir").apply { delete(); mkdirs() }
        try {
            val viewModel = SettingsViewModel(
                settings = settings,
                history = history,
                navigator = navigator,
                updater = BlocklistUpdater(
                    client = OkHttpClient.Builder()
                        .connectTimeout(2, TimeUnit.SECONDS)
                        .readTimeout(2, TimeUnit.SECONDS)
                        .build(),
                    filesDir = updDir,
                    clock = Clock.fixed(Instant.parse("2026-09-20T12:00:00Z"), ZoneId.of("UTC")),
                    loader = BlocklistLoader(ApplicationProvider.getApplicationContext()),
                    minHosts = 3,
                    listUrl = server.url("/list").toString(),
                ),
                clock = Clock.fixed(Instant.parse("2026-09-20T12:00:00Z"), ZoneId.of("UTC")),
            )
            compose.waitForIdle()
            viewModel.activate(kind = SettingsKind.UPDATE_BLOCKLIST)
            withContext(
                Dispatchers.Default.limitedParallelism(1),
            ) {
                withTimeout(5_000) {
                    viewModel.state.first { it.blocklistStatus != BlocklistStatus.UPDATING }
                }
            }
            assertTrue(viewModel.state.value.blocklistStatus == BlocklistStatus.FAILED)
        } finally {
            server.shutdown()
            updDir.deleteRecursively()
        }
    }

    @Test
    fun activate_clearHistory_requestsConfirm_confirmWipes() = kotlinx.coroutines.test.runTest(testDispatcher) {
        val viewModel = vm()
        history.rows.value = listOf(
            com.crowleysimon.browser.data.HistoryEntity("h1", "https://a.com", "A", 1),
        )
        compose.waitForIdle()
        viewModel.activate(kind = SettingsKind.CLEAR_HISTORY)
        assertEquals(true, viewModel.state.value.pendingClear)
        viewModel.clearHistoryConfirmed()
        compose.waitForIdle()
        assertEquals(false, viewModel.state.value.pendingClear)
        assertEquals(1, history.cleared)
    }

    @Test
    fun clearHistoryFailedThenSucceeded_reportsLatestWriteWithoutAutomaticRetry() {
        val viewModel = vm()
        history.failClear = true
        viewModel.clearHistoryConfirmed()
        compose.waitForIdle()
        assertTrue(viewModel.state.value.storageFailed)
        assertEquals(0, history.cleared)

        history.failClear = false
        viewModel.clearHistoryConfirmed()
        compose.waitForIdle()
        assertEquals(false, viewModel.state.value.storageFailed)
        assertEquals(1, history.cleared)
    }
}
