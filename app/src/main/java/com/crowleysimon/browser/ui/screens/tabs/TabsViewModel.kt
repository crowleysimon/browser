package com.crowleysimon.browser.ui.screens.tabs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

data class TabRow(
    val id: String,
    val title: String,
    val url: String,
    val isActive: Boolean,
)

data class TabsUiState(
    val rows: List<TabRow> = emptyList(),
    val activeIndex: Int = 0,
)

@HiltViewModel
class TabsViewModel @Inject constructor(
    private val tabManager: TabManager,
    private val navigator: Navigator,
) : ViewModel() {

    val state: StateFlow<TabsUiState> = tabManager.state.map { tabsState ->
        TabsUiState(
            rows = tabsState.tabs.map { tab ->
                TabRow(
                    id = tab.id,
                    title = rowTitle(tab.title, tab.url),
                    url = tab.url,
                    isActive = tab.id == tabsState.activeTabId,
                )
            },
            activeIndex = tabsState.activeIndex.coerceAtLeast(0),
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, TabsUiState())

    /** Activates [tabId] and returns to Browse showing that tab. */
    fun selectTab(tabId: String) {
        val tab = tabManager.switchTo(tabId) ?: return
        while (navigator.stack.size > 1 && navigator.top is Screen.Tabs) {
            navigator.pop()
        }
        val browseIndex = navigator.stack.indexOfFirst { it is Screen.Browse }
        if (browseIndex >= 0) {
            navigator.replace(browseIndex, Screen.Browse(tab.url))
        } else {
            navigator.push(Screen.Browse(tab.url))
        }
    }

    /** Opens Address in new-tab mode so the submitted destination creates a tab. */
    fun newTab() {
        navigator.pushAddress(prefill = null, newTab = true)
    }

    /**
     * Closes [tabId] and keeps any underlying Browse entry aligned with the
     * surviving active tab (or removes it if no tabs remain).
     */
    fun closeTab(tabId: String) {
        val nextActive = tabManager.closeTab(tabId)
        if (nextActive != null) {
            val browseIndex = navigator.stack.indexOfFirst { it is Screen.Browse }
            if (browseIndex >= 0) {
                navigator.replace(browseIndex, Screen.Browse(nextActive.url))
            }
        } else {
            navigator.removeWhere { it is Screen.Browse }
        }
    }
}
