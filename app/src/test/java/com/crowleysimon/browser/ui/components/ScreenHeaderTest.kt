package com.crowleysimon.browser.ui.components

import com.crowleysimon.browser.testing.robots.v2screens.ScreenHeaderRobot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenHeaderTest {
    @get:Rule
    val screenHeader = ScreenHeaderRobot()

    @Test
    fun aLongTitleAndSubtitleEachStayOnOneLineAtTheBindingWidth() {
        screenHeader.showLongTitleAndSubtitle()

        screenHeader.assertLongTitleAndSubtitleGeometry()
    }

    @Test
    fun aTitleOnlyHeaderStaysOnOneLineAtTheBindingWidth() {
        screenHeader.showTitleOnly()

        screenHeader.assertTitleOnlyGeometry()
    }

    @Test
    fun aShortTitleLetsTheSubtitleUseTheRestOfTheRow() {
        screenHeader.showShortTitleAndSubtitle()

        screenHeader.assertShortTitleSubtitleGeometry()
    }
}
