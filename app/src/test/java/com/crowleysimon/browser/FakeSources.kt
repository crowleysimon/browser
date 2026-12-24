package com.crowleysimon.browser

import com.crowleysimon.browser.data.BookmarkEntity
import com.crowleysimon.browser.data.BookmarkSource
import com.crowleysimon.browser.data.HistoryEntity
import com.crowleysimon.browser.data.HistorySource
import com.crowleysimon.browser.settings.SettingsStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.io.IOException

/** Shared fakes for ViewModel tests; recording so tests assert effects. */
class FakeHistorySource : HistorySource {
    val rows = MutableStateFlow<List<HistoryEntity>>(emptyList())
    val visits = mutableListOf<Pair<String, String>>()
    var cleared = 0

    override fun recents(limit: Int): Flow<List<HistoryEntity>> = rows
    override fun all(): Flow<List<HistoryEntity>> = rows
    override fun candidates(query: String): Flow<List<HistoryEntity>> =
        MutableStateFlow(
            rows.value.filter {
                it.url.contains(query, true) || it.title.contains(query, true)
            },
        )

    override suspend fun recordVisit(url: String, title: String) {
        visits.add(url to title)
    }

    override suspend fun clear() {
        cleared++
        rows.value = emptyList()
    }

    var failClear = false

    override suspend fun tryClear(): com.crowleysimon.browser.data.PersistenceOutcome =
        if (failClear) com.crowleysimon.browser.data.PersistenceOutcome.FAILED else super<HistorySource>.tryClear()
}

class FakeBookmarkSource : BookmarkSource {
    val rows = MutableStateFlow<List<BookmarkEntity>>(emptyList())
    val saved = mutableListOf<Pair<String, String>>()
    val deleted = mutableListOf<BookmarkEntity>()

    override fun observeAll(): Flow<List<BookmarkEntity>> = rows
    override fun candidates(query: String): Flow<List<BookmarkEntity>> =
        MutableStateFlow(
            rows.value.filter {
                it.url.contains(query, true) || it.title.contains(query, true)
            },
        )

    override suspend fun save(url: String, title: String) {
        saved.add(url to title)
        val now = saved.size.toLong()
        rows.value = rows.value.filterNot { it.url == url } +
            BookmarkEntity("fake-$url", url, title, createdAt = now, updatedAt = now)
    }

    override suspend fun delete(entity: BookmarkEntity) {
        deleted.add(entity)
        rows.value = rows.value.filterNot { it.id == entity.id }
    }

    override suspend fun findByUrl(url: String): BookmarkEntity? = rows.value.firstOrNull { it.url == url }
}

/** Controlled DataStore failures for real ViewModel/Activity write paths. */
class FailingSettingsDataStore : androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> {
    var failReads = false
    var failWrites = true
    var onWrite: suspend () -> Unit = {}
    private val preferences = MutableStateFlow(androidx.datastore.preferences.core.emptyPreferences())
    override val data = preferences.map {
        if (failReads) throw IOException("injected read failure") else it
    }

    override suspend fun updateData(
        transform: suspend (androidx.datastore.preferences.core.Preferences) -> androidx.datastore.preferences.core.Preferences,
    ): androidx.datastore.preferences.core.Preferences {
        if (failWrites) throw IOException("injected write failure")
        onWrite()
        return transform(preferences.value).also { preferences.value = it }
    }
}

fun failingSettingsStore(dataStore: FailingSettingsDataStore = FailingSettingsDataStore()) = SettingsStore(dataStore)
