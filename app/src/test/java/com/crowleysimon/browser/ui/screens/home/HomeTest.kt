package com.crowleysimon.browser.ui.screens.home

import android.os.Bundle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.data.BookmarkEntity
import com.crowleysimon.browser.data.BookmarkSource
import com.crowleysimon.browser.data.HistoryEntity
import com.crowleysimon.browser.data.HistorySource
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.ui.tabs.TabManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Fake sources so the ViewModel test runs on the plain JVM. */
private class FakeHistorySource : HistorySource {
    val rows = MutableStateFlow<List<HistoryEntity>>(emptyList())
    override fun recents(limit: Int): Flow<List<HistoryEntity>> = rows
    override fun all(): Flow<List<HistoryEntity>> = rows
    override fun candidates(query: String): Flow<List<HistoryEntity>> = rows
    override suspend fun recordVisit(url: String, title: String) {}
    override suspend fun clear() {}
}

private class FakeBookmarkSource : BookmarkSource {
    val rows = MutableStateFlow<List<BookmarkEntity>>(emptyList())
    override fun observeAll(): Flow<List<BookmarkEntity>> = rows
    override fun candidates(query: String): Flow<List<BookmarkEntity>> = rows
    override suspend fun save(url: String, title: String) {}
    override suspend fun delete(entity: BookmarkEntity) {}
    override suspend fun findByUrl(url: String): BookmarkEntity? = null
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HomeViewModelTest {
    @get:Rule
    val compose = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val history = FakeHistorySource()
    private val bookmarks = FakeBookmarkSource()
    private val navigator = Navigator()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun vm(): HomeViewModel =
        HomeViewModel(history, bookmarks, navigator)

    @Test
    fun defaultFilter_isRecents_andShowsRecents() {
        history.rows.value = listOf(HistoryEntity("h1", "https://a.com", "A", 1))
        val viewModel = vm()
        compose.waitForIdle()
        assertEquals(HomeFilter.RECENTS, viewModel.state.value.filter)
        assertEquals("A", viewModel.state.value.current.firstOrNull()?.title)
    }

    @Test
    fun urlOrBlankTitle_showsHostAsTitleWithFullUrlBelow() {
        val url = "https://html.duckduckgo.com/html/?q=zzzz"
        history.rows.value = listOf(
            HistoryEntity("h1", url, url, 1),
            HistoryEntity("h2", url, "", 2),
            HistoryEntity("h3", url, "DuckDuckGo", 3),
        )
        val viewModel = vm()
        compose.waitForIdle()
        val rows = viewModel.state.value.current

        // A title that repeats the URL, or has none at all, falls back to the
        // host so the row title is not the same text as the muted URL below.
        assertEquals("html.duckduckgo.com", rows[0].title)
        assertEquals("html.duckduckgo.com", rows[1].title)
        assertEquals(url, rows[0].url)
        assertEquals(url, rows[1].url)

        // A real title is left untouched.
        assertEquals("DuckDuckGo", rows[2].title)
        assertEquals(url, rows[2].url)
    }

    @Test
    fun selectFilter_togglesBetweenRecentsAndBookmarks() {
        bookmarks.rows.value = listOf(BookmarkEntity("b1", "https://b.com", "B", 1, 1))
        val viewModel = vm()
        compose.waitForIdle()
        viewModel.selectFilter(left = true)
        assertEquals(HomeFilter.BOOKMARKS, viewModel.state.value.filter)
        assertEquals("B", viewModel.state.value.current.firstOrNull()?.title)
        viewModel.selectFilter(left = true)
        assertEquals(HomeFilter.RECENTS, viewModel.state.value.filter)
        viewModel.selectFilter(left = false)
        assertEquals(HomeFilter.BOOKMARKS, viewModel.state.value.filter)
    }

    @Test
    fun activate_pushesBrowseWithUrl() {
        val viewModel = vm()
        viewModel.activate("https://a.com")
        assertEquals(Screen.Browse("https://a.com"), navigator.top)
    }

    @Test
    fun activate_sameUrlTwice_reusesExistingTab() {
        val tabs = TabManager()
        val existing = tabs.openTab("https://a.com")
        tabs.updateActiveTab(title = "A")
        tabs.saveWebViewState(existing.id, Bundle().apply { putString("k", "v") })
        val viewModel = HomeViewModel(history, bookmarks, navigator, tabs)
        compose.waitForIdle()

        viewModel.activate("https://a.com")
        viewModel.activate("https://a.com")
        compose.waitForIdle()

        assertEquals(1, tabs.state.value.count)
        assertEquals(1, viewModel.state.value.tabCount)
        assertEquals(existing.id, tabs.state.value.activeTabId)
        assertEquals("A", tabs.state.value.activeTab?.title)
        assertEquals("v", tabs.getWebViewState(existing.id)?.getString("k"))
    }

    @Test
    fun pushMore_pushesMoreForCurrentFilter() {
        val viewModel = vm()
        viewModel.pushMore(null)
        assertEquals(Screen.More(HomeFilter.RECENTS), navigator.top)    }

    @Test
    fun openAddress_pushesAddress() {
        val viewModel = vm()
        viewModel.openAddress()
        assertEquals(Screen.Address, navigator.top)
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HomeContentTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun home_rendersHeaderAddressFilterRowsAndHints() {
        val state = HomeState(
            filter = HomeFilter.BOOKMARKS,
            bookmarks = listOf(
                HomeRow(id = "1", title = "Wiki", url = "https://wiki.org"),
                HomeRow(id = "2", title = "Mail", url = "https://mail.org"),
            ),
            recents = emptyList(),
            current = listOf(
                HomeRow(id = "1", title = "Wiki", url = "https://wiki.org"),
                HomeRow(id = "2", title = "Mail", url = "https://mail.org"),
            ),
        )
        compose.setContent {
            HomeContent(
                state = state,
                selected = 0,
                addressRowFocused = false,
                filterFocused = false,
                onSelectedChange = {},
                onAddressRowFocusedChange = {},
                onFilterFocusedChange = {},
                onActivateRow = {},
                onOpenAddress = {},
                onCycleFilter = {},
                onMore = {},
            )
        }
        compose.onNodeWithText("Address · Search").assertIsDisplayed()
        // Both filters stay visible as peer chips, with the active one marked.
        compose.onNodeWithText("Recents").assertIsDisplayed()
        compose.onNodeWithText("Bookmarks").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("1 Wiki").assertIsDisplayed()
        compose.onNodeWithText("2 Mail").assertIsDisplayed()
        compose.onNodeWithText("More").assertExists()
    }

    @Test
    fun twoHundredDpWidth_showsBothFiltersAndLeftSelectsBookmarks() {
        val filter = mutableStateOf(HomeFilter.RECENTS)
        val filterFocus = FocusRequester()
        compose.setContent {
            Box(Modifier.size(width = 200.dp, height = 400.dp)) {
                HomeContent(
                    state = HomeState(filter = filter.value),
                    selected = 0,
                    addressRowFocused = false,
                    filterFocused = true,
                    onSelectedChange = {},
                    onAddressRowFocusedChange = {},
                    onFilterFocusedChange = {},
                    onActivateRow = {},
                    onOpenAddress = {},
                    onCycleFilter = {
                        filter.value = if (filter.value == HomeFilter.RECENTS) {
                            HomeFilter.BOOKMARKS
                        } else {
                            HomeFilter.RECENTS
                        }
                    },
                    onMore = {},
                    filterFocus = filterFocus,
                )
            }
        }

        // Both choices must name themselves even in the narrow 200 dp bar: a
        // single "Recents" pill leaves Bookmarks reachable but invisible.
        compose.onNodeWithText("Recents").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("Bookmarks").assertIsDisplayed()
        // Seeing both chips is not enough to know the D-pad swaps them; the
        // focused filter bar names that action in the hint bar.
        compose.onNodeWithText("Filter").assertIsDisplayed()

        compose.runOnIdle { filterFocus.requestFocus() }
        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        compose.waitForIdle()

        assertEquals(HomeFilter.BOOKMARKS, filter.value)
        compose.onNodeWithText("Bookmarks").assertIsSelected()
    }
}
