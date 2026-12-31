package com.crowleysimon.browser.ui.screens.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.FakeBookmarkSource
import com.crowleysimon.browser.FakeHistorySource
import com.crowleysimon.browser.R
import com.crowleysimon.browser.data.BookmarkEntity
import com.crowleysimon.browser.data.HistoryEntity
import com.crowleysimon.browser.testing.assertHintBarPinned
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.LocalAppController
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
    val compose = createComposeRule()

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
        compose.setContent {
            CompositionLocalProvider(LocalAppController provides controller) {
                HomeScreen(viewModel = viewModel)
            }
        }
        compose.waitForIdle()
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
        compose.onNodeWithText(str(R.string.app_name)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.home_subtitle_recents), substring = true)
            .assertIsDisplayed()
        compose.onNodeWithText(str(R.string.home_address)).assertIsDisplayed()
        // Recents is the default filter; both peer chips are visible and the
        // active one carries the selected mark.
        compose.onNodeWithText(str(R.string.home_filter_recents))
            .assertIsDisplayed()
            .assertIsSelected()
        compose.onNodeWithText(str(R.string.home_filter_bookmarks))
            .assertIsDisplayed()
            .assertIsNotSelected()
        // Unbounded Recents stream omits 1–9 index chips so titles get full width.
        compose.onNodeWithText("Alpha").assertIsDisplayed()
        compose.onNodeWithText("Beta").assertIsDisplayed()
        compose.onNodeWithText(str(R.string.hint_more)).assertIsDisplayed()
        compose.assertHintBarPinned(str(R.string.hint_more))
    }

    @Test
    fun homeScreen_noHistory_showsTheRecentsEmptyState() {
        show()

        // An empty database must explain itself, not render a blank list.
        compose.onNodeWithText(str(R.string.home_empty_recents)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.home_empty_recents_hint)).assertIsDisplayed()
    }

    @Test
    fun homeScreen_moreHint_pushesTheMoreScreenForTheFocusedRow() {
        history.rows.value = listOf(
            HistoryEntity("h1", "https://a.org", "Alpha", 1),
        )
        show()

        compose.onNodeWithText(str(R.string.hint_more)).performClick()
        compose.waitForIdle()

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

        compose.onNodeWithText(str(R.string.home_address)).performClick()
        compose.waitForIdle()

        assertEquals(Screen.Address, navigator.top)
    }

    @Test
    fun homeScreen_tappingBookmarksMovesFocusFromAddressToFilterOnly() {
        show()

        // Address owns focus on entry; tapping a tab must move real focus to
        // the tab bar so the address row drops its focus ring.
        compose.onNodeWithText(str(R.string.home_address)).assertIsSelected()
        compose.onNodeWithText(str(R.string.home_filter_bookmarks)).performClick()
        compose.waitForIdle()

        compose.onNodeWithText(str(R.string.home_filter_bookmarks)).assertIsSelected()
        compose.onNodeWithTag("home-tabs-focused").assertIsDisplayed()
        compose.onNodeWithText(str(R.string.home_address)).assertIsNotSelected()
    }

    @Test
    fun homeScreen_tappingTheBookmarksChipSwapsTheList() {
        bookmarks.rows.value = listOf(
            BookmarkEntity("b1", "https://wiki.org", "Wiki", 1, 1),
        )
        show()

        compose.onNodeWithText(str(R.string.home_filter_bookmarks)).performClick()
        compose.waitForIdle()

        // Selecting a peer chip must swap the selection, the header subtitle
        // and the rows together — a highlight without a filter change would
        // still show recents.
        compose.onNodeWithText(str(R.string.home_filter_bookmarks)).assertIsSelected()
        compose.onNodeWithText(str(R.string.home_subtitle_bookmarks), substring = true)
            .assertIsDisplayed()
        compose.onNodeWithText("1 Wiki").assertIsDisplayed()
    }
}
