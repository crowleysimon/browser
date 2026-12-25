package com.crowleysimon.browser.ui.screens.more

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.testing.robots.legacycomponents.MoreScreenRobot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Guards the C3 regression: Screen.More must flow into MoreScreen so the
 * menu is populated in production (rows were previously empty forever).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MoreScreenWiringTest {
    @get:Rule
    val more = MoreScreenRobot()

    @Test
    fun moreScreen_populatesRowsFromTheScreenEntry() {
        more.show(focusedUrl = "https://bm1.org")
        more.assertRowsFromFocusedBookmark()
    }

    @Test
    fun moreScreen_withoutFocusedRow_omitsDelete() {
        more.show(focusedUrl = null)
        more.assertDeleteOmitted()
    }
}
