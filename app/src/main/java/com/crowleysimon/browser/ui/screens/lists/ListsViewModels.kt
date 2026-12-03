package com.crowleysimon.browser.ui.screens.lists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.browser.data.BookmarkSource
import com.crowleysimon.browser.data.HistorySource
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.ui.rowTitle
import com.crowleysimon.browser.ui.tabs.TabManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ListRow(val id: String, val title: String, val url: String)

data class ListState(val rows: List<ListRow> = emptyList())

@HiltViewModel
class BookmarksViewModel @Inject constructor(
    bookmarks: BookmarkSource,
    private val navigator: Navigator,
    private val tabManager: TabManager = TabManager(),
) : ViewModel() {
    val state: StateFlow<ListState> = bookmarks.observeAll()
        .map { list -> ListState(list.map { ListRow(it.id, rowTitle(it.title, it.url), it.url) }) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ListState())

    private val source: BookmarkSource = bookmarks

    fun activate(url: String) {
        tabManager.openTab(url, activate = true)
        navigator.push(Screen.Browse(url))
    }

    fun delete(url: String) {
        viewModelScope.launch {
            source.findByUrl(url)?.let { source.delete(it) }
        }
    }
}

@HiltViewModel
class HistoryViewModel @Inject constructor(
    history: HistorySource,
    private val navigator: Navigator,
    private val tabManager: TabManager = TabManager(),
) : ViewModel() {
    val state: StateFlow<ListState> = history.all()
        .map { list -> ListState(list.map { ListRow(it.id, rowTitle(it.title, it.url), it.url) }) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ListState())

    private val source: HistorySource = history

    fun activate(url: String) {
        tabManager.openTab(url, activate = true)
        navigator.push(Screen.Browse(url))
    }

    fun clearAll() {
        viewModelScope.launch { source.clear() }
    }
}
