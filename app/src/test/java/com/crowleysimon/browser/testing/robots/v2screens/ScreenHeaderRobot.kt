package com.crowleysimon.browser.testing.robots.v2screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.crowleysimon.browser.testing.robots.ScreenTestHarness
import com.crowleysimon.family.ui.components.ScreenHeader
import org.junit.Assert.assertTrue

class ScreenHeaderRobot : ScreenTestHarness() {
    fun showLongTitleAndSubtitle() {
        setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(200.dp)) {
                    ScreenHeader(
                        title = "Hacker News: Front Page",
                        subtitle = "https://example.com/feeds/a-very-long-feed-url-that-would-wrap-onto-multiple-lines",
                    )
                }
            }
        }
    }

    fun assertLongTitleAndSubtitleGeometry() = withCompose {
        val title = onNode(hasText("Hacker News: Front Page")).getUnclippedBoundsInRoot()
        assertTrue("title wrapped to ${title.height}", title.height < 40.dp)
        val subtitle = onNode(
            hasText(
                "https://example.com/feeds/a-very-long-feed-url-that-would-wrap-onto-multiple-lines",
                substring = true,
            ),
        ).getUnclippedBoundsInRoot()
        assertTrue("subtitle wrapped to ${subtitle.height}", subtitle.height < 24.dp)
    }

    fun showTitleOnly() {
        setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(200.dp)) { ScreenHeader(title = "Hacker News: Front Page") }
            }
        }
    }

    fun assertTitleOnlyGeometry() = withCompose {
        val title = onNode(hasText("Hacker News: Front Page")).getUnclippedBoundsInRoot()
        assertTrue("title wrapped to ${title.height}", title.height < 40.dp)
    }

    fun showShortTitleAndSubtitle() {
        setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(360.dp)) {
                    ScreenHeader(
                        title = "Actions",
                        subtitle = "https://example.com/feeds/a-very-long-feed-url-that-would-wrap-onto-multiple-lines",
                    )
                }
            }
        }
    }

    fun assertShortTitleSubtitleGeometry() = withCompose {
        val subtitle = onNode(
            hasText(
                "https://example.com/feeds/a-very-long-feed-url-that-would-wrap-onto-multiple-lines",
                substring = true,
            ),
        ).getUnclippedBoundsInRoot()
        // 360 dp row, 12 dp side padding = 336 dp content; half of it is 168 dp.
        assertTrue("subtitle stayed capped at ${subtitle.width}", subtitle.width > 200.dp)
    }
}
