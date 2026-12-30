package com.crowleysimon.browser.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.crowleysimon.family.ui.theme.FamilyAccent
import com.crowleysimon.family.ui.theme.FamilyTheme

/** Cobalt Blue hue from the family-ui design spec. */
private val BrowserAccent = FamilyAccent(
    lightPrimary = Color(0xFF1C5FD0),
    lightOnPrimary = Color(0xFFFFFFFF),
    lightPrimaryContainer = Color(0xFFE7F0FE),
    lightOnPrimaryContainer = Color(0xFF072559),
    darkPrimary = Color(0xFF72ACFF),
    darkOnPrimary = Color(0xFF06142A),
    darkPrimaryContainer = Color(0xFF12213A),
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
