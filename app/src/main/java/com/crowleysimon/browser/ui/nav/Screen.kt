package com.crowleysimon.browser.ui.nav

/**
 * One entry per screen in the app. Screens push/pop through [Navigator] and
 * each carries a stable [saveKey] so focus memory survives navigation.
 */
sealed interface Screen {
    fun saveKey(): String

    /**
     * True when saving this screen's Compose state past a pop would resurrect a
     * stale row. Player-like screens always open on a deterministic row, so a
     * fresh push must re-seed instead (guidelines §1). Screens that keep focus
     * memory across a pop leave this false.
     */
    val evictOnPop: Boolean get() = false

    data object Home : Screen {
        override fun saveKey(): String = "home"
    }

    data object Address : Screen {
        override fun saveKey(): String = "address"

        // The bar is a transient entry screen: a fresh push opens with the
        // field empty and the suggestion selection on row 1. Remembering the
        // previous visit's index would let the first ▼ act on a row the user
        // is no longer looking at (guidelines §1).
        override val evictOnPop: Boolean = true
    }

    data class More(val homeFilter: HomeFilter, val focusedUrl: String? = null) : Screen {
        override fun saveKey(): String = "more"

        // A fresh More entry always opens on row 1. Remembering the previous
        // visit's row would let the first key press act on a menu entry the
        // user is no longer looking at (the 0048 Settings row-3 case).
        override val evictOnPop: Boolean = true
    }

    data object Bookmarks : Screen {
        override fun saveKey(): String = "bookmarks"
    }

    data object History : Screen {
        override fun saveKey(): String = "history"
    }

    data object Settings : Screen {
        override fun saveKey(): String = "settings"
    }

    data object Licences : Screen {
        override fun saveKey(): String = "licences"
    }

    data class Browse(
        val initialUrl: String,
        val autoReader: Boolean = false,
    ) : Screen {
        override fun saveKey(): String = "browse"
    }

    data object PageMore : Screen {
        override fun saveKey(): String = "page_more"
    }

    data object Tabs : Screen {
        override fun saveKey(): String = "tabs"

        // The switcher is player-like: `#` acts on the focused row, so a fresh
        // push must select the active tab rather than a row remembered from
        // the previous visit (which may no longer be active).
        override val evictOnPop: Boolean = true
    }
}
