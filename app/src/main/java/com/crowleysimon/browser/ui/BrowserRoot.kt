package com.crowleysimon.browser.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.ui.screens.address.AddressScreen
import com.crowleysimon.browser.ui.screens.browse.BrowseScreen
import com.crowleysimon.browser.ui.screens.browse.PageMoreScreen
import com.crowleysimon.browser.ui.screens.home.HomeScreen
import com.crowleysimon.browser.ui.screens.lists.BookmarksScreen
import com.crowleysimon.browser.ui.screens.lists.HistoryScreen
import com.crowleysimon.browser.ui.screens.more.MoreScreen
import com.crowleysimon.browser.ui.screens.settings.SettingsScreen
import com.crowleysimon.browser.ui.screens.tabs.TabsScreen

/**
 * Root of the single Compose tree (mirrors PodcastsRoot): one Back handler
 * pops one screen, and the top screen renders inside a per-screen saveable
 * state provider (keyed by Screen.saveKey()) so focus memory
 * (rememberSaveable) survives push/pop cycles.
 */
@Composable
fun BrowserRoot(navigator: Navigator) {
    val controller = LocalAppController.current
    // Browse's Back is page history first; the screen only releases it when
    // the WebView has nowhere left to go.
    BackHandler(enabled = navigator.stack.size > 1) {
        if (!controller.handleBack()) navigator.pop()
    }

    val stateHolder = rememberSaveableStateHolder()

    // Evict saved Compose state for the screens that opt in via
    // Screen.evictOnPop (Address, Tabs and More), so a re-pushed one cannot
    // restore a stale focused row (family guidelines §1). Screens still meant
    // to keep focus memory across a pop, such as Settings and Licences, leave
    // it false.
    LaunchedEffect(navigator.poppedKeys.size) {
        navigator.poppedKeys.toList().forEach { key -> stateHolder.removeState(key) }
        navigator.poppedKeys.clear()
    }

    CompositionLocalProvider(LocalNavigator provides navigator) {
        BrowserRootShell {
            when (val screen = navigator.stack.last()) {
                Screen.Home -> stateHolder.SaveableStateProvider(screen.saveKey()) {
                    HomeScreen()
                }

                is Screen.Browse -> stateHolder.SaveableStateProvider(screen.saveKey()) {
                    BrowseScreen(screen.initialUrl, navigator, autoReader = screen.autoReader)
                }

                Screen.PageMore -> stateHolder.SaveableStateProvider(screen.saveKey()) {
                    PageMoreScreen(navigator)
                }

                Screen.Bookmarks -> stateHolder.SaveableStateProvider(screen.saveKey()) {
                    BookmarksScreen()
                }

                Screen.History -> stateHolder.SaveableStateProvider(screen.saveKey()) {
                    HistoryScreen()
                }

                Screen.Settings -> stateHolder.SaveableStateProvider(screen.saveKey()) {
                    SettingsScreen()
                }

                Screen.Licences -> stateHolder.SaveableStateProvider(screen.saveKey()) {
                    com.crowleysimon.browser.ui.screens.licences.LicencesScreen(navigator)
                }

                Screen.Address -> stateHolder.SaveableStateProvider(screen.saveKey()) {
                    AddressScreen(navigator)
                }

                is Screen.More -> stateHolder.SaveableStateProvider(screen.saveKey()) {
                    MoreScreen(screen, navigator)
                }

                Screen.Tabs -> stateHolder.SaveableStateProvider(screen.saveKey()) {
                    TabsScreen()
                }
            }
        }
    }
}

@Composable
internal fun BrowserRootShell(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        // Edge-to-edge is enabled in MainActivity; pad the content once at
        // the root so screens stay inside the status bar, side cutouts and
        // the top of the screen. The bottom (navigation bar) inset is left
        // to the HintBar, whose background owns it so its colour runs all
        // the way down to the bottom of the screen; the Surface stays
        // full-bleed so the bars show the theme background.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                    ),
                ),
        ) {
            content()
        }
    }
}
