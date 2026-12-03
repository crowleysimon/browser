package com.crowleysimon.browser.ui.nav

/** Ported verbatim from podcasts ui/nav/AppController.kt. */
enum class HardwareKey { Call, Star, Pound }

class AppController(
    private val navigator: Navigator,
) {
    var hardwareShortcutsEnabled: Boolean = true

    /**
     * Set from the moment a screen requests a confirm dialog until the dialog
     * leaves. Global hardware shortcuts are swallowed so they cannot act on
     * the screen behind the modal.
     */
    var modalOpen: Boolean = false

    private var keyOverrideOwner: Any? = null
    private var keyOverride: ((HardwareKey) -> Boolean)? = null

    /** Pound outside any screen override: browser's night-mode toggle. */
    var poundHandler: (() -> Boolean)? = null

    /**
     * D-pad interception for the Browse screen only, consumed from
     * MainActivity's dispatch (a focused WebView would otherwise eat the
     * events). [firstPress] is false for auto-repeats.
     */
    var dpadHandler: ((keyCode: Int, firstPress: Boolean) -> Boolean)? = null

    /**
     * The top Browse screen's system Back: page history first. Returns true
     * when the screen consumed it, so BrowserRoot pops only when it did not.
     */
    var backHandler: (() -> Boolean)? = null

    fun handleBack(): Boolean = backHandler?.invoke() == true

    fun setKeyOverride(owner: Any, handler: (HardwareKey) -> Boolean) {
        keyOverrideOwner = owner
        keyOverride = handler
    }

    fun clearKeyOverride(owner: Any) {
        if (keyOverrideOwner === owner) {
            keyOverrideOwner = null
            keyOverride = null
        }
    }

    fun handleKey(key: HardwareKey): Boolean {
        if (modalOpen) return true
        if (!hardwareShortcutsEnabled) return false
        if (keyOverride?.invoke(key) == true) return true

        if (key == HardwareKey.Pound) return poundHandler?.invoke() ?: false

        return when (val screen = navigator.top) {
            Screen.Home -> when (key) {
                HardwareKey.Star -> {
                    navigator.push(Screen.More(HomeFilter.RECENTS, null))
                    true
                }

                else -> false
            }

            else -> false
        }
    }
}
