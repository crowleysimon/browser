package com.crowleysimon.browser.ui.nav

/**
 * One entry per screen in the app. Screens push/pop through [Navigator] and
 * each carries a stable [saveKey] so focus memory survives navigation.
 */
sealed interface Screen {
    fun saveKey(): String

    data object Home : Screen {
        override fun saveKey(): String = "home"
    }

    data object Address : Screen {
        override fun saveKey(): String = "address"
    }

    data class More(val homeFilter: HomeFilter, val focusedUrl: String? = null) : Screen {
        override fun saveKey(): String = "more"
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
    }
}
