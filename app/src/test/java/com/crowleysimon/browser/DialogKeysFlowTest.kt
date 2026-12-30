package com.crowleysimon.browser

import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.crowleysimon.browser.data.BookmarkEntity
import com.crowleysimon.browser.data.BrowserDatabase
import com.crowleysimon.browser.data.stableIdFor
import com.crowleysimon.browser.testing.dispatchKey
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * CTR-07: the destructive dialog's key path, driven through the real
 * activity: Cancel focused on entry, D-pad reaches the confirm button, OK
 * there runs the real deletion, and Call neither confirms nor dismisses.
 *
 * `ConfirmDialogFlowTest` reaches the same dialogs but only by
 * `performClick`, because `Activity.dispatchKeyEvent` cannot reach a dialog
 * *window* (there is no window-manager focus routing in the JVM harness;
 * guidelines §4). What reaches the dialog is the **non-`v2`** compose rule:
 * `performKeyInput` on a node inside the dialog delivers to the focused
 * dialog window, which the `v2` rule does not do (verified family-wide
 * 2026-09-30, and by `ConfirmDialogTest` here). This class is the one place
 * that rule is used for an activity-hosted test; it is deprecated, so the
 * suppression below is deliberate, and if `v2` ever becomes the only option
 * this key path returns to device-only.
 *
 * The fall-through half of the Call contract is asserted here through the
 * real `MainActivity.dispatchKeyEvent`, the same interception point the
 * device uses: with the Clear-history dialog open, Call must leave the
 * navigator on More and the dialog up. The test also pins that the list
 * behind the modal stops advertising a selected row.
 */
// `createAndroidComposeRule` (non-`v2`) is deprecated in favour of
// `junit4.v2.createAndroidComposeRule`, but the v2 rule is the one that does
// not deliver key input to the dialog's window (see the KDoc above), so the
// deprecation is knowingly accepted until v2 can route dialog keys.
@Suppress("DEPRECATION")
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class DialogKeysFlowTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var database: BrowserDatabase

    @Inject
    lateinit var navigator: Navigator

    private val bookmarkUrl = "https://saved.example/"

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            database.bookmarkDao().clearAll()
            database.bookmarkDao().upsert(
                BookmarkEntity(
                    stableIdFor(bookmarkUrl),
                    bookmarkUrl,
                    "Saved page",
                    1_000L,
                    1_000L,
                ),
            )
        }
        awaitText(composeRule.activity.getString(R.string.app_name))
    }

    // ------------------------------------------------------------- helpers

    private fun str(id: Int): String = composeRule.activity.getString(id)

    private fun awaitText(text: String, timeoutMillis: Long = 15_000, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis) {
            composeRule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** One real key press through the activity, then let the composition settle. */
    private fun press(keyCode: Int) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode) }
        composeRule.waitForIdle()
    }

    private fun bookmarkCount() =
        runBlocking { database.bookmarkDao().observeAll().first().size }

    /** Polls from the test thread; the delete writes through a coroutine. */
    private fun awaitCount(expected: Int) {
        repeat(100) {
            composeRule.waitForIdle()
            if (bookmarkCount() == expected) return
            Thread.sleep(20)
        }
        assertEquals("the real table never reached $expected rows", expected, bookmarkCount())
    }

    /** Home → More → Bookmarks → the confirm dialog. */
    private fun openDeleteDialog() {
        press(KeyEvent.KEYCODE_STAR)
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.bookmarks_title))
        awaitText("Saved page", substring = true)
        press(KeyEvent.KEYCODE_STAR)
        awaitText(str(R.string.delete_confirm_title))
    }

    // --------------------------------------------------------------- tests

    @Test
    fun cancelOwnsFocusAndTheDpadConfirmsTheRealDelete() {
        openDeleteDialog()
        composeRule.onNodeWithText(str(R.string.confirm_cancel)).assertIsFocused()

        composeRule.onNodeWithText(str(R.string.confirm_cancel))
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithText(str(R.string.delete_confirm_button)).assertIsFocused()

        composeRule.onNodeWithText(str(R.string.delete_confirm_button))
            .performKeyInput { pressKey(Key.DirectionCenter) }

        awaitCount(0)
        composeRule.onAllNodesWithText(str(R.string.delete_confirm_title)).assertCountEquals(0)
    }

    @Test
    fun theDpadWalksBackToCancelWhereOkDismissesWithoutDeleting() {
        openDeleteDialog()

        composeRule.onNodeWithText(str(R.string.confirm_cancel))
            .performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithText(str(R.string.delete_confirm_button)).assertIsFocused()
        composeRule.onNodeWithText(str(R.string.delete_confirm_button))
            .performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.onNodeWithText(str(R.string.confirm_cancel)).assertIsFocused()

        composeRule.onNodeWithText(str(R.string.confirm_cancel))
            .performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.onAllNodesWithText(str(R.string.delete_confirm_title)).assertCountEquals(0)
        assertEquals("Cancel must keep the bookmark", 1, bookmarkCount())
        awaitText(str(R.string.bookmarks_title))
    }

    @Test
    fun callWhileTheDialogIsOpenNeitherConfirmsNorDismisses() {
        openDeleteDialog()
        composeRule.onNodeWithText(str(R.string.confirm_cancel)).assertIsFocused()

        composeRule.onNodeWithText(str(R.string.confirm_cancel))
            .performKeyInput { pressKey(Key.Call) }
        composeRule.waitForIdle()

        // Call leaves the dialog exactly where it was.
        composeRule.onNodeWithText(str(R.string.delete_confirm_title)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.delete_confirm_button)).assertIsDisplayed()
        assertEquals("Call must not delete the bookmark", 1, bookmarkCount())
    }

    @Test
    fun callWithClearHistoryDialogOpenStaysOnMoreAndKeepsTheDialog() {
        press(KeyEvent.KEYCODE_STAR)
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        repeat(3) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.clear_history_confirm_title))

        // A global Call must not navigate to Address over the modal (0058).
        press(KeyEvent.KEYCODE_CALL)

        assertTrue("Call must leave the More screen under the dialog", navigator.top is Screen.More)
        composeRule.onNodeWithText(str(R.string.clear_history_confirm_title)).assertIsDisplayed()

        // The modal owns the interaction, so the list behind it must not keep
        // advertising a selected row (0057).
        composeRule.onAllNodes(isSelected()).assertCountEquals(0)
    }
}
