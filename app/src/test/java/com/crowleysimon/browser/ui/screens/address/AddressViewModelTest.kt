package com.crowleysimon.browser.ui.screens.address

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.crowleysimon.browser.data.BookmarkEntity
import com.crowleysimon.browser.data.BookmarkSource
import com.crowleysimon.browser.data.HistoryEntity
import com.crowleysimon.browser.data.HistorySource
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.robots.LegacyScreenTestHarness
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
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

private class FakeHistorySource : HistorySource {
    val rows = MutableStateFlow<List<HistoryEntity>>(emptyList())

    /** When false, [candidates] never emits — as while a slow DB query runs. */
    var candidatesEmit = true

    override fun recents(limit: Int): Flow<List<HistoryEntity>> = rows
    override fun all(): Flow<List<HistoryEntity>> = rows
    override fun candidates(query: String): Flow<List<HistoryEntity>> =
        if (candidatesEmit) {
            MutableStateFlow(rows.value.filter { it.url.contains(query, true) || it.title.contains(query, true) })
        } else {
            MutableSharedFlow()
        }
    override suspend fun recordVisit(url: String, title: String) {}
    override suspend fun clear() {}
}

private class FakeBookmarkSource : BookmarkSource {
    val rows = MutableStateFlow<List<BookmarkEntity>>(emptyList())

    /** When false, [candidates] never emits — as while a slow DB query runs. */
    var candidatesEmit = true

