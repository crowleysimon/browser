package com.crowleysimon.browser.ui.components

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crowleysimon.browser.testing.robots.legacycomponents.ConfirmDialogRobot
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * `ConfirmDialog` rendered on its own (guidelines §6 tier 3).
 *
 * Harness note. Under the **`v2`** rule
 * (`androidx.compose.ui.test.junit4.v2.createComposeRule`) an M3
 * `AlertDialog`'s window never takes focus, so `performKeyInput` reaches nothing
 * and the key path looks device-only; that is a false negative, and a property
 * of the rule rather than of Robolectric (verified in Browser and Clock,
 * 2026-09-30). Browser uses the same non-`v2`
 * `androidx.compose.ui.test.junit4.createComposeRule` + `AndroidJUnit4` harness
 * as [UiKitTest], which DOES route key input into the dialog. Verified
 * 2026-09-30: a D-pad press moves focus between the buttons, and mutating the
 * `onPreviewKeyEvent` modifier to call `onConfirm()` on Call makes the Call test
 * below fail (so `pressKey` really reaches the dialog). The key path is asserted
 * here, not delegated.
 *
 * What this test proves: the dialog renders its strings and wires each button to
 * its callback; Cancel holds initial focus and the D-pad moves focus to the
 * confirm button, where OK runs `onConfirm`; Call does not confirm or dismiss the
 * dialog (the production swallow is the contract in guidelines §4; this host
 * cannot observe consumption itself, only its absence of effect). The one part a
 * tier-3 host cannot show — that Call does not fall
 * through to the screen's global Call action *behind* the modal — stays on
 * `docs/device-checklist.md`.
 */
// `createComposeRule` (non-`v2`) is deprecated in favour of
// `junit4.v2.createComposeRule`, but the v2 rule is the one that does not
// deliver key input to the dialog's `onPreviewKeyEvent` (see the harness note
// above), so the deprecation is knowingly accepted until v2 can route keys.
@Suppress("DEPRECATION")
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ConfirmDialogTest {
    @get:Rule
    val dialog = ConfirmDialogRobot()

    private var confirmed = 0
    private var dismissed = 0

    private fun show() {
        dialog.show(
            onConfirm = { confirmed++ },
            onDismiss = { dismissed++ },
        )
    }

    @Test
    fun rendersItsTextAndWiresBothButtonsToTheirCallbacks() {
        show()
        dialog.assertTextAndButtonsDisplayed()

        dialog.clickConfirm()
        assertEquals("the confirm button runs onConfirm", 1, confirmed)
        assertEquals("and not onDismiss", 0, dismissed)

        dialog.clickCancel()
        assertEquals("the dismiss button runs onDismiss", 1, dismissed)
        assertEquals("and did not run onConfirm again", 1, confirmed)
    }

    @Test
    fun dpadMovesFocusBetweenTheButtonsAndOkActivatesTheFocusedOne() {
        show()

        // Cancel holds initial focus, so a stray OK dismisses rather than
        // confirms. Falsified by making Cancel a non-focus target: the dialog
        // then focuses the confirm button instead. (Merely dropping the
        // `focusRequester` does not change that — M3 already focuses the
        // dismiss button by default.)
        dialog.assertCancelFocused()

        // Right moves focus to the confirm button; OK then runs onConfirm.
        dialog.pressRightOnCancel()
        dialog.assertConfirmFocused()

        dialog.pressCenterOnConfirm()
        assertEquals("OK on the focused confirm button runs onConfirm", 1, confirmed)
        assertEquals("and does not dismiss", 0, dismissed)
    }

    /**
     * Call reaches the dialog's `onPreviewKeyEvent` but neither confirms nor
     * dismisses it; tier 3 cannot observe consumed-versus-ignored, so the
     * fall-through half of the contract stays on `docs/device-checklist.md`.
     */
    @Test
    fun callDoesNotConfirmOrDismissTheDialog() {
        show()
        dialog.assertCancelFocused()

        dialog.pressCallOnCancel()
        dialog.waitForIdle()

        assertEquals("Call must not confirm the dialog", 0, confirmed)
        assertEquals("nor dismiss it", 0, dismissed)
        dialog.assertTitleDisplayed()
    }
}
