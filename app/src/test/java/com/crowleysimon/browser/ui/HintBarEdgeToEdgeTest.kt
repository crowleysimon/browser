package com.crowleysimon.browser.ui

import com.crowleysimon.browser.testing.robots.v2screens.HintBarEdgeToEdgeRobot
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
 * Hosts [com.crowleysimon.browser.ui.screens.lists.ListContent] (which carries
 * a non-empty `More` HintBar and needs no Hilt) inside the real [BrowserRootShell].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HintBarEdgeToEdgeTest {
    @get:Rule
    val hintBar = HintBarEdgeToEdgeRobot()

    @Test
    fun theHintBarBackgroundReachesTheBottomOfTheScreen() {
        val navBarPx = 96

        hintBar.showBookmarksWithNavigationBarInset(navBarPx)
        hintBar.assertHintBarBackgroundReachesBottom(navBarPx)
    }
}
