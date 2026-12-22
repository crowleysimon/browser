package com.crowleysimon.browser.ui.screens.browse

import com.crowleysimon.browser.web.DiscoveredFeed
import com.crowleysimon.browser.web.FeedType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageMoreRowsTest {

    private fun feed(index: Int) = DiscoveredFeed(
        url = "https://example.test/feed-$index.xml",
        title = "Feed $index",
        type = FeedType.RSS,
    )

    @Test
    fun settingsIsTheLastRowInWebAndReaderModes() {
        val webRows = buildPageMoreRows(BrowseState(url = "https://example.test/"))
        assertEquals(PageMoreRow.Settings, webRows.last())

        val readerRows = buildPageMoreRows(
            BrowseState(url = "https://example.test/", mode = BrowseMode.READER),
        )
        assertEquals(PageMoreRow.Settings, readerRows.last())

        val feedRows = buildPageMoreRows(
            BrowseState(url = "https://example.test/", feeds = listOf(feed(1))),
        )
        assertEquals(PageMoreRow.Settings, feedRows.last())
    }

    @Test
    fun settingsKeepsItsSlotWhenManyFeedsAreDiscovered() {
        val rows = buildPageMoreRows(
            BrowseState(url = "https://example.test/", feeds = (1..9).map(::feed)),
        )

        assertEquals(9, rows.size)
        assertTrue(rows.last() == PageMoreRow.Settings)
    }
}
