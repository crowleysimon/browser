package com.crowleysimon.browser.settings

import com.crowleysimon.family.ui.components.FamilyHintBarStyle

enum class HintBarStyle {
    DEFAULT,
    COMPACT,
    OFF,
    ;

    fun toFamily(): FamilyHintBarStyle = when (this) {
        DEFAULT -> FamilyHintBarStyle.DEFAULT
        COMPACT -> FamilyHintBarStyle.COMPACT
        OFF -> FamilyHintBarStyle.OFF
    }
}

fun FamilyHintBarStyle.toLocal(): HintBarStyle = when (this) {
    FamilyHintBarStyle.DEFAULT -> HintBarStyle.DEFAULT
    FamilyHintBarStyle.COMPACT -> HintBarStyle.COMPACT
    FamilyHintBarStyle.OFF -> HintBarStyle.OFF
}
