package com.crowleysimon.browser.ui.screens.address

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.crowleysimon.browser.FakeBookmarkSource
import com.crowleysimon.browser.FakeHistorySource
import com.crowleysimon.browser.R
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.str
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.ui.theme.BrowserTheme
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Address field is the primary typing target, but it used to render as
 * bare text: the focused cursor was the only thing saying the keypad would
 * type rather than move through the suggestions. The kit's other focus
 * targets draw a 2 dp primary ring around a surfaceContainerLow container, so
 * this samples the real rendering left of the field to prove the same ring is
 * there while focused and gone once focus leaves.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class AddressFieldFocusRingTest {
    @get:Rule
    val compose = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val scope = CoroutineScope(testDispatcher + SupervisorJob())
    private lateinit var settings: SettingsStore
    private var tempFile: File? = null

    private val history = FakeHistorySource()
    private val bookmarks = FakeBookmarkSource()
    private val navigator = Navigator()
    private lateinit var controller: AppController

    private var primary = Color.Unspecified
    private var container = Color.Unspecified

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val file = File.createTempFile("settings-address-ring-", ".preferences_pb")
        file.delete()
        tempFile = file
        val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { file },
        )
        settings = SettingsStore(dataStore)
        controller = AppController(navigator)
    }

    @After
    fun tearDown() {
        tempFile?.delete()
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun show() {
        val viewModel = AddressViewModel(history, bookmarks, settings, navigator)
        compose.setContent {
            BrowserTheme {
                primary = MaterialTheme.colorScheme.primary
                container = MaterialTheme.colorScheme.surfaceContainerLow
                CompositionLocalProvider(LocalAppController provides controller) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                    ) {
                        AddressScreen(navigator = navigator, viewModel = viewModel)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** Pixels between the screen edge and the field's text, where the ring sits. */
    private fun leftBand(pixels: PixelMap, fieldLeft: Int, top: Int, bottom: Int): List<Color> {
        val firstY = top.coerceAtLeast(0)
        val lastY = bottom.coerceAtMost(pixels.height - 1)
        return (firstY..lastY).flatMap { y -> (0 until fieldLeft).map { x -> pixels[x, y] } }
    }

    @Test
    fun focusedFieldDrawsTheFocusContainerAndUnfocusedDoesNot() {
        navigator.push(Screen.Address)
        show()

        val field = compose.onNode(hasSetTextAction())
        field.assertIsFocused()
        // The placeholder is laid out at the field's text origin, inside the
        // container padding; everything left of it is the fill and ring.
        val hint = compose.onNodeWithText(str(R.string.address_hint))
        val hintBounds = hint.fetchSemanticsNode().boundsInRoot
        val band = with(compose.density) { 16.dp.roundToPx() }
        // Stay clear of the caret, which shares the hint's left edge.
        val ringClearance = with(compose.density) { 2.dp.roundToPx() }
        val focusedBand = leftBand(
            compose.onRoot().captureToImage().toPixelMap(),
            hintBounds.left.roundToInt() - ringClearance,
            hintBounds.top.roundToInt() - band,
            hintBounds.bottom.roundToInt() + band,
        )

        assertTrue(
            "the focused Address field must draw the kit's primary focus ring",
            focusedBand.any { it == primary },
        )
        assertTrue(
            "the focused Address field must sit on a surfaceContainerLow fill",
            focusedBand.any { it == container },
        )

        // The first Back-style action leaves the field without popping the
        // screen, so the same area is sampled with focus deliberately gone.
        compose.onNodeWithText("Hide keyboard").performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        field.assertIsNotFocused()
        val unfocusedHintBounds = hint.fetchSemanticsNode().boundsInRoot
        val unfocusedBand = leftBand(
            compose.onRoot().captureToImage().toPixelMap(),
            unfocusedHintBounds.left.roundToInt() - ringClearance,
            unfocusedHintBounds.top.roundToInt() - band,
            unfocusedHintBounds.bottom.roundToInt() + band,
        )

        assertFalse(
            "the unfocused Address field must not draw a primary focus ring",
            unfocusedBand.any { it == primary },
        )
        assertTrue(
            "the unfocused Address field must keep its container fill",
            unfocusedBand.any { it == container },
        )
    }
}
