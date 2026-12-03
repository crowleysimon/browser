package com.crowleysimon.browser.ui.screens.more

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.browser.data.BookmarkSource
import com.crowleysimon.browser.data.HistorySource
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

enum class MoreAction { BOOKMARKS, HISTORY, SETTINGS, DELETE_BOOKMARK, CLEAR_HISTORY }

data class MoreRow(val id: String, val action: MoreAction)

data class MoreState(
    val rows: List<MoreRow> = emptyList(),
    val pendingConfirm: Boolean = false,
    val pendingAction: MoreAction? = null,
)

/**
 * The More menu over Home: navigation shortcuts plus a filter-contextual
 * destructive action (delete focused bookmark / clear history).
 */
@HiltViewModel
class MoreViewModel @Inject constructor(
    private val history: HistorySource,
    private val bookmarks: BookmarkSource,
    private val navigator: Navigator,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    private val _state = MutableStateFlow(
        MoreState(
            pendingConfirm = savedStateHandle[KEY_PENDING_CONFIRM] ?: false,
            pendingAction = savedStateHandle.get<String>(KEY_PENDING_ACTION)
                ?.let { name -> MoreAction.entries.firstOrNull { it.name == name } },
        ),
    )
    val state: StateFlow<MoreState> = _state

    private var focusedUrl: String? = null

    fun openFor(filter: HomeFilter, focusedUrl: String?) {
        this.focusedUrl = focusedUrl
        val rows = buildList {
            add(MoreRow("bookmarks", MoreAction.BOOKMARKS))
            add(MoreRow("history", MoreAction.HISTORY))
            add(MoreRow("settings", MoreAction.SETTINGS))
            when (filter) {
                HomeFilter.BOOKMARKS ->
                    if (focusedUrl != null) {
                        add(MoreRow("delete", MoreAction.DELETE_BOOKMARK))
                    }
                HomeFilter.RECENTS ->
                    add(MoreRow("clear", MoreAction.CLEAR_HISTORY))
            }
        }
        _state.value = MoreState(
            rows = rows,
            pendingConfirm = _state.value.pendingConfirm,
            pendingAction = _state.value.pendingAction,
        )
    }

    /** @return true when this action opened the confirm dialog. */
    fun activate(index: Int): Boolean {
        val action = _state.value.rows.getOrNull(index)?.action ?: return false
        return when (action) {
            MoreAction.BOOKMARKS -> {
                navigator.push(Screen.Bookmarks)
                false
            }

            MoreAction.HISTORY -> {
                navigator.push(Screen.History)
                false
            }

            MoreAction.SETTINGS -> {
                navigator.push(Screen.Settings)
                false
            }

            MoreAction.DELETE_BOOKMARK, MoreAction.CLEAR_HISTORY -> {
                savedStateHandle[KEY_PENDING_CONFIRM] = true
                savedStateHandle[KEY_PENDING_ACTION] = action.name
                _state.value = _state.value.copy(pendingConfirm = true, pendingAction = action)
                true
            }
        }
    }

    fun confirmDelete() {
        val action = _state.value.pendingAction
        viewModelScope.launch {
            when (action) {
                MoreAction.DELETE_BOOKMARK -> focusedUrl?.let { url ->
                    bookmarks.findByUrl(url)?.let { bookmarks.delete(it) }
                }
                MoreAction.CLEAR_HISTORY -> history.clear()
                else -> {}
            }
            clearPending()
            navigator.pop()
        }
    }

    fun cancelDelete() {
        clearPending()
    }

    private fun clearPending() {
        savedStateHandle[KEY_PENDING_CONFIRM] = false
        savedStateHandle[KEY_PENDING_ACTION] = null
        _state.value = _state.value.copy(pendingConfirm = false, pendingAction = null)
    }

    private companion object {
        const val KEY_PENDING_CONFIRM = "pendingConfirm"
        const val KEY_PENDING_ACTION = "pendingAction"
    }
}
