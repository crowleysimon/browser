package com.crowleysimon.browser.testing.robots

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.crowleysimon.browser.MainActivity
import org.junit.Assert.assertTrue
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * The one Compose-rule owner for Browser's test robots. Concrete subclasses keep
 * the factory generation used by the original test, including its dispatcher.
 */
open class ComposeRobot<R : ComposeTestRule>(
    protected val composeRule: R,
) : TestRule {
    final override fun apply(base: Statement, description: Description): Statement =
        composeRule.apply(base, description)

    /** Exact typed rule access for robot helpers; test classes never use this. */
    fun <T> withCompose(action: R.() -> T): T = composeRule.action()

    fun setContent(content: @Composable () -> Unit) {
        check(composeRule is ComposeContentTestRule) { "Content requires a content-capable rule" }
        composeRule.setContent(content)
    }

    fun waitForIdle() = composeRule.waitForIdle()

    fun waitUntil(timeoutMillis: Long = 5_000, condition: () -> Boolean) =
        composeRule.waitUntil(timeoutMillis, condition)

    fun <T> runOnIdle(action: () -> T): T = composeRule.runOnIdle(action)

    fun <T> runOnUiThread(action: () -> T): T = composeRule.runOnUiThread(action)

    /** The original root-geometry assertion, without weakening it to text presence. */
    fun assertHintBarPinned(label: String) = withCompose {
        val rootHeight = onRoot().fetchSemanticsNode().size.height
        val hintTop = onNodeWithText(label).fetchSemanticsNode().positionInRoot.y
        val ratio = hintTop.toFloat() / rootHeight
        assertTrue(
            "hint bar \"$label\" starts at ${"%.0f".format(ratio * 100)}% down a root of " +
                "height $rootHeight; a weighted list puts it at ~82%",
            ratio > 0.75f,
        )
    }
}

/** The original isolated v2 composition and its StandardTestDispatcher. */
open class ScreenTestHarness : ComposeRobot<ComposeContentTestRule>(createComposeRule())

/** The original legacy isolated composition and its UnconfinedTestDispatcher. */
@Suppress("DEPRECATION")
open class LegacyScreenTestHarness : ComposeRobot<ComposeContentTestRule>(
    androidx.compose.ui.test.junit4.createComposeRule(),
)

/** Dialog focus tests intentionally retain the original legacy window host. */
open class LegacyDialogHarness : LegacyScreenTestHarness()

/** The v2 empty rule for an Activity launched through Robolectric by the test. */
open class EmptyComposeTestHarness : ComposeRobot<ComposeTestRule>(createEmptyComposeRule())

/** The legacy empty rule must retain the original external-intent dispatcher. */
@Suppress("DEPRECATION")
open class LegacyEmptyComposeTestHarness : ComposeRobot<ComposeTestRule>(
    androidx.compose.ui.test.junit4.createEmptyComposeRule(),
)

/** A real activity host, never a replacement with a generic fake screen. */
open class ActualActivityRobot<A : ComponentActivity>(
    composeRule: AndroidComposeTestRule<ActivityScenarioRule<A>, A>,
) : ComposeRobot<AndroidComposeTestRule<ActivityScenarioRule<A>, A>>(composeRule) {
    val activity: A get() = composeRule.activity

    fun recreateActivity() = composeRule.activityRule.scenario.recreate()

    fun onActivity(action: (A) -> Unit) = composeRule.activityRule.scenario.onActivity(action)
}

/** Browser's real MainActivity through the original v2 factory. */
open class BrowserAppRobot : ActualActivityRobot<MainActivity>(createAndroidComposeRule<MainActivity>())

/** The one intentional legacy activity host used to reach dialog-window key input. */
@Suppress("DEPRECATION")
open class LegacyBrowserAppRobot : ActualActivityRobot<MainActivity>(
    androidx.compose.ui.test.junit4.createAndroidComposeRule<MainActivity>(),
)

/** The real ComponentActivity fixture used by isolated activity-hosted screens. */
open class ComponentActivityRobot : ActualActivityRobot<ComponentActivity>(
    createAndroidComposeRule<ComponentActivity>(),
)
