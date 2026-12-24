package com.crowleysimon.browser.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.browser.block.BlocklistState
import com.crowleysimon.browser.block.BlocklistStatus
import com.crowleysimon.browser.block.BlocklistUpdater
import com.crowleysimon.browser.data.HistorySource
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.web.SearchEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SettingsKind {
    SEARCH_ENGINE,
    TEXT_ZOOM,
    PAGE_ZOOM,
    BLOCKLIST,
    UPDATE_BLOCKLIST,
    NIGHT_MODE,
    HINT_BAR,
    CLEAR_HISTORY,
    LICENCES,
    FOLLOW_FAMILY,
}

sealed interface SettingsValue {
    data class Engine(val engine: SearchEngine) : SettingsValue
    data class Percent(val percent: Int) : SettingsValue
    data class Toggle(val on: Boolean) : SettingsValue
    data class HintStyle(val style: com.crowleysimon.browser.settings.HintBarStyle) : SettingsValue
    data object Action : SettingsValue
}

data class SettingsRow(val id: String, val kind: SettingsKind, val value: SettingsValue)

data class SettingsState(
    val rows: List<SettingsRow> = emptyList(),
    val blocklistStatus: BlocklistStatus = BlocklistStatus.UNKNOWN,
    val blocklistUpdatedAt: Long? = null,
    val pendingClear: Boolean = false,
    val storageFailed: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsStore,
    private val history: HistorySource,
    private val navigator: Navigator,
    private val updater: BlocklistUpdater,
    private val clock: java.time.Clock,
) : ViewModel() {
    private val _state = MutableStateFlow(
        SettingsState(rows = defaultRows()),
    )
    val state: StateFlow<SettingsState> = _state

    val canFollowFamily: StateFlow<Boolean> =
        combine(settings.isFamilyPreferencesAvailable, settings.hasAppearanceOverride) { available, hasOverride ->
            available && hasOverride
        }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private var observedStoreGeneration = 0L

    init {
        viewModelScope.launch {
            settings.writeOutcome.collect { write ->
                // Delayed flow delivery and other producers must not hand an older result back to UI.
                if (write.generation >= observedStoreGeneration) {
                    observedStoreGeneration = write.generation
                    _state.update { it.copy(storageFailed = write.outcome == com.crowleysimon.browser.data.PersistenceOutcome.FAILED) }
                }
            }
        }
        viewModelScope.launch {
            settings.searchEngine.collect { engine ->
                replaceValue(SettingsKind.SEARCH_ENGINE, SettingsValue.Engine(engine))
            }
        }
        viewModelScope.launch {
            settings.textZoomPercent.collect { zoom ->
                replaceValue(SettingsKind.TEXT_ZOOM, SettingsValue.Percent(zoom))
            }
        }
        viewModelScope.launch {
            settings.pageZoomPercent.collect { zoom ->
                replaceValue(SettingsKind.PAGE_ZOOM, SettingsValue.Percent(zoom))
            }
        }
        viewModelScope.launch {
            settings.blocklistEnabled.collect { on ->
                replaceValue(SettingsKind.BLOCKLIST, SettingsValue.Toggle(on))
            }
        }
        viewModelScope.launch {
            settings.nightMode.collect { on ->
                replaceValue(SettingsKind.NIGHT_MODE, SettingsValue.Toggle(on))
            }
        }
        viewModelScope.launch {
            settings.hintBarStyle.collect { style ->
                replaceValue(SettingsKind.HINT_BAR, SettingsValue.HintStyle(style))
            }
        }
        viewModelScope.launch {
            settings.blocklistUpdatedAt.collect { at ->
                _state.update { it.copy(blocklistUpdatedAt = at) }
            }
        }
        viewModelScope.launch {
            canFollowFamily.collect { show ->
                updateFollowFamilyRow(show)
            }
        }
    }

    private var writeGeneration = 0L

    /** A late failure cannot mask a newer successful user action; cancellation is never a write failure. */
    private fun write(block: suspend () -> Any?) {
        writeGeneration = if (writeGeneration == Long.MAX_VALUE) 1L else writeGeneration + 1L
        val generation = writeGeneration
        viewModelScope.launch {
            val failed = try {
                when (block()) {
                    com.crowleysimon.browser.data.PersistenceOutcome.FAILED, false -> true
                    else -> false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                true
            }
            if (writeGeneration == generation) _state.update { it.copy(storageFailed = failed) }
        }
    }

    /** Left/Right adjust the focused row's value (cycles with wraparound). */
    fun adjust(kind: SettingsKind, left: Boolean) {
        when (kind) {
            SettingsKind.SEARCH_ENGINE -> {
                val current = currentValue<SettingsValue.Engine>(kind)?.engine ?: return
                val engines = SearchEngine.entries
                val index = engines.indexOf(current)
                val next = if (left) (index - 1 + engines.size) % engines.size else (index + 1) % engines.size
                write { settings.setSearchEngine(engines[next]) }
            }
            SettingsKind.TEXT_ZOOM -> {
                val current = currentValue<SettingsValue.Percent>(kind)?.percent ?: return
                write { settings.setTextZoomPercent(current + if (left) -10 else 10) }
            }
            SettingsKind.PAGE_ZOOM -> {
                val current = currentValue<SettingsValue.Percent>(kind)?.percent ?: return
                write { settings.setPageZoomPercent(current + if (left) -5 else 5) }
            }
            SettingsKind.BLOCKLIST -> {
                val current = currentValue<SettingsValue.Toggle>(kind)?.on ?: return
                write { settings.setBlocklistEnabled(!current) }
            }
            SettingsKind.NIGHT_MODE -> {
                val current = currentValue<SettingsValue.Toggle>(kind)?.on ?: return
                write { settings.setNightMode(!current) }
            }
            SettingsKind.HINT_BAR -> {
                val current = currentValue<SettingsValue.HintStyle>(kind)?.style ?: return
                val styles = com.crowleysimon.browser.settings.HintBarStyle.entries
                val next = if (left) {
                    (current.ordinal - 1 + styles.size) % styles.size
                } else {
                    (current.ordinal + 1) % styles.size
                }
                write { settings.setHintBarStyle(styles[next]) }
            }
            else -> {}
        }
    }

    /** OK on the focused row. */
    fun activate(kind: SettingsKind) {
        when (kind) {
            SettingsKind.SEARCH_ENGINE, SettingsKind.TEXT_ZOOM, SettingsKind.PAGE_ZOOM,
            SettingsKind.BLOCKLIST, SettingsKind.NIGHT_MODE, SettingsKind.HINT_BAR,
            -> adjust(kind, left = false)
            SettingsKind.UPDATE_BLOCKLIST -> updateBlocklist()
            SettingsKind.CLEAR_HISTORY -> _state.update { it.copy(pendingClear = true) }
            SettingsKind.LICENCES -> navigator.push(Screen.Licences)
            SettingsKind.FOLLOW_FAMILY -> clearAppearanceOverrides()
        }
    }

    fun clearAppearanceOverrides() {
        write { settings.clearAppearanceOverrides() }
    }

    private fun updateBlocklist() {
        _state.update { it.copy(blocklistStatus = BlocklistStatus.UPDATING) }
        viewModelScope.launch {
            when (val result = updater.update()) {
                is BlocklistUpdater.UpdateResult.Ok -> {
                    write { settings.setBlocklistUpdatedAt(clockNow()) }
                    _state.update { it.copy(blocklistStatus = BlocklistStatus.UPDATED) }
                }
                is BlocklistUpdater.UpdateResult.Failure -> {
                    _state.update { it.copy(blocklistStatus = BlocklistStatus.FAILED) }
                }
            }
        }
    }

    fun clearHistoryConfirmed() {
        _state.update { it.copy(pendingClear = false) }
        write { history.tryClear() }
    }

    fun cancelClear() {
        _state.update { it.copy(pendingClear = false) }
    }

    private fun clockNow(): Long = clock.millis()

    private inline fun <reified T : SettingsValue> currentValue(kind: SettingsKind): T? {
        return _state.value.rows.firstOrNull { it.kind == kind }?.value as? T
    }

    private fun replaceValue(kind: SettingsKind, value: SettingsValue) {
        _state.update { state ->
            state.copy(
                rows = state.rows.map { if (it.kind == kind) it.copy(value = value) else it },
            )
        }
    }

    private fun updateFollowFamilyRow(show: Boolean) {
        _state.update { state ->
            val without = state.rows.filterNot { it.kind == SettingsKind.FOLLOW_FAMILY }
            val updated = if (show) {
                without + SettingsRow("follow_family", SettingsKind.FOLLOW_FAMILY, SettingsValue.Action)
            } else {
                without
            }
            if (updated != state.rows) state.copy(rows = updated) else state
        }
    }

    companion object {
        fun defaultRows(): List<SettingsRow> = listOf(
            SettingsRow("engine", SettingsKind.SEARCH_ENGINE, SettingsValue.Engine(SearchEngine.DUCKDUCKGO)),
            SettingsRow("zoom", SettingsKind.TEXT_ZOOM, SettingsValue.Percent(100)),
            SettingsRow("page_zoom", SettingsKind.PAGE_ZOOM, SettingsValue.Percent(100)),
            SettingsRow("blocklist", SettingsKind.BLOCKLIST, SettingsValue.Toggle(true)),
            SettingsRow("update", SettingsKind.UPDATE_BLOCKLIST, SettingsValue.Action),
            SettingsRow("night", SettingsKind.NIGHT_MODE, SettingsValue.Toggle(false)),
            SettingsRow("hints", SettingsKind.HINT_BAR, SettingsValue.HintStyle(com.crowleysimon.browser.settings.HintBarStyle.DEFAULT)),
            SettingsRow("clear", SettingsKind.CLEAR_HISTORY, SettingsValue.Action),
            SettingsRow("licences", SettingsKind.LICENCES, SettingsValue.Action),
        )
    }
}
