package com.crowleysimon.browser.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.browser.data.BookmarkSource
import com.crowleysimon.browser.data.HistorySource
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.ui.rowTitle
import com.crowleysimon.browser.ui.tabs.TabManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class HomeRow(val id: String, val title: String, val url: String)

data class HomeState(
    val filter: HomeFilter = HomeFilter.RECENTS,
    val bookmarks: List<HomeRow> = emptyList(),
    val recents: List<HomeRow> = emptyList(),
    val current: List<HomeRow> = emptyList(),
    val tabCount: Int = 0,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    history: HistorySource,
    bookmarks: BookmarkSource,
    private val navigator: Navigator,
    private val tabManager: TabManager = TabManager(),
) : ViewModel() {
    private val _filter = MutableStateFlow(HomeFilter.RECENTS)

    private val bookmarkRows = bookmarks.observeAll().map { list ->
        list.map { HomeRow(it.id, rowTitle(it.title, it.url), it.url) }
    }
    private val recentRows = history.recents(RECENTS_LIMIT).map { list ->
        list.map { HomeRow(it.id, rowTitle(it.title, it.url), it.url) }
    }

    // Eager: the screen must render real data on its first frame (cold start ≤ 1 s).
    val state: StateFlow<HomeState> = combine(
        _filter,
        bookmarkRows,
        recentRows,
        tabManager.state,
    ) { filter, bm, rec, tabs ->
        HomeState(
            filter = filter,
            bookmarks = bm,
            recents = rec,
            current = if (filter == HomeFilter.BOOKMARKS) bm else rec,
            tabCount = tabs.count,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeState())

    fun selectFilter(left: Boolean) {
        _filter.value = _filter.value.cycle(left)
    }

    fun activate(url: String) {
        tabManager.openTab(url, activate = true)
        navigator.push(Screen.Browse(url))
    }

    fun openTabs() {
        navigator.push(Screen.Tabs)
    }

    fun pushMore(focusedUrl: String?) {
        navigator.push(Screen.More(_filter.value, focusedUrl))
    }

    fun openAddress() {
        navigator.push(Screen.Address)
    }

    companion object {
        const val RECENTS_LIMIT = 50
    }
}

/** Two filters for now — both directions cycle to the other one. */
fun HomeFilter.cycle(left: Boolean): HomeFilter {
    return when (this) {
        HomeFilter.BOOKMARKS -> HomeFilter.RECENTS
        HomeFilter.RECENTS -> HomeFilter.BOOKMARKS
    }
}
