package com.crowleysimon.browser.ui.screens.home

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.FakeBookmarkSource
import com.crowleysimon.browser.FakeHistorySource
import com.crowleysimon.browser.data.BookmarkEntity
import com.crowleysimon.browser.data.HistoryEntity
import com.crowleysimon.browser.testing.robots.legacycomponents.HomeScreenRobot
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.HardwareKey
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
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

/**
 * HomeScreen (the stateful wrapper) had no render test — only HomeContent
 * did, with a hand-built state. This drives the real ViewModel so the parts
 * the content composable cannot cover get pinned: the filter chip actually
 * following the ViewModel's filter, the empty state, and the `*` override
 * that routes through the AppController.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HomeScreenRenderTest {
    @get:Rule
    val home = HomeScreenRobot()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val history = FakeHistorySource()
    private val bookmarks = FakeBookmarkSource()
    private val navigator = Navigator()
    private lateinit var controller: AppController

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        controller = AppController(navigator)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun show() {
        val viewModel = HomeViewModel(history, bookmarks, navigator)
        home.show(viewModel, controller)
    }

    @Test
    fun homeScreen_rendersHeaderAddressRowNumberedRowsAndHints() {
        history.rows.value = listOf(
            HistoryEntity("h1", "https://a.org", "Alpha", 1),
            HistoryEntity("h2", "https://b.org", "Beta", 2),
        )
        show()

        // Header: app name plus the subtitle for the current filter. The
        // header prefixes the subtitle with spaces, so match it as a substring.
        home.assertRecentsContent()
    }

    @Test
    fun homeScreen_noHistory_showsTheRecentsEmptyState() {
        show()

        // An empty database must explain itself, not render a blank list.
        home.assertRecentsEmptyState()
    }

    @Test
    fun homeScreen_moreHint_pushesTheMoreScreenForTheFocusedRow() {
        history.rows.value = listOf(
            HistoryEntity("h1", "https://a.org", "Alpha", 1),
        )
        show()

        home.clickMoreHint()
        home.waitForIdle()

        // The More menu is filter- and row-contextual: it must carry the
        // recents filter and the selected row's URL, or the delete action it
        // offers would act on the wrong bookmark.
        assertEquals(Screen.More(HomeFilter.RECENTS, "https://a.org"), navigator.top)
    }

    @Test
    fun homeScreen_starKey_pushesMoreThroughTheControllersKeyOverride() {
        history.rows.value = listOf(
            HistoryEntity("h1", "https://a.org", "Alpha", 1),
        )
        show()

        // `*` is intercepted by MainActivity and routed to the controller,
        // which the screen claims while it is composed. If the override were
        // missing, AppController's own Home fallback would still push More —
        // but without the focused URL, so the URL is the part under test.
        assertEquals(true, controller.handleKey(HardwareKey.Star))
        assertEquals(Screen.More(HomeFilter.RECENTS, "https://a.org"), navigator.top)
    }

    @Test
    fun homeScreen_addressRowOpensTheAddressScreen() {
        navigator.push(Screen.Home)
        show()

        home.clickAddressRow()
        home.waitForIdle()

        assertEquals(Screen.Address, navigator.top)
    }

    @Test
    fun homeScreen_tappingTheBookmarksChipSwapsTheList() {
        bookmarks.rows.value = listOf(
            BookmarkEntity("b1", "https://wiki.org", "Wiki", 1, 1),
        )
        show()

        home.clickBookmarksFilter()
        home.waitForIdle()

        // Selecting a peer chip must swap the selection, the header subtitle
        // and the rows together — a highlight without a filter change would
        // still show recents.
        home.assertBookmarksContent()
    }
}
