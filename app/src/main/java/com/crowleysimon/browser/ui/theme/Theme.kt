package com.crowleysimon.browser.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.crowleysimon.family.ui.theme.FamilyAccent
import com.crowleysimon.family.ui.theme.FamilyTheme

/** Cobalt Blue hue from the family-ui design spec. */
private val BrowserAccent = FamilyAccent(
    lightPrimary = Color(0xFF1D63D5),
    lightOnPrimary = Color(0xFFFFFFFF),
    lightPrimaryContainer = Color(0xFFD8E7FF),
    lightOnPrimaryContainer = Color(0xFF08275C),
    darkPrimary = Color(0xFF7FB4FF),
    darkOnPrimary = Color(0xFF071E42),
    darkPrimaryContainer = Color(0xFF163666),
    darkOnPrimaryContainer = Color(0xFFCCE0FF),
)

@Composable
fun BrowserTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    FamilyTheme(
        accent = BrowserAccent,
        darkTheme = darkTheme,
        content = content,
    )
}
