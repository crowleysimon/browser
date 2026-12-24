package com.crowleysimon.browser

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.crowleysimon.browser.settings.HintBarStyle
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.ui.BrowserRoot
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.family.ui.components.LocalFamilyHintBarStyle
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.HardwareKey
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.ui.tabs.TabManager
import com.crowleysimon.browser.ui.theme.BrowserTheme
import dagger.hilt.android.AndroidEntryPoint
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

val LocalClock = staticCompositionLocalOf<Clock> { error("No clock") }

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var navigator: Navigator
    @Inject lateinit var tabManager: TabManager
    @Inject lateinit var clock: Clock
    @Inject lateinit var settings: SettingsStore

    private val controller: AppController by lazy { AppController(navigator) }

    // uiMode is handled in-place (see android:configChanges), so the theme
    // reads the configuration the system handed us rather than being rebuilt
    // by an Activity recreate.
    private var uiMode by mutableStateOf(Configuration.UI_MODE_NIGHT_NO)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        uiMode = resources.configuration.uiMode
        // This hardware kills background processes routinely; restore the
        // user's place before the first composition decides what to render.
        navigator.restoreState(savedInstanceState)
        tabManager.restoreState(savedInstanceState)
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
        // A confirm dialog outlives the Activity that requested it. Restore the
        // guard before the first frame of a recreation so Call cannot reach the
        // screen while the dialog is recomposed. The restored stack decides
        // whether there is still a screen behind the modal to protect.
        controller.modalOpen = savedInstanceState?.getBoolean(STATE_MODAL_OPEN) == true &&
            navigator.stack.size > 1
        enableEdgeToEdge()
        // Pound outside any screen override toggles night mode (podcasts'
        // equivalent is its internal player toggle).
        controller.poundHandler = {
            lifecycleScope.launch {
                val outcome = settings.setNightMode(!settings.nightMode.first())
                if (outcome == com.crowleysimon.browser.data.PersistenceOutcome.FAILED &&
                    navigator.top !is Screen.Settings
                ) {
                    // Settings consumes the corresponding store outcome, so this happens
                    // once here, not once per active screen.
                    navigator.push(Screen.Settings)
                }
            }
            true
        }
        setContent {
            val darkTheme = (uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val hintBarStyle by settings.hintBarStyle
                .collectAsStateWithLifecycle(initialValue = HintBarStyle.DEFAULT)
            // Bars stay transparent but the icon style follows the theme
            // (mirrors podcasts MainActivity).
            LaunchedEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                        )
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                        )
                    },
                )
            }
            BrowserTheme(darkTheme = darkTheme) {
                CompositionLocalProvider(
                    LocalClock provides clock,
                    LocalFamilyHintBarStyle provides hintBarStyle.toFamily(),
                    LocalAppController provides controller,
                ) {
                    BrowserRoot(navigator)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val request = IncomingBrowserIntent.parse(intent) ?: return
        tabManager.openTab(request.url, activate = true)
        while (navigator.stack.size > 1 && navigator.top !is Screen.Browse) {
            navigator.pop()
        }
        val browseIndex = navigator.stack.indexOfFirst { it is Screen.Browse }
        val target = Screen.Browse(request.url, autoReader = request.readerMode)
        if (browseIndex >= 0) {
            navigator.replace(browseIndex, target)
        } else {
            navigator.push(target)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        uiMode = newConfig.uiMode
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        navigator.saveState(outState)
        tabManager.saveState(outState)
        outState.putBoolean(STATE_MODAL_OPEN, controller.modalOpen)
    }

    /**
     * Dispatch is the reliable interception point: a focused WebView would
     * otherwise consume D-pad events before any handler sees them. Hardware
     * shortcuts (Call/`*`/`#`) follow the podcasts MainActivity pattern
     * (first press only, gated on the IME flag); D-pad/OK reach the Browse
     * screen's registered dpad handler because the WebView would eat them —
     * every other screen leaves them to the Compose focus system. Overriding
     * ComponentActivity.dispatchKeyEvent is flagged RestrictedApi; this is
     * the deliberate interception point for the keypad browser.
     */
    @Suppress("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            // A confirm dialog owns the interaction: swallow the global
            // hardware shortcuts so they cannot act on the screen behind it.
            if (controller.modalOpen) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_CALL,
                    KeyEvent.KEYCODE_STAR,
                    KeyEvent.KEYCODE_POUND,
                    -> return true
                }
            }
            when (event.keyCode) {
                KeyEvent.KEYCODE_CALL -> {
                    if (event.repeatCount == 0 &&
                        controller.hardwareShortcutsEnabled &&
                        !controller.handleKey(HardwareKey.Call) &&
                        navigator.top !is Screen.Address
                    ) {
                        // CALL opens the address bar globally (the former
                        // KeyRules.isGlobalCall rule).
                        navigator.push(Screen.Address)
                    }
                    return true
                }

                KeyEvent.KEYCODE_STAR -> {
                    if (event.repeatCount == 0 && controller.hardwareShortcutsEnabled) {
                        controller.handleKey(HardwareKey.Star)
                        return true
                    }
                }

                KeyEvent.KEYCODE_POUND -> {
                    if (event.repeatCount == 0 && controller.hardwareShortcutsEnabled) {
                        controller.handleKey(HardwareKey.Pound)
                        return true
                    }
                }

                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                // The on-page shortcuts the hint bar advertises: 1/2/3 are
                // zoom out / save / zoom in, 4/6 cycle tabs, 5 enters link
                // mode, 8 reloads, 9 opens a new tab, 0 opens the tab switcher
                // (or opens a link in a new tab in link mode), and 1-9 open
                // the numbered links while link mode is on. Without them here
                // they never reach the screen's dpad handler, and the focused
                // WebView swallows them instead.
                KeyEvent.KEYCODE_0,
                KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_3,
                KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_6,
                KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_9,
                -> {
                    if (navigator.top is Screen.Browse &&
                        controller.dpadHandler?.invoke(event.keyCode, event.repeatCount == 0) == true
                    ) {
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    companion object {
        const val EXTRA_READER_MODE = IncomingBrowserIntent.EXTRA_READER_MODE
        private const val STATE_MODAL_OPEN = "modalOpen"
    }
}
