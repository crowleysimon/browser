package com.crowleysimon.browser.ui.screens.browse

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.crowleysimon.browser.block.BlocklistState
import com.crowleysimon.browser.data.BookmarkEntity
import com.crowleysimon.browser.data.BookmarkSource
import com.crowleysimon.browser.data.HistoryEntity
import com.crowleysimon.browser.data.HistorySource
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.robots.LegacyScreenTestHarness
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BrowseNightZoomTest {
    @get:Rule
    val compose = LegacyScreenTestHarness()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val scope = CoroutineScope(testDispatcher + SupervisorJob())
    private lateinit var settings: SettingsStore
    private var tempFile: File? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val file = File.createTempFile("settings-nz-", ".preferences_pb")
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

    private fun vm(): BrowseViewModel =
        BrowseViewModel(
            history = object : HistorySource {
                override fun recents(limit: Int): Flow<List<HistoryEntity>> = MutableStateFlow(emptyList())
                override fun all(): Flow<List<HistoryEntity>> = MutableStateFlow(emptyList())
                override fun candidates(query: String): Flow<List<HistoryEntity>> = MutableStateFlow(emptyList())
                override suspend fun recordVisit(url: String, title: String) {}
                override suspend fun clear() {}
            },
            bookmarks = object : BookmarkSource {
                override fun observeAll(): Flow<List<BookmarkEntity>> = MutableStateFlow(emptyList())
                override fun candidates(query: String): Flow<List<BookmarkEntity>> = MutableStateFlow(emptyList())
                override suspend fun save(url: String, title: String) {}
                override suspend fun delete(entity: BookmarkEntity) {}
                override suspend fun findByUrl(url: String): BookmarkEntity? = null
            },
            settings = settings,
            blocklistState = BlocklistState(),
        )

    @Test
    fun toggleNight_flipsStateAndPersists() = kotlinx.coroutines.test.runTest(testDispatcher) {
        val viewModel = vm()
        compose.waitForIdle()
        assertEquals(false, viewModel.state.value.night)
        viewModel.toggleNight()
        compose.waitForIdle()
        assertEquals(true, viewModel.state.value.night)
        assertEquals(true, settings.nightMode.first())
        viewModel.toggleNight()
        compose.waitForIdle()
        assertEquals(false, viewModel.state.value.night)
        assertEquals(false, settings.nightMode.first())
    }

    @Test
    fun adjustZoom_persistsToSettings() = kotlinx.coroutines.test.runTest(testDispatcher) {
        val viewModel = vm()
        viewModel.adjustZoom(10)
        compose.waitForIdle()
        assertEquals(110, viewModel.state.value.zoom)
        assertEquals(105, viewModel.state.value.pageZoom)
        assertEquals(110, settings.textZoomPercent.first())
        assertEquals(105, settings.pageZoomPercent.first())
    }
}
