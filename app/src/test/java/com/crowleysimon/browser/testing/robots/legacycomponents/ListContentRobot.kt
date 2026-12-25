package com.crowleysimon.browser.testing.robots.legacycomponents

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.browser.testing.robots.LegacyScreenTestHarness
import com.crowleysimon.browser.ui.screens.lists.ListContent
import com.crowleysimon.browser.ui.screens.lists.ListRow

class ListContentRobot : LegacyScreenTestHarness() {
    fun showBookmarksContent() {
        setContent {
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
    }

    fun assertBookmarksContent() = withCompose {
        onNodeWithText("1 Mark 1").assertIsDisplayed()
        onNodeWithText("2 Mark 2").assertIsDisplayed()
        onNodeWithText("More").assertExists()
    }

    fun showEmptyHistoryContent() {
        setContent {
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
    }

    fun assertEmptyHistoryContent() = withCompose {
        onNodeWithText("No history yet").assertIsDisplayed()
    }
}
