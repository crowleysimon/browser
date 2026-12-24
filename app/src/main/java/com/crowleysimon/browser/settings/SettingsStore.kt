package com.crowleysimon.browser.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.crowleysimon.browser.data.PersistenceOutcome
import com.crowleysimon.browser.data.persistenceWrite
import com.crowleysimon.browser.web.SearchEngine
import com.crowleysimon.family.ui.prefs.FamilyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Local preferences with resilient reads and non-fatal, per-write durability outcomes. */
class SettingsStore(
    private val prefs: DataStore<Preferences>,
    private val familyPreferences: Flow<FamilyPreferences?> = flowOf(null),
) {
    private val writes = Mutex()
    data class WriteOutcome(
        val generation: Long,
        val outcome: PersistenceOutcome,
    )

    private var latestWriteRequest = 0L
    private val _writeOutcome = MutableStateFlow(WriteOutcome(0L, PersistenceOutcome.SAVED))
    /** Versioned latest-request outcome; a pending request does not automatically retry an old failure. */
    val writeOutcome: Flow<WriteOutcome> = _writeOutcome

    private fun beginOutcome(): Long = synchronized(_writeOutcome) {
        latestWriteRequest = if (latestWriteRequest == Long.MAX_VALUE) 1L else latestWriteRequest + 1L
        latestWriteRequest.also { generation ->
            _writeOutcome.value = WriteOutcome(generation, PersistenceOutcome.SAVED)
        }
    }

    private fun publishOutcome(generation: Long, outcome: PersistenceOutcome) {
        synchronized(_writeOutcome) {
            if (generation == latestWriteRequest) _writeOutcome.value = WriteOutcome(generation, outcome)
        }
    }

    private val optimisticRevision = MutableStateFlow(0L)
    private val data: Flow<Preferences> = combine(
        prefs.data.catch { failure ->
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            emit(emptyPreferences())
        },
        optimisticRevision,
    ) { preferences, _ -> preferences }

    @Volatile private var currentEngine = SearchEngine.DUCKDUCKGO
    @Volatile private var currentTextZoom = DEFAULT_TEXT_ZOOM
    @Volatile private var currentPageZoom = DEFAULT_PAGE_ZOOM
    @Volatile private var currentBlocking = DEFAULT_BLOCKLIST_ENABLED
    @Volatile private var currentNight = DEFAULT_NIGHT_MODE
    @Volatile private var currentHintStyle: HintBarStyle? = null
    private val nonDurableSettings = mutableSetOf<String>()
    private val optimisticSettings = mutableSetOf<String>()
    private val latestSettingWrite = mutableMapOf<String, Long>()

    /** A failed durable write, or a late older emission, must not replace the displayed value. */
    private fun <T> cachedValue(key: String, stored: T, current: () -> T, receive: (T) -> Unit): T =
        synchronized(nonDurableSettings) {
            when {
                key in nonDurableSettings -> current()
                key in optimisticSettings && stored != current() -> current()
                else -> stored.also(receive)
            }
        }

    val isFamilyPreferencesAvailable: Flow<Boolean> = familyPreferences.map { it != null }.distinctUntilChanged()
    val searchEngine: Flow<SearchEngine> = data.map {
        cachedValue("engine", engineFromName(it[SEARCH_ENGINE_KEY]), { currentEngine }, { engine -> currentEngine = engine })
    }
    val textZoomPercent: Flow<Int> = data.map {
        cachedValue("text_zoom", it[TEXT_ZOOM_KEY] ?: DEFAULT_TEXT_ZOOM, { currentTextZoom }, { zoom -> currentTextZoom = zoom })
    }
    val pageZoomPercent: Flow<Int> = data.map {
        cachedValue("page_zoom", it[PAGE_ZOOM_KEY] ?: DEFAULT_PAGE_ZOOM, { currentPageZoom }, { zoom -> currentPageZoom = zoom })
    }
    val blocklistEnabled: Flow<Boolean> = data.map {
        cachedValue("blocking", it[BLOCKLIST_ENABLED_KEY] ?: DEFAULT_BLOCKLIST_ENABLED, { currentBlocking }, { on -> currentBlocking = on })
    }
    val nightMode: Flow<Boolean> = data.map {
        cachedValue("night", it[NIGHT_MODE_KEY] ?: DEFAULT_NIGHT_MODE, { currentNight }, { on -> currentNight = on })
    }
    val blocklistUpdatedAt: Flow<Long?> = data.map { it[BLOCKLIST_UPDATED_KEY] }
    val hintBarStyleOverride: Flow<HintBarStyle?> = data.map { prefs ->
        prefs[HINT_BAR_STYLE_KEY]?.let { stored -> HintBarStyle.entries.firstOrNull { it.name == stored } }
            .let { stored -> cachedValue("hint", stored, { currentHintStyle }, { style -> currentHintStyle = style }) }
    }.distinctUntilChanged()
    val hintBarStyle: Flow<HintBarStyle> = combine(hintBarStyleOverride, familyPreferences) { local, family ->
        local ?: family?.hintBarStyle?.toLocal() ?: HintBarStyle.DEFAULT
    }.distinctUntilChanged()
    val hasAppearanceOverride: Flow<Boolean> = hintBarStyleOverride.map { it != null }.distinctUntilChanged()

    /** Serializes writes and rejects stale UI adjustments without replacing a newer successful value. */
    private suspend fun <T> save(
        key: String,
        expected: T,
        current: () -> T,
        optimistic: () -> Unit,
        edit: (MutablePreferences) -> Unit,
    ): PersistenceOutcome = save(setOf(key), expected, current, optimistic, edit)

    /** Coupled settings update both their in-memory values before the first disk suspension. */
    private suspend fun <T> save(
        keys: Set<String>,
        expected: T,
        current: () -> T,
        optimistic: () -> Unit,
        edit: (MutablePreferences) -> Unit,
    ): PersistenceOutcome {
        val generation = beginOutcome()
        // Accept the user's intent before waiting for an older disk operation. Otherwise a
        // suspended write prevents a newer adjustment from even updating the visible value.
        val accepted = synchronized(nonDurableSettings) {
            if (current() != expected) {
                false
            } else {
                // Suppress stale DataStore emissions until durability is known. Per-key
                // generations stop an older completion from clearing a newer write's guard.
                keys.forEach { key ->
                    nonDurableSettings.add(key)
                    optimisticSettings.add(key)
                    latestSettingWrite[key] = generation
                }
                optimistic()
                // A cold flow sees current(), but an existing Settings collector also needs
                // an emission while this write is waiting behind older disk work.
                optimisticRevision.value = if (optimisticRevision.value == Long.MAX_VALUE) 0L else optimisticRevision.value + 1L
                true
            }
        }
        if (!accepted) return PersistenceOutcome.FAILED.also { publishOutcome(generation, it) }
        return writes.withLock {
            // Only the DataStore operations are serialized; paired zoom still writes in one edit.
            val outcome = persistenceWrite { prefs.edit(edit) }
            synchronized(nonDurableSettings) {
                keys.forEach { key ->
                    if (latestSettingWrite[key] == generation && outcome == PersistenceOutcome.SAVED) {
                        nonDurableSettings.remove(key)
                    }
                }
            }
            publishOutcome(generation, outcome)
            outcome
        }
    }

    suspend fun setSearchEngine(engine: SearchEngine): PersistenceOutcome =
        save("engine", currentEngine, { currentEngine }, { currentEngine = engine }) { it[SEARCH_ENGINE_KEY] = engine.name }

    suspend fun setTextZoomPercent(percent: Int, expected: Int = currentTextZoom): PersistenceOutcome =
        save("text_zoom", expected, { currentTextZoom }, { currentTextZoom = percent.coerceIn(MIN_TEXT_ZOOM, MAX_TEXT_ZOOM) }) {
            it[TEXT_ZOOM_KEY] = percent.coerceIn(MIN_TEXT_ZOOM, MAX_TEXT_ZOOM)
        }

    suspend fun setPageZoomPercent(percent: Int, expected: Int = currentPageZoom): PersistenceOutcome =
        save("page_zoom", expected, { currentPageZoom }, { currentPageZoom = percent.coerceIn(MIN_PAGE_ZOOM, MAX_PAGE_ZOOM) }) {
            it[PAGE_ZOOM_KEY] = percent.coerceIn(MIN_PAGE_ZOOM, MAX_PAGE_ZOOM)
        }

    /** Text and page zoom form one user action, so persist them without an intermediate mixed state. */
    suspend fun setZoomPercents(
        textPercent: Int,
        pagePercent: Int,
        expectedText: Int = currentTextZoom,
        expectedPage: Int = currentPageZoom,
    ): PersistenceOutcome {
        val text = textPercent.coerceIn(MIN_TEXT_ZOOM, MAX_TEXT_ZOOM)
        val page = pagePercent.coerceIn(MIN_PAGE_ZOOM, MAX_PAGE_ZOOM)
        return save(
            keys = setOf("text_zoom", "page_zoom"),
            expected = expectedText to expectedPage,
            current = { currentTextZoom to currentPageZoom },
            optimistic = {
                currentTextZoom = text
                currentPageZoom = page
            },
        ) {
            it[TEXT_ZOOM_KEY] = text
            it[PAGE_ZOOM_KEY] = page
        }
    }

    suspend fun setBlocklistEnabled(enabled: Boolean, expected: Boolean = currentBlocking): PersistenceOutcome =
        save("blocking", expected, { currentBlocking }, { currentBlocking = enabled }) { it[BLOCKLIST_ENABLED_KEY] = enabled }

    suspend fun setNightMode(enabled: Boolean, expected: Boolean = currentNight): PersistenceOutcome =
        save("night", expected, { currentNight }, { currentNight = enabled }) { it[NIGHT_MODE_KEY] = enabled }

    suspend fun setHintBarStyle(style: HintBarStyle?, expected: HintBarStyle? = currentHintStyle): PersistenceOutcome =
        save("hint", expected, { currentHintStyle }, { currentHintStyle = style }) { prefs ->
            if (style == null) prefs.remove(HINT_BAR_STYLE_KEY) else prefs[HINT_BAR_STYLE_KEY] = style.name
        }

    suspend fun setBlocklistUpdatedAt(millis: Long): PersistenceOutcome {
        val generation = beginOutcome()
        return writes.withLock {
            persistenceWrite { prefs.edit { it[BLOCKLIST_UPDATED_KEY] = millis } }.also { outcome ->
                publishOutcome(generation, outcome)
            }
        }
    }

    suspend fun clearAppearanceOverrides(): PersistenceOutcome = setHintBarStyle(null)

    companion object {
        const val DEFAULT_TEXT_ZOOM = 100
        const val DEFAULT_PAGE_ZOOM = 100
        const val DEFAULT_BLOCKLIST_ENABLED = true
        const val DEFAULT_NIGHT_MODE = false
        const val MIN_TEXT_ZOOM = 50
        const val MAX_TEXT_ZOOM = 200
        const val MIN_PAGE_ZOOM = 50
        const val MAX_PAGE_ZOOM = 200
        val SEARCH_ENGINE_KEY = stringPreferencesKey("search_engine")
        val TEXT_ZOOM_KEY = intPreferencesKey("text_zoom_percent")
        val PAGE_ZOOM_KEY = intPreferencesKey("page_zoom_percent")
        val BLOCKLIST_ENABLED_KEY = booleanPreferencesKey("blocklist_enabled")
        val NIGHT_MODE_KEY = booleanPreferencesKey("night_mode")
        val BLOCKLIST_UPDATED_KEY = longPreferencesKey("blocklist_updated_at")
        val HINT_BAR_STYLE_KEY = stringPreferencesKey("hint_bar_style")
        fun engineFromName(name: String?) = SearchEngine.entries.firstOrNull { it.name == name } ?: SearchEngine.DUCKDUCKGO
    }
}