    override fun observeAll(): Flow<List<BookmarkEntity>> = rows
    override fun candidates(query: String): Flow<List<BookmarkEntity>> =
        if (candidatesEmit) {
            MutableStateFlow(rows.value.filter { it.url.contains(query, true) || it.title.contains(query, true) })
        } else {
            MutableSharedFlow()
        }
    override suspend fun save(url: String, title: String) {}
    override suspend fun delete(entity: BookmarkEntity) {}
    override suspend fun findByUrl(url: String): BookmarkEntity? = null
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AddressViewModelTest {
    @get:Rule
    val compose = LegacyScreenTestHarness()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val history = FakeHistorySource()
    private val bookmarks = FakeBookmarkSource()
    private val navigator = Navigator()
    private lateinit var settings: SettingsStore
    private var tempFile: File? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val file = File.createTempFile("settings-test-", ".preferences_pb")
        file.delete()
        tempFile = file
        val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
            scope = kotlinx.coroutines.CoroutineScope(testDispatcher + kotlinx.coroutines.SupervisorJob()),
            produceFile = { file },
        )
        settings = SettingsStore(dataStore)
    }

    @After
    fun tearDown() {
        tempFile?.delete()
        Dispatchers.resetMain()
    }

    private fun vm(): AddressViewModel =
        AddressViewModel(history, bookmarks, settings, navigator)

    @Test
    fun textChange_updatesTextAndSuggestions() {
        history.rows.value = listOf(
            HistoryEntity("h1", "https://news.example.com", "News", 5),
            HistoryEntity("h2", "https://shop.example.com", "Shop", 4),
        )
        val viewModel = vm()
        viewModel.onTextChange("news")
        compose.waitForIdle()
        assertEquals("news", viewModel.state.value.text)
        // Row zero is the typed action; the matching history row stays below.
        assertEquals(
            listOf("https://news.example.com"),
            viewModel.state.value.suggestions.drop(1).map { it.url },
        )
    }

    @Test
    fun typing_publishesTextSynchronouslyEvenWhenCandidatesNeverEmit() {
        // Probe regression: under fast T9 input a keystroke was swallowed and
        // an earlier one moved to the end ("en.wiipedia.orgk"), because the
        // controlled field's text waited on the suggestion query. Type the
        // address one character at a time while both candidate sources stay
        // silent: every prefix must be visible immediately.
        history.candidatesEmit = false
        bookmarks.candidatesEmit = false
        val viewModel = vm()
        compose.waitForIdle()

        val target = "en.wikipedia.org"
        var typed = ""
        for (char in target) {
            typed += char
            viewModel.onTextChange(typed)
            assertEquals(typed, viewModel.state.value.text)
        }
        compose.waitForIdle()
        assertEquals(target, viewModel.state.value.text)
    }

    @Test
    fun activate_withSelectedSuggestion_pushesBrowseWithItsUrl() {
        history.rows.value = listOf(HistoryEntity("h1", "https://news.example.com", "News", 5))
        val viewModel = vm()
        viewModel.onTextChange("news")
        compose.waitForIdle()
        // Row zero is the synthesized search; the matching history is row one.
        viewModel.activateFocused(viewModel.state.value.suggestions[1])
        assertEquals(Screen.Browse("https://news.example.com"), navigator.top)
    }

    @Test
    fun activate_typedUrlBeatsStaleHistorySuggestion() {
        // Probe regression: an earlier search for http://example.com left this
        // DuckDuckGo row in history, and typing the bare domain matches it. OK
        // on the field activates suggestions.getOrNull(selected) with the
        // selection still on the auto-selected first row, so that row must be
        // the typed destination, not the stale search.
        history.rows.value = listOf(
            HistoryEntity(
                "h1",
                "https://html.duckduckgo.com/html/?q=http%3A%2F%2Fexample.com",
                "example.com at DuckDuckGo",
                5,
            ),
        )
        val viewModel = vm()
        viewModel.onTextChange("example.com")
        compose.waitForIdle()

        viewModel.activateFocused(viewModel.state.value.suggestions.getOrNull(0))

        assertEquals(Screen.Browse("https://example.com"), navigator.top)
    }

    @Test
    fun activate_movedSelectionStillOpensTheChosenRow() {
        val staleUrl = "https://html.duckduckgo.com/html/?q=http%3A%2F%2Fexample.com"
        history.rows.value = listOf(
            HistoryEntity("h1", staleUrl, "example.com at DuckDuckGo", 5),
        )
        val viewModel = vm()
        viewModel.onTextChange("example.com")
        compose.waitForIdle()

        // With the typed URL synthesized as the first row, the stale match sits
        // second: a user who moved the selection onto it opens that row, not
        // the typed text.
        viewModel.activateFocused(viewModel.state.value.suggestions[1])

        assertEquals(Screen.Browse(staleUrl), navigator.top)
    }

    @Test
    fun activate_withPlainText_pushesSearchUrl() {
        val viewModel = vm()
        viewModel.onTextChange("hello world")
        compose.waitForIdle()
        viewModel.activateFocused()
        assertEquals(
            Screen.Browse("https://html.duckduckgo.com/html/?q=hello+world"),
            navigator.top,
        )
    }

    @Test
    fun typedActionIsRowZero_andActivatingItSearchesPlainTextOrOpensAUrl() {
        // Probe 0018/0032: typing "hell" showed only the matching history row,
        // so OK on the field replayed that page instead of searching. The
        // typed intent must be row zero, with history kept below it.
        history.rows.value = listOf(
            HistoryEntity("h1", "https://hell.example/", "Hell page", 5),
        )
        val viewModel = vm()
        viewModel.onTextChange("hell")
        compose.waitForIdle()

        assertEquals(
            "https://html.duckduckgo.com/html/?q=hell",
            viewModel.state.value.suggestions[0].url,
        )
        assertEquals("https://hell.example/", viewModel.state.value.suggestions[1].url)

        viewModel.activateFocused(viewModel.state.value.suggestions[0])
        assertEquals(
            Screen.Browse("https://html.duckduckgo.com/html/?q=hell"),
            navigator.top,
        )

        // A typed URL is the other label for the same row, and activation still
        // uses the normalized URL rather than the raw text.
        viewModel.onTextChange("hell.example")
        compose.waitForIdle()

        assertEquals("https://hell.example", viewModel.state.value.suggestions[0].url)
        viewModel.activateFocused(viewModel.state.value.suggestions[0])
        assertEquals(Screen.Browse("https://hell.example"), navigator.top)
    }

    @Test
    fun activate_replacesExistingBrowseInsteadOfStacking() {
        navigator.push(Screen.Browse("https://old.com"))
        navigator.push(Screen.Address)
        history.rows.value = listOf(HistoryEntity("h1", "https://new.com", "New", 5))
        val viewModel = vm()
        viewModel.onTextChange("new")
        compose.waitForIdle()
        // Row zero is the typed action; the matching history is row one.
        viewModel.activateFocused(viewModel.state.value.suggestions[1])
        // Browse reused in place, Address popped: Back means previous screen.
        assertEquals(Screen.Browse("https://new.com"), navigator.top)
        assertEquals(2, navigator.stack.size)
    }
}
