package com.crowleysimon.browser.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.crowleysimon.browser.web.SearchEngine
import com.crowleysimon.family.ui.prefs.FamilyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * The one settings store. One Flow + one setter per key; defaults live here in
 * the companion. Constructor-testable; no Android Context.
 */
class SettingsStore(
    private val prefs: DataStore<Preferences>,
    private val familyPreferences: Flow<FamilyPreferences?> = flowOf(null),
) {

    val isFamilyPreferencesAvailable: Flow<Boolean> =
        familyPreferences.map { it != null }.distinctUntilChanged()

    val searchEngine: Flow<SearchEngine> =
        prefs.data.map { engineFromName(it[SEARCH_ENGINE_KEY]) }

    val textZoomPercent: Flow<Int> =
        prefs.data.map { it[TEXT_ZOOM_KEY] ?: DEFAULT_TEXT_ZOOM }

    val pageZoomPercent: Flow<Int> =
        prefs.data.map { it[PAGE_ZOOM_KEY] ?: DEFAULT_PAGE_ZOOM }

    val blocklistEnabled: Flow<Boolean> =
        prefs.data.map { it[BLOCKLIST_ENABLED_KEY] ?: DEFAULT_BLOCKLIST_ENABLED }

    val nightMode: Flow<Boolean> =
        prefs.data.map { it[NIGHT_MODE_KEY] ?: DEFAULT_NIGHT_MODE }

    val blocklistUpdatedAt: Flow<Long?> =
        prefs.data.map { it[BLOCKLIST_UPDATED_KEY] }

    val hintBarStyleOverride: Flow<HintBarStyle?> =
        prefs.data.map { prefs ->
            prefs[HINT_BAR_STYLE_KEY]?.let { stored ->
                HintBarStyle.entries.firstOrNull { it.name == stored }
            }
        }.distinctUntilChanged()

    val hintBarStyle: Flow<HintBarStyle> =
        combine(hintBarStyleOverride, familyPreferences) { local, family ->
            local ?: family?.hintBarStyle?.toLocal() ?: HintBarStyle.DEFAULT
        }.distinctUntilChanged()

    val hasAppearanceOverride: Flow<Boolean> =
        hintBarStyleOverride.map { it != null }.distinctUntilChanged()

    suspend fun setSearchEngine(engine: SearchEngine) {
        prefs.edit { it[SEARCH_ENGINE_KEY] = engine.name }
    }

    suspend fun setTextZoomPercent(percent: Int) {
        prefs.edit { it[TEXT_ZOOM_KEY] = percent.coerceIn(MIN_TEXT_ZOOM, MAX_TEXT_ZOOM) }
    }

    suspend fun setPageZoomPercent(percent: Int) {
        prefs.edit { it[PAGE_ZOOM_KEY] = percent.coerceIn(MIN_PAGE_ZOOM, MAX_PAGE_ZOOM) }
    }

    suspend fun setBlocklistEnabled(enabled: Boolean) {
        prefs.edit { it[BLOCKLIST_ENABLED_KEY] = enabled }
    }

    suspend fun setNightMode(enabled: Boolean) {
        prefs.edit { it[NIGHT_MODE_KEY] = enabled }
    }

    suspend fun setBlocklistUpdatedAt(millis: Long) {
        prefs.edit { it[BLOCKLIST_UPDATED_KEY] = millis }
    }

    suspend fun setHintBarStyle(style: HintBarStyle) {
        prefs.edit { it[HINT_BAR_STYLE_KEY] = style.name }
    }

    suspend fun clearHintBarStyleOverride() {
        prefs.edit { it.remove(HINT_BAR_STYLE_KEY) }
    }

    suspend fun clearAppearanceOverrides() {
        clearHintBarStyleOverride()
    }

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

        /** Unknown/corrupt engine names fall back to the default. */
        fun engineFromName(name: String?): SearchEngine {
            return SearchEngine.entries.firstOrNull { it.name == name } ?: SearchEngine.DUCKDUCKGO
        }
    }
}
