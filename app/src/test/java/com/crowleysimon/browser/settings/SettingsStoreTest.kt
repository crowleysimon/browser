package com.crowleysimon.browser.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.crowleysimon.browser.web.SearchEngine
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsStoreTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val scope = CoroutineScope(dispatcher + Job())
    private val tempFiles = mutableListOf<File>()

    private fun newStore(): Pair<SettingsStore, File> {
        val file = File.createTempFile("settings-", ".preferences_pb")
        file.delete()
        tempFiles.add(file)
        val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { file },
        )
        return SettingsStore(dataStore) to file
    }

    @After
    fun tearDown() {
        scope.cancel()
        tempFiles.forEach { it.delete() }
    }

    @Test
    fun defaults_areDdg100TrueFalseNull() = runTest(dispatcher) {
        val (store, _) = newStore()
        assertEquals(SearchEngine.DUCKDUCKGO, store.searchEngine.first())
        assertEquals(100, store.textZoomPercent.first())
        assertEquals(100, store.pageZoomPercent.first())
        assertEquals(true, store.blocklistEnabled.first())
        assertEquals(false, store.nightMode.first())
        assertEquals(null, store.blocklistUpdatedAt.first())
    }

    @Test
    fun setters_roundTrip() = runTest(dispatcher) {
        val (store, _) = newStore()
        store.setSearchEngine(SearchEngine.BING)
        store.setTextZoomPercent(130)
        store.setPageZoomPercent(125)
        store.setBlocklistEnabled(false)
        store.setNightMode(true)
        store.setBlocklistUpdatedAt(12345L)
        assertEquals(SearchEngine.BING, store.searchEngine.first())
        assertEquals(130, store.textZoomPercent.first())
        assertEquals(125, store.pageZoomPercent.first())
        assertEquals(false, store.blocklistEnabled.first())
        assertEquals(true, store.nightMode.first())
        assertEquals(12345L, store.blocklistUpdatedAt.first())
    }

    @Test
    fun pageZoom_isClampedToItsBounds() = runTest(dispatcher) {
        val (store, _) = newStore()
        store.setPageZoomPercent(10)
        assertEquals(SettingsStore.MIN_PAGE_ZOOM, store.pageZoomPercent.first())
        store.setPageZoomPercent(500)
        assertEquals(SettingsStore.MAX_PAGE_ZOOM, store.pageZoomPercent.first())
    }

    @Test
    fun engineFromName_invalidFallsBackToDefault() {
        assertEquals(SearchEngine.DUCKDUCKGO, SettingsStore.engineFromName("nonsense"))
        assertEquals(SearchEngine.DUCKDUCKGO, SettingsStore.engineFromName(null))
        assertEquals(SearchEngine.GOOGLE, SettingsStore.engineFromName("GOOGLE"))
    }
}
