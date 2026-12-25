package com.crowleysimon.browser.ui.components

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.testing.robots.legacycomponents.UiKitRobot
import com.crowleysimon.family.ui.input.numberedLabel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class UiKitTest {
    @get:Rule
    val uiKit = UiKitRobot()

    @Test
    fun numberedLabel_prefixesPosition() {
        assertEquals("1 Bookmarks", numberedLabel(0, "Bookmarks"))
        assertEquals("9 Settings", numberedLabel(8, "Settings"))
    }

    @Test
    fun hintBar_rendersHintLabelsAndRunsActions() {
        var toggled = false
        uiKit.showHintBar(onMore = { toggled = true })
        uiKit.assertHintLabels()
        uiKit.clickMoreHint()
        assertEquals(true, toggled)
    }

    @Test
    fun filterBar_rendersLabelAndRunsCycleOnTap() {
        var cycles = 0
        uiKit.showFilterBar(onCycle = { cycles++ })
        uiKit.assertFilterLabel()
        uiKit.clickFilter()
        assertEquals(1, cycles)
    }

    @Test
    fun confirmDialog_focusesCancelByDefault() {
        uiKit.showConfirmDialog()
        uiKit.assertCancelFocused()
    }
}
