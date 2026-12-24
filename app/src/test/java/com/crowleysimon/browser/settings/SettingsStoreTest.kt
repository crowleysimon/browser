package com.crowleysimon.browser.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.crowleysimon.browser.data.PersistenceOutcome
import com.crowleysimon.browser.web.SearchEngine
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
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
    @Test
    fun failedWritesAreNonfatalAndStaleZoomDoesNotReplaceNewState() = runTest {
        val store = SettingsStore(object : DataStore<Preferences> {
            override val data: kotlinx.coroutines.flow.Flow<Preferences> = kotlinx.coroutines.flow.flowOf(
                androidx.datastore.preferences.core.preferencesOf(SettingsStore.TEXT_ZOOM_KEY to 90),
            )
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                throw java.io.IOException("injected write failure")
        })
        assertEquals(PersistenceOutcome.FAILED, store.setTextZoomPercent(100))
        assertEquals(100, store.textZoomPercent.first())
        assertEquals(PersistenceOutcome.FAILED, store.setPageZoomPercent(200, expected = 30))
        assertEquals(PersistenceOutcome.FAILED, store.setTextZoomPercent(100))
        assertEquals(PersistenceOutcome.FAILED, store.setNightMode(false))
    }

    @Test
    fun readFailureEmitsDefaultsAfterSuccessfulReadWithoutCancellingCollector() = runTest {
        val store = SettingsStore(object : DataStore<Preferences> {
            override val data: kotlinx.coroutines.flow.Flow<Preferences> = kotlinx.coroutines.flow.flow {
                emit(androidx.datastore.preferences.core.preferencesOf(SettingsStore.TEXT_ZOOM_KEY to 90))
                throw java.io.IOException("injected read failure")
            }
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                transform(androidx.datastore.preferences.core.emptyPreferences())
        })
        assertEquals(listOf(90, SettingsStore.DEFAULT_TEXT_ZOOM), store.textZoomPercent.take(2).toList())
    }

    @Test
    fun lateDataStoreEmissionsCannotOverwriteAnOptimisticValue() = runTest {
        val emissions = kotlinx.coroutines.flow.MutableSharedFlow<Preferences>(replay = 1)
        emissions.tryEmit(androidx.datastore.preferences.core.preferencesOf(SettingsStore.TEXT_ZOOM_KEY to 90))
        val store = SettingsStore(object : DataStore<Preferences> {
            override val data: Flow<Preferences> = emissions
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                transform(androidx.datastore.preferences.core.preferencesOf(SettingsStore.TEXT_ZOOM_KEY to 90))
        })
        assertEquals(PersistenceOutcome.SAVED, store.setTextZoomPercent(110))
        // A fake can publish the stored snapshot that preceded updateData after it returns.
        // Real DataStore serializes its own writes, but its initial read can still race a caller.
        emissions.emit(androidx.datastore.preferences.core.preferencesOf(SettingsStore.TEXT_ZOOM_KEY to 90))
        assertEquals(110, store.textZoomPercent.first())
    }

    @Test
    fun coupledZoomUpdatesBothValuesBeforeEitherCanSuspend() = runTest {
        val disk = kotlinx.coroutines.CompletableDeferred<Unit>()
        val store = SettingsStore(object : DataStore<Preferences> {
            override val data: Flow<Preferences> = kotlinx.coroutines.flow.flowOf(
                androidx.datastore.preferences.core.preferencesOf(
                    SettingsStore.TEXT_ZOOM_KEY to 100,
                    SettingsStore.PAGE_ZOOM_KEY to 100,
                ),
            )
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                disk.await()
                return transform(androidx.datastore.preferences.core.emptyPreferences())
            }
        })
        val write = backgroundScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { store.setZoomPercents(130, 115) }
        assertEquals(130, store.textZoomPercent.first())
        assertEquals(115, store.pageZoomPercent.first())
        disk.complete(Unit)
        write.join()
        assertEquals(PersistenceOutcome.SAVED, store.setZoomPercents(140, 120, 130, 115))
        assertEquals(PersistenceOutcome.FAILED, store.setZoomPercents(150, 125, 130, 115))
        assertEquals(140, store.textZoomPercent.first())
        assertEquals(120, store.pageZoomPercent.first())
    }

    @Test
    fun newerIntentIsNotBlockedByAnOlderDiskWriteAndKeepsAtomicZoom() = runTest {
        val firstStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
        val releaseFirst = kotlinx.coroutines.CompletableDeferred<Unit>()
        val secondStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
        val persisted = mutableListOf<Preferences>()
        var attempts = 0
        val store = SettingsStore(object : DataStore<Preferences> {
            override val data: Flow<Preferences> =
                kotlinx.coroutines.flow.flowOf(androidx.datastore.preferences.core.emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                when (attempts++) {
                    0 -> {
                        firstStarted.complete(Unit)
                        releaseFirst.await()
                        throw java.io.IOException("older write failed")
                    }
                    1 -> secondStarted.complete(Unit)
                }
                return transform(androidx.datastore.preferences.core.emptyPreferences()).also(persisted::add)
            }
        })
        val visibleZoom = mutableListOf<Int>()
        backgroundScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            store.textZoomPercent.collect { visibleZoom += it }
        }
        val older = backgroundScope.async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            store.setTextZoomPercent(110)
        }
        firstStarted.await()
        testScheduler.runCurrent()
        assertEquals(110, visibleZoom.last())

        val newer = backgroundScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            store.setZoomPercents(120, 105)
        }
        // Existing collectors see new intent immediately; its disk edit still remains queued.
        testScheduler.runCurrent()
        assertEquals(120, visibleZoom.last())
        assertEquals(120, store.textZoomPercent.first())
        assertEquals(105, store.pageZoomPercent.first())
        assertEquals(SettingsStore.WriteOutcome(2L, PersistenceOutcome.SAVED), store.writeOutcome.first())
        assertEquals(false, secondStarted.isCompleted)
        assertEquals(emptyList<Preferences>(), persisted)

        releaseFirst.complete(Unit)
        assertEquals(PersistenceOutcome.FAILED, older.await())
        kotlinx.coroutines.withTimeout(5_000) { secondStarted.await() }
        newer.join()
        assertEquals(120, store.textZoomPercent.first())
        assertEquals(105, store.pageZoomPercent.first())
        assertEquals(120, persisted.single()[SettingsStore.TEXT_ZOOM_KEY])
        assertEquals(105, persisted.single()[SettingsStore.PAGE_ZOOM_KEY])
        assertEquals(SettingsStore.WriteOutcome(2L, PersistenceOutcome.SAVED), store.writeOutcome.first())
    }

    @Test
    fun versionedWriteOutcomeKeepsLatestSuccessfulAndFailedRequestsObservable() = runTest {
        var failWrites = false
        val store = SettingsStore(object : DataStore<Preferences> {
            override val data: Flow<Preferences> = kotlinx.coroutines.flow.flowOf(androidx.datastore.preferences.core.emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                if (failWrites) throw java.io.IOException("injected latest write failure")
                return transform(androidx.datastore.preferences.core.emptyPreferences())
            }
        })
        assertEquals(PersistenceOutcome.FAILED, store.setTextZoomPercent(110, expected = 101))
        val failed = store.writeOutcome.first()
        assertEquals(1L, failed.generation)
        assertEquals(PersistenceOutcome.FAILED, failed.outcome)
        assertEquals(PersistenceOutcome.SAVED, store.setZoomPercents(140, 120, 100, 100))
        assertEquals(SettingsStore.WriteOutcome(2L, PersistenceOutcome.SAVED), store.writeOutcome.first())
        failWrites = true
        assertEquals(PersistenceOutcome.FAILED, store.setNightMode(true))
        assertEquals(SettingsStore.WriteOutcome(3L, PersistenceOutcome.FAILED), store.writeOutcome.first())
        assertEquals(140, store.textZoomPercent.first())
        assertEquals(120, store.pageZoomPercent.first())
        assertEquals(true, store.nightMode.first())
    }

    @Test
    fun readFailureEmitsDefaultsAndCancellationIsNotAWriteFailure() = runTest {
        val dataStore = object : DataStore<Preferences> {
            override val data = kotlinx.coroutines.flow.flow<Preferences> {
                throw java.io.IOException("injected read failure")
            }
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                throw kotlinx.coroutines.CancellationException("cancelled")
        }
        val store = SettingsStore(dataStore)
        assertEquals(SettingsStore.DEFAULT_TEXT_ZOOM, store.textZoomPercent.first())
        assertEquals(SettingsStore.DEFAULT_NIGHT_MODE, store.nightMode.first())
        try {
            store.setNightMode(true)
            throw AssertionError("cancellation must propagate")
        } catch (_: kotlinx.coroutines.CancellationException) {
            // expected: not converted to a failed write or a fatal app crash
        }
        assertEquals(PersistenceOutcome.SAVED, store.writeOutcome.first().outcome)
    }

}
