package com.crowleysimon.browser.testing.robots.v2screens

import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.crowleysimon.browser.R
import com.crowleysimon.browser.testing.robots.ScreenTestHarness
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.BrowserRootShell
import com.crowleysimon.browser.ui.screens.lists.ListContent
import com.crowleysimon.browser.ui.theme.BrowserTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals

class HintBarEdgeToEdgeRobot : ScreenTestHarness() {
    fun showBookmarksWithNavigationBarInset(navBarPx: Int) {
        setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.WindowInsets(
                    WindowInsetsCompat.Builder()
                        .setInsets(
                            WindowInsetsCompat.Type.navigationBars(),
                            Insets.of(0, 0, 0, navBarPx),
                        )
                        .build(),
                ),
            ) {
                BrowserTheme {
                    BrowserRootShell {
                        ListContent(
                            title = str(R.string.bookmarks_title),
                            emptyTitle = str(R.string.bookmarks_empty),
                            rows = emptyList(),
                            selected = 0,
                            onSelectedChange = {},
                            onActivate = {},
                            onMore = {},
                        )
                    }
                }
            }
        }
    }

    fun assertHintBarBackgroundReachesBottom(navBarPx: Int) = withCompose {
        waitUntilAtLeastOneExists(
            hasText(str(R.string.bookmarks_title)),
            timeoutMillis = 5_000,
        )

        val pixels = onRoot().captureToImage().toPixelMap()
        val centre = pixels.width / 2
        val bottom = pixels[centre, pixels.height - 2]
        // Inset above the bottom edge: inside the hint bar whether or not the
        // bar covers the navigation-bar strip (its text sits above it either
        // way), so this is the bar's own colour.
        val insideTheHintBar = pixels[centre, pixels.height - navBarPx - 2]
        val screenBackground = pixels[pixels.width - 2, 2]

        assertNotEquals(
            "the screen background must be visible somewhere other than the bar",
            screenBackground,
            insideTheHintBar,
        )
        assertEquals(
            "the hint bar's colour must extend down to the bottom of the screen",
            insideTheHintBar,
            bottom,
        )
    }
}
