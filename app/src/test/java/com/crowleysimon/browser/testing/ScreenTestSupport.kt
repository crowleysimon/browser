package com.crowleysimon.browser.testing

import android.content.Context
import androidx.annotation.StringRes
import androidx.test.core.app.ApplicationProvider

/**
 * Resolves a string resource the way the screen under test will, so a copy
 * change moves the expectation with it instead of breaking a render test for
 * the wrong reason. Prefer this over pasting expected English inline.
 */
fun str(@StringRes id: Int): String =
    ApplicationProvider.getApplicationContext<Context>().getString(id)

/*
 * The original root-geometry assertion lives in ComposeRobot. It retains the
 * ratio and error text while the rule and its typed selectors stay in robots.
 */
