package com.crowleysimon.browser.ui.screens.more

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.testing.robots.legacycomponents.MoreScreenRobot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * MoreScreen has only obvious list actions (numbered rows + Back), so its
 * HintBar passes an empty list and hides the dock completely.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MoreScreenHintBarLayoutTest {
    @get:Rule
    val more = MoreScreenRobot()

    @Test
    fun moreScreen_hidesHintBarWhenOnlyObviousActionsExist() {
        more.show(focusedUrl = "https://bm1.org")

        more.assertOnlyObviousActions()
    }
}
