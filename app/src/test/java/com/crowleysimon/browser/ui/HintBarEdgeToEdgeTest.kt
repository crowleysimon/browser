package com.crowleysimon.browser.ui

import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets as OverriddenWindowInsets
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.crowleysimon.browser.R
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.screens.lists.ListContent
import com.crowleysimon.browser.ui.theme.BrowserTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * Edge-to-edge defect: the hint bar's rounded box sat above the navigation-bar
 * inset and the screen background showed through the strip below it. The root
 * now leaves the bottom inset to the hint bar, whose background owns it, so
 * its colour reaches the bottom of the screen.
 *
 * Falsified by padding the root's bottom again (or dropping the bar's inset
 * padding): the bottom row then renders the screen background and the colour
 * comparison fails.
 *
 * Hosts [ListContent] (which carries a non-empty `* More` HintBar and needs no
 * Hilt) inside the real [BrowserRootShell].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HintBarEdgeToEdgeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun theHintBarBackgroundReachesTheBottomOfTheScreen() {
        val navBarPx = 96

        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.OverriddenWindowInsets(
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
        composeRule.waitUntilAtLeastOneExists(
            hasText(str(R.string.bookmarks_title)),
            timeoutMillis = 5_000,
        )

        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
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
