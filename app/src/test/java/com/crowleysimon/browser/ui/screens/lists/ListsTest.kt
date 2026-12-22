package com.crowleysimon.browser.ui.screens.lists

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.FakeBookmarkSource
import com.crowleysimon.browser.FakeHistorySource
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.ui.tabs.TabManager
import com.crowleysimon.browser.ui.screens.more.MoreAction
import com.crowleysimon.browser.ui.screens.more.MoreViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ListsViewModelTest {
    @get:Rule
    val compose = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val history = FakeHistorySource()
    private val bookmarks = FakeBookmarkSource()
    private val navigator = Navigator()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        history.rows.value = (1..3).map {
            com.crowleysimon.browser.data.HistoryEntity("h$it", "https://p$it.org", "Page $it", it.toLong())
        }
        bookmarks.rows.value = (1..2).map {
            com.crowleysimon.browser.data.BookmarkEntity("b$it", "https://bm$it.org", "Mark $it", it.toLong(), it.toLong())
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun bookmarks_rowsExposed_activatePushesBrowse() {
        val viewModel = BookmarksViewModel(bookmarks, navigator)
        compose.waitForIdle()
        assertEquals(2, viewModel.state.value.rows.size)
        viewModel.activate(viewModel.state.value.rows[0].url)
        assertEquals(Screen.Browse("https://bm1.org"), navigator.top)
    }

    @Test
    fun bookmarks_activateSameUrlTwice_reusesExistingTab() {
        val tabs = TabManager()
        val viewModel = BookmarksViewModel(bookmarks, navigator, tabs)
        compose.waitForIdle()
        val url = viewModel.state.value.rows[0].url

        viewModel.activate(url)
        val first = tabs.state.value.activeTab
        viewModel.activate(url)

        assertEquals(1, tabs.state.value.count)
        assertEquals(first?.id, tabs.state.value.activeTabId)
    }

    @Test
    fun history_activateSameUrlTwice_reusesExistingTab() {
        val tabs = TabManager()
        val viewModel = HistoryViewModel(history, navigator, tabs)
        compose.waitForIdle()
        val url = viewModel.state.value.rows[0].url

        viewModel.activate(url)
        val first = tabs.state.value.activeTab
        viewModel.activate(url)

        assertEquals(1, tabs.state.value.count)
        assertEquals(first?.id, tabs.state.value.activeTabId)
    }

    @Test
    fun bookmarks_delete_removesRow() {
        val viewModel = BookmarksViewModel(bookmarks, navigator)
        compose.waitForIdle()
        val row = viewModel.state.value.rows[0]
        viewModel.delete(row.url)
        compose.waitForIdle()
        assertEquals(1, viewModel.state.value.rows.size)
        assertEquals(1, bookmarks.deleted.size)
    }

    @Test
    fun blankTitleRows_showHost_forHistoryAndBookmarks_realTitlesUntouched() {
        val url = "https://theguardian.com/au"
        history.rows.value = listOf(
            com.crowleysimon.browser.data.HistoryEntity("h1", url, "", 1),
            com.crowleysimon.browser.data.HistoryEntity(
                "h2",
                "https://example.com/news",
                "Example News",
                2,
            ),
        )
        bookmarks.rows.value = listOf(
            com.crowleysimon.browser.data.BookmarkEntity("b1", url, "", 1, 1),
            com.crowleysimon.browser.data.BookmarkEntity(
                "b2",
                "https://example.com/saved",
                "Saved page",
                2,
                2,
            ),
        )

        val historyViewModel = HistoryViewModel(history, navigator)
        val bookmarksViewModel = BookmarksViewModel(bookmarks, navigator)
        compose.waitForIdle()

        assertEquals("theguardian.com", historyViewModel.state.value.rows[0].title)
        assertEquals("Example News", historyViewModel.state.value.rows[1].title)
        assertEquals("theguardian.com", bookmarksViewModel.state.value.rows[0].title)
        assertEquals("Saved page", bookmarksViewModel.state.value.rows[1].title)
    }

    @Test
    fun history_rowsExposed_clearWipes() {
        val viewModel = HistoryViewModel(history, navigator)
        compose.waitForIdle()
        assertEquals(3, viewModel.state.value.rows.size)
        viewModel.clearAll()
        compose.waitForIdle()
        assertEquals(0, viewModel.state.value.rows.size)
        assertEquals(1, history.cleared)
    }

    @Test
    fun more_rowsFollowFilter_andRouting() {
        val viewModel = MoreViewModel(history, bookmarks, navigator)
        compose.waitForIdle()
        viewModel.openFor(HomeFilter.RECENTS, focusedUrl = null)
        compose.waitForIdle()
        assertEquals(
            listOf(
                MoreAction.BOOKMARKS,
                MoreAction.HISTORY,
                MoreAction.SETTINGS,
                MoreAction.CLEAR_HISTORY,
            ),
            viewModel.state.value.rows.map { it.action },
        )
        viewModel.activate(0) // Bookmarks
        assertEquals(Screen.Bookmarks, navigator.top)
        viewModel.openFor(HomeFilter.BOOKMARKS, focusedUrl = "https://bm1.org")
        compose.waitForIdle()
        assertEquals(
            listOf(
                MoreAction.BOOKMARKS,
                MoreAction.HISTORY,
                MoreAction.SETTINGS,
                MoreAction.DELETE_BOOKMARK,
            ),
            viewModel.state.value.rows.map { it.action },
        )
        viewModel.activate(3) // Delete bookmark → confirm pending
        assertEquals(true, viewModel.state.value.pendingConfirm)
        viewModel.confirmDelete()
        compose.waitForIdle()
        assertEquals(1, bookmarks.deleted.size)
        assertEquals(false, viewModel.state.value.pendingConfirm)
    }

    @Test
    fun more_cancelDelete_leavesRowIntact() {
        val viewModel = MoreViewModel(history, bookmarks, navigator)
        compose.waitForIdle()
        viewModel.openFor(HomeFilter.BOOKMARKS, focusedUrl = "https://bm1.org")
        compose.waitForIdle()
        viewModel.activate(3)
        viewModel.cancelDelete()
        compose.waitForIdle()
        assertEquals(0, bookmarks.deleted.size)
        assertEquals(4, viewModel.state.value.rows.size)
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ListContentTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun bookmarksContent_rendersNumberedRowsAndEmptyState() {
        compose.setContent {
            ListContent(
                title = "Bookmarks",
                emptyTitle = "No bookmarks yet",
                emptyHint = "",
                rows = listOf(
                    ListRow(id = "b1", title = "Mark 1", url = "https://bm1.org"),
                    ListRow(id = "b2", title = "Mark 2", url = "https://bm2.org"),
                ),
                selected = 0,
                onSelectedChange = {},
                onActivate = {},
                onMore = {},
            )
        }
        compose.onNodeWithText("1 Mark 1").assertIsDisplayed()
        compose.onNodeWithText("2 Mark 2").assertIsDisplayed()
        compose.onNodeWithText("More").assertExists()
    }

    @Test
    fun listContent_showsEmptyState() {
        compose.setContent {
            ListContent(
                title = "History",
                emptyTitle = "No history yet",
                emptyHint = "",
                rows = emptyList(),
                selected = 0,
                onSelectedChange = {},
                onActivate = {},
                onMore = {},
            )
        }
        compose.onNodeWithText("No history yet").assertIsDisplayed()
    }
}
