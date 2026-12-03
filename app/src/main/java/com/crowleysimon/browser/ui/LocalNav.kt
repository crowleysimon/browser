package com.crowleysimon.browser.ui

import androidx.compose.runtime.staticCompositionLocalOf
import com.crowleysimon.browser.ui.nav.AppController
import com.crowleysimon.browser.ui.nav.Navigator

/** Composition locals for the singleton navigation services. */
val LocalNavigator = staticCompositionLocalOf<Navigator> { error("No navigator") }
val LocalAppController = staticCompositionLocalOf<AppController> { error("No app controller") }
