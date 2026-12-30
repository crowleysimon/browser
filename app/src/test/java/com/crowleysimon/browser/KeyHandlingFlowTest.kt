package com.crowleysimon.browser

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.testing.assertConsumed
import com.crowleysimon.browser.testing.dispatchKeyDown
import com.crowleysimon.browser.testing.dispatchKeyUp
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The key-path half of the flow tier, driven through the REAL
 * `Activity.dispatchKeyEvent`.
 *
 * This is the tier that catches the family bug: seven apps shipped unguarded
 * action keys because nothing could express a HELD key — Compose's
 * `performKeyInput` sends `repeatCount = 0` on both `pressKey` and `keyDown`
 * and has no repeat overload. [held] reproduces the real Android stream (an
 * initial `ACTION_DOWN` at `repeatCount = 0` followed by auto-repeats at 1, 2,
 * 3…), which is exactly the input the `isInitialPress` guard in
 * `ui/components/KeyRepeat.kt` exists to absorb.
 *
 * The split under test:
 *  - ACTION keys (OK, Enter, Call, the 1-9 shortcuts) act once, on the initial
 *    press only. Holding must not re-fire them.
 *  - NAVIGATION keys (directions) act on every event. Holding must scroll.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class KeyHandlingFlowTest : FlowTestBase() {

    @Inject
    lateinit var settings: SettingsStore

    private fun awaitHome() = awaitText(str(R.string.app_name))

    private fun nightIsOn() = runBlocking { settings.nightMode.first() }

    /**
     * `MainActivity`'s pound handler writes from `lifecycleScope`, so the store
     * settles a frame or two after the key. Poll from the TEST thread, pumping
     * the looper between reads: a `composeRule.waitUntil` would run the
     * condition on the UI thread and block the write it is waiting for.
     */
    private fun awaitNight(expected: Boolean) {
        repeat(100) {
            composeRule.waitForIdle()
            if (nightIsOn() == expected) return
            Thread.sleep(20)
        }
        assertEquals("night mode never reached $expected", expected, nightIsOn())
    }

    /** Down from the address row to the filter chip, Down again into the list. */
    private fun intoList() {
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
    }

    /**
     * Five history rows, seeded oldest first so the list reads newest first:
     * 1 Echo, 2 Delta, 3 Charlie, 4 Bravo, 5 Alpha.
     */
    private fun fivePages() {
        history("https://one.example/", "Alpha", 1_000L)
        history("https://two.example/", "Bravo", 2_000L)
        history("https://three.example/", "Charlie", 3_000L)
        history("https://four.example/", "Delta", 4_000L)
        history("https://five.example/", "Echo", 5_000L)
    }

    // ---------------------------------------------- held OK on the list

    @Test
    fun aHeldOkActivatesTheFocusedRowExactlyOnce() {
        fivePages()
        awaitHome()
        intoList()

        // Three auto-repeats on top of the initial press: four OK activations if
        // the guard were missing. Each one pushes a Browse screen, so the stack
        // depth is the observable.
        held(KeyEvent.KEYCODE_DPAD_CENTER, repeats = 3)

        assertEquals(
            "a held OK must push exactly one Browse screen, not one per repeat",
            2,
            stackSize(),
        )
        assertTop(Screen.Browse("https://five.example/"))
    }

    @Test
    fun separateOkPressesEachActivateSoTheHeldOnesCanBeCounted() {
        fivePages()
        awaitHome()
        intoList()

        // The control: two separate presses are two activations, so the stack
        // really does grow. Without this, the `stackSize() == 2` assertions
        // above would pass just as happily against a list that never activated
        // anything.
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(2, stackSize())
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(
            "two separate OK presses must each activate a row",
            3,
            stackSize(),
        )
    }

    @Test
    fun aHeldOkRepeatedManyTimesStillActivatesOnce() {
        fivePages()
        awaitHome()
        intoList()

        // Ten repeats: an unguarded handler would stack eleven screens.
        held(KeyEvent.KEYCODE_DPAD_CENTER, repeats = 10)

        assertEquals(2, stackSize())
        assertTop(Screen.Browse("https://five.example/"))
    }

    @Test
    fun aHeldEnterActivatesTheFocusedRowExactlyOnce() {
        fivePages()
        awaitHome()
        intoList()

        held(KeyEvent.KEYCODE_ENTER, repeats = 3)

        assertEquals(2, stackSize())
        assertTop(Screen.Browse("https://five.example/"))
    }

    @Test
    fun aSingleRepeatEventDoesNotActivateASecondTime() {
        fivePages()
        awaitHome()
        intoList()

        // The Android 22/24 shape: the press, then a lone auto-repeat.
        key(KeyEvent.KEYCODE_DPAD_CENTER, repeatCount = 0)
        key(KeyEvent.KEYCODE_DPAD_CENTER, repeatCount = 1)

        assertEquals(2, stackSize())
    }

    // -------------------------------------------- held OK on other targets

    @Test
    fun aHeldOkOnTheAddressRowOpensTheAddressBarOnce() {
        history("https://one.example/", "Alpha", 1_000L)
        awaitHome()

        // The address row is the arrival focus target, and opening the address
        // bar is an action, so a held OK must push one Address screen.
        held(KeyEvent.KEYCODE_DPAD_CENTER, repeats = 3)

        assertEquals("a held OK must open the address bar once", 2, stackSize())
        assertTop(Screen.Address)
    }

    @Test
    fun aHeldOkOnTheFilterChipCyclesTheFilterOnce() {
        history("https://one.example/", "Visited page", 1_000L)
        bookmark("https://saved.example/", "Saved page", 1_000L)
        awaitHome()
        awaitText("Visited page")
        key(KeyEvent.KEYCODE_DPAD_DOWN)

        // Four activations of a two-state cycle would land back on Recents, so
        // the selected chip is the discriminator: one press means Bookmarks.
        held(KeyEvent.KEYCODE_DPAD_CENTER, repeats = 3)
        awaitText("1 Saved page")

        composeRule.onNodeWithText(str(R.string.home_filter_bookmarks))
            .assertIsDisplayed()
            .assertIsSelected()
        assertTop(Screen.Home)
    }

    @Test
    fun aHeldDigitActivatesOneRowExactlyOnce() {
        bookmark("https://one.example/", "Alpha", 1_000L)
        bookmark("https://two.example/", "Bravo", 2_000L)
        bookmark("https://three.example/", "Charlie", 3_000L)
        bookmark("https://four.example/", "Delta", 4_000L)
        bookmark("https://five.example/", "Echo", 5_000L)
        awaitHome()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        awaitText("1 Echo")
        key(KeyEvent.KEYCODE_DPAD_DOWN)

        // The digit shortcut is an action, so a held 2 must not re-activate it.
        held(KeyEvent.KEYCODE_2, repeats = 3)

        assertEquals(
            "a held digit must activate one row once, not once per repeat",
            2,
            stackSize(),
        )
        assertTop(Screen.Browse("https://four.example/"))
    }

    // ---------------------------------------------- directions must repeat

    @Test
    fun aHeldDownMovesTheSelectionOncePerRepeat() {
        fivePages()
        awaitHome()
        intoList()

        // Directions are deliberately unguarded: holding one is how the user
        // scrolls. Three repeats walk row 1 (Echo) to row 4 (Bravo); a guarded
        // direction would have stopped at row 2 (Delta).
        held(KeyEvent.KEYCODE_DPAD_DOWN, repeats = 2)
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://two.example/"))
    }

    @Test
    fun aHeldDownWrapsPastTheLastRowRatherThanSticking() {
        fivePages()
        awaitHome()
        intoList()

        // Five downs from row 1 walks off the end of a five-row list, and
        // `DpadList` wraps Down back to row 1. The assertion is that holding
        // keeps moving at all — a guarded Down would leave the selection on
        // row 2 and land on Delta instead.
        held(KeyEvent.KEYCODE_DPAD_DOWN, repeats = 4)
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://five.example/"))
    }

    @Test
    fun aSingleDownMovesOnlyOneRow() {
        fivePages()
        awaitHome()
        intoList()

        // The other half of the pair above: one press, one row. Without it, the
        // held assertions could be satisfied by a list that moves two rows on
        // every key.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://four.example/"))
    }

    @Test
    fun aHeldUpClimbsTheFocusChainRatherThanWrapping() {
        fivePages()
        awaitHome()
        intoList()

        // Up from row 1 hands focus straight to the address row, and holding
        // there stays put. It must NOT wrap round to the last row, which is
        // what an unguarded Up in the list would do.
        held(KeyEvent.KEYCODE_DPAD_UP, repeats = 3)
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        // Focus ended on the address row, so OK opens the address bar.
        assertTop(Screen.Address)
    }

    @Test
    fun aSingleUpFromTheFirstRowGoesToTheAddressRowNotTheLastRow() {
        fivePages()
        awaitHome()
        intoList()

        key(KeyEvent.KEYCODE_DPAD_UP)

        // Up from row 1 lands on the address row in one press: it must not
        // detour through the chip, nor wrap round to the last row.
        composeRule.onNodeWithText(str(R.string.home_address)).assertIsSelected()

        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTop(Screen.Address)
    }

    @Test
    fun aHeldLeftCyclesTheFilterRepeatedly() {
        history("https://one.example/", "Visited page", 1_000L)
        bookmark("https://saved.example/", "Saved page", 1_000L)
        awaitHome()
        key(KeyEvent.KEYCODE_DPAD_DOWN)

        // The filter is two-state and both directions cycle it forward, so the
        // selected chip only encodes the parity of the number of cycles. Pin
        // the parity with a control first: one Left must move off Recents,
        // selection and rows together.
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        composeRule.onNodeWithText(str(R.string.home_filter_bookmarks))
            .assertIsDisplayed()
            .assertIsSelected()
        composeRule.onNodeWithText("1 Saved page").assertIsDisplayed()

        // A held Left is an initial press plus one auto-repeat: two more cycles
        // on top of the control's single cycle, an odd total of three, so the
        // filter must have returned to Bookmarks. That parity is the whole
        // discriminator: a Left guarded to its initial press would add a single
        // cycle (a total of two) and land on Recents, failing the assertion
        // below; a Left that did nothing at all fails the control above.
        held(KeyEvent.KEYCODE_DPAD_LEFT, repeats = 1)

        composeRule.onNodeWithText(str(R.string.home_filter_bookmarks))
            .assertIsDisplayed()
            .assertIsSelected()
        composeRule.onNodeWithText("1 Saved page").assertIsDisplayed()
    }

    // ------------------------------------------------------ hardware keys

    @Test
    fun callOpensTheAddressBarAndAHeldCallDoesNotStackIt() {
        history("https://one.example/", "Alpha", 1_000L)
        awaitHome()

        // MainActivity guards CALL on `repeatCount == 0` and returns true for
        // the whole key, so the repeats never reach Compose at all.
        held(KeyEvent.KEYCODE_CALL, repeats = 3)

        assertEquals("a held CALL must open the address bar once", 2, stackSize())
        assertTop(Screen.Address)
    }

    @Test
    fun aHeldStarOpensTheMoreMenuOnce() {
        fivePages()
        awaitHome()
        intoList()
        key(KeyEvent.KEYCODE_DPAD_DOWN)

        held(KeyEvent.KEYCODE_STAR, repeats = 3)

        assertEquals(
            "a held * must push one More screen, not one per repeat",
            2,
            stackSize(),
        )
        assertTop(Screen.More(HomeFilter.RECENTS, "https://four.example/"))
    }

    /**
     * A held `#`, one event per frame, with a short pause between events.
     *
     * The pause matters for THIS key only: the night-mode toggle is a
     * `lifecycleScope` write into a real DataStore, and with `held`'s zero-wait
     * frames four toggles all read the same pre-write value and coalesce to
     * one, so the guard's removal is invisible. Android delivers auto-repeats
     * tens of milliseconds apart, so the pause is the realistic spacing that
     * makes "one toggle, not four" observable.
     */
    private fun heldPoundSettling(repeats: Int = 3) {
        for (repeat in 0..repeats) {
            composeRule.runOnUiThread {
                composeRule.activity.dispatchKeyDown(KeyEvent.KEYCODE_POUND, repeat)
            }
            composeRule.waitForIdle()
            Thread.sleep(100)
        }
        composeRule.runOnUiThread {
            composeRule.activity.dispatchKeyUp(KeyEvent.KEYCODE_POUND, repeats)
        }
        composeRule.waitForIdle()
    }

    @Test
    fun aHeldPoundTogglesNightModeOnce() {
        history("https://one.example/", "Alpha", 1_000L)
        awaitHome()
        assertFalse("night mode starts off", nightIsOn())

        // `#` is the night-mode toggle outside any screen override; a held one
        // must not flip it an even number of times back to where it started.
        // The STORED value is the observable: four toggles (initial + three
        // repeats) would leave it false, and the untouched stack cannot tell
        // that apart from a correct single toggle.
        heldPoundSettling(repeats = 3)

        awaitNight(true)
        assertTrue("a held # must leave night mode toggled exactly once", nightIsOn())
    }

    // ----------------------------------------------------------- back key

    @Test
    fun theGlobalKeysAreConsumedAndActOnTheirTargetsAndBackAtTheRootFinishesTheApp() {
        history("https://one.example/", "Alpha", 1_000L)
        awaitHome()

        // All three global slots are assigned in Browser (Call → address bar,
        // * → More, # → night mode), and the app CONSUMES each so the platform
        // never acts on it. Consumption alone is satisfied by a handler that
        // claims the key and then does nothing, so each intended effect is
        // asserted too. Each key is exercised at the root, so pop back home
        // between them: Call pushes Address (where the IME owns the first Back),
        // * pushes More, # stays on Home.
        assertConsumed(keyConsumed(KeyEvent.KEYCODE_CALL), "Call at the root")
        assertTop(Screen.Address)
        key(KeyEvent.KEYCODE_BACK)
        key(KeyEvent.KEYCODE_BACK)
        awaitHome()

        assertConsumed(keyConsumed(KeyEvent.KEYCODE_STAR), "* at the root")
        assertTop(Screen.More(HomeFilter.RECENTS, "https://one.example/"))
        key(KeyEvent.KEYCODE_BACK)
        awaitHome()

        // # toggles the stored night mode; the value before the press is read
        // so the test does not depend on the store's initial state.
        val nightBefore = nightIsOn()
        assertConsumed(keyConsumed(KeyEvent.KEYCODE_POUND), "# at the root")
        awaitNight(!nightBefore)
        assertEquals("# at the root must flip night mode", !nightBefore, nightIsOn())

        // Back is deliberately NOT asserted as unconsumed. The Activity
        // boundary reports BACK as consumed — MainActivity has no KEYCODE_BACK
        // branch, so the event reaches the framework's own onKeyDown, which
        // claims it — and a non-consumption assertion can therefore never hold.
        // Assert the consequence instead. At the root BrowserRoot's BackHandler
        // is disabled (`navigator.stack.size > 1` is false), so the press falls
        // through to the framework and finishes the activity: `isFinishing` is
        // true immediately. The lifecycle stays RESUMED for the frame only
        // because `finish()` does not drive it, so a RESUMED assertion would
        // pass with or without the mutation and prove nothing.
        key(KeyEvent.KEYCODE_BACK)
        assertTrue(
            "Back at the root has nothing to pop, so it finishes the app",
            composeRule.activity.isFinishing,
        )
    }

    @Test
    fun backPopsOneScreenAtATime() {
        fivePages()
        awaitHome()
        intoList()
        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        assertEquals(2, stackSize())

        key(KeyEvent.KEYCODE_BACK)
        awaitHome()
        assertEquals(1, stackSize())
        assertTop(Screen.Home)
    }

    // ------------------------------------------- focus across transitions

    @Test
    fun theSelectionSurvivesAMenuRoundTrip() {
        fivePages()
        awaitHome()
        intoList()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        assertTop(Screen.More(HomeFilter.RECENTS, "https://four.example/"))

        key(KeyEvent.KEYCODE_BACK)
        awaitHome()

        // The remembered selection is read back by pushing the menu again, which
        // is the only route to the selected row's url.
        key(KeyEvent.KEYCODE_STAR)
        assertTop(Screen.More(HomeFilter.RECENTS, "https://four.example/"))
    }

    @Test
    fun aScreenThatOwnsFocusRefusesItAfterAPop() {
        fivePages()
        awaitHome()
        key(KeyEvent.KEYCODE_STAR)
        // Destination-unique: "1 Bookmarks" is rendered only by the More menu,
        // never by Home (Home's `*` hint is the other "More", so the old wait
        // was already satisfied before `*` was dispatched).
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        // More holds focus while it is composed.
        assertEquals(
            "the More list must own focus while it is on screen",
            true,
            somethingIsFocused(),
        )

        key(KeyEvent.KEYCODE_BACK)
        awaitHome()

        // Home must re-claim real focus on entry. `addressRowFocused` is only a
        // drawing flag seeded to true, and Home's list is `autoFocus = false`
        // because focus is meant to land on the address row, so without
        // `LaunchedEffect(Unit) { addressRowFocus.requestFocus() }` nothing held
        // focus here and every D-pad key was dead after a Back.
        assertEquals(
            "Home must own focus again after popping back, or the keypad is dead",
            true,
            somethingIsFocused(),
        )

        // And the proof that matters: the keypad actually works again. OK on
        // the address row opens the address screen.
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        awaitText(str(R.string.address_hint))
    }

    @Test
    fun focusSurvivesAFilterCycleOnTheChip() {
        fivePages()
        bookmark("https://saved.example/", "Saved page", 6_000L)
        awaitHome()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        composeRule.onNodeWithText(str(R.string.home_filter_bookmarks))
            .assertIsDisplayed()
            .assertIsSelected()

        // Cycling leaves focus on the chip, so Down from there must still reach
        // the list rather than being swallowed — the list now shows the
        // bookmark, so OK must open the bookmark's URL.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)

        assertTop(Screen.Browse("https://saved.example/"))
    }
}
