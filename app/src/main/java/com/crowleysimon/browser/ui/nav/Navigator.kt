package com.crowleysimon.browser.ui.nav

import android.os.Bundle
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Custom navigation stack (no Navigation Compose): explicit control over focus
 * memory, saveable state and D-pad behaviour.
 */
@Singleton
class Navigator @Inject constructor() {
    private val _stack = mutableStateListOf<Screen>(Screen.Home)
    val stack: SnapshotStateList<Screen> = _stack
    val top: Screen get() = _stack.last()

    /**
     * Save keys of [Screen.evictOnPop] screens removed from the back stack (via
     * [pop] or [removeWhere]). BrowserRoot observes this to evict the
     * corresponding saved Compose state from the [SaveableStateHolder], so a
     * re-pushed player-like screen cannot restore a stale focused row. Screens
     * that keep focus memory across a pop are deliberately not recorded.
     */
    private val _poppedKeys = mutableStateListOf<String>()
    val poppedKeys: SnapshotStateList<String> = _poppedKeys

    private val entryTokens = mutableListOf(0L)
    private var nextEntryToken = 1L
    private var addressPrefill: String? = null
    private var addressNewTab: Boolean = false

    /**
     * Writes the whole stack into [outState], so the user's place survives the
     * background-process kills this hardware makes routine (guidelines §2).
     *
     * Entry tokens are saved too: on a configuration recreation the ViewModels
     * survive, and `AddressViewModel` uses its entry token to decide whether to
     * reset the field. A restored token that did not match would wipe the query.
     */
    fun saveState(outState: Bundle) {
        outState.putParcelableArrayList(
            KEY_ENTRIES,
            ArrayList(_stack.map(::screenBundle)),
        )
        outState.putLongArray(KEY_TOKENS, entryTokens.toLongArray())
        outState.putLong(KEY_NEXT_TOKEN, nextEntryToken)
        outState.putString(KEY_PREFILL, addressPrefill)
        outState.putBoolean(KEY_NEW_TAB, addressNewTab)
    }

    /**
     * Replaces the stack with the one saved by [saveState]. Missing or
     * unrecognised state leaves the navigator at Home: a partial restore would
     * be worse than a clean root.
     */
    fun restoreState(savedState: Bundle?) {
        if (savedState == null) return
        val entries = savedState.getParcelableArrayList(KEY_ENTRIES, Bundle::class.java)
            ?: return
        if (entries.isEmpty()) return
        val screens = entries.map { it.toScreen() ?: return }
        // Home is the root invariant; a stack that does not start there is not
        // a state this app wrote.
        if (screens.first() != Screen.Home) return
        val tokens = savedState.getLongArray(KEY_TOKENS)?.toList() ?: return
        if (tokens.size != screens.size) return

        _stack.clear()
        _stack.addAll(screens)
        entryTokens.clear()
        entryTokens.addAll(tokens)
        // Never reuse an entry token: a ViewModel that survived a configuration
        // change remembers the old ones.
        nextEntryToken = maxOf(
            savedState.getLong(KEY_NEXT_TOKEN, 0L),
            (tokens.maxOrNull() ?: 0L) + 1L,
        )
        addressPrefill = savedState.getString(KEY_PREFILL)
        addressNewTab = savedState.getBoolean(KEY_NEW_TAB, false)
    }

    /** Stable identity for the current stack entry, unchanged by recreation. */
    val topEntryToken: Long get() = entryTokens.last()

    fun push(screen: Screen) {
        _stack.add(screen)
        entryTokens.add(nextEntryToken++)
    }

    /**
     * Pushes [Screen.Address] with [prefill] already in its field. Browse uses
     * this when the URL it could not load is the thing to correct. When
     * [newTab] is true, submitting the address opens a new tab instead of
     * replacing the active one.
     */
    fun pushAddress(prefill: String? = null, newTab: Boolean = false) {
        addressPrefill = prefill
        addressNewTab = newTab
        push(Screen.Address)
    }

    /** The prefill for the Address entry being opened; consumed once. */
    fun consumeAddressPrefill(): String? {
        val text = addressPrefill
        addressPrefill = null
        return text
    }

    /** Whether the Address entry being opened should create a new tab; consumed once. */
    fun consumeAddressNewTab(): Boolean {
        val flag = addressNewTab
        addressNewTab = false
        return flag
    }

    fun pop() {
        if (_stack.size > 1) {
            val popped = _stack.last()
            if (popped.evictOnPop) _poppedKeys.add(popped.saveKey())
            _stack.removeAt(_stack.lastIndex)
            entryTokens.removeAt(entryTokens.lastIndex)
        }
    }

    /** Replaces the screen at [index] (screen identity reuse for Browse). */
    fun replace(index: Int, screen: Screen) {
        _stack[index] = screen
        entryTokens[index] = nextEntryToken++
    }

    /** Removes every non-root entry matching [predicate], preserving Home at index 0. */
    fun removeWhere(predicate: (Screen) -> Boolean) {
        for (i in _stack.lastIndex downTo 1) {
            if (predicate(_stack[i])) {
                if (_stack[i].evictOnPop) _poppedKeys.add(_stack[i].saveKey())
                _stack.removeAt(i)
                entryTokens.removeAt(i)
            }
        }
    }

    private fun screenBundle(screen: Screen): Bundle = Bundle().apply {
        when (screen) {
            Screen.Home -> putString(KEY_TYPE, TYPE_HOME)
            Screen.Address -> putString(KEY_TYPE, TYPE_ADDRESS)
            is Screen.More -> {
                putString(KEY_TYPE, TYPE_MORE)
                putString(KEY_FILTER, screen.homeFilter.name)
                putString(KEY_FOCUSED_URL, screen.focusedUrl)
            }
            Screen.Bookmarks -> putString(KEY_TYPE, TYPE_BOOKMARKS)
            Screen.History -> putString(KEY_TYPE, TYPE_HISTORY)
            Screen.Settings -> putString(KEY_TYPE, TYPE_SETTINGS)
            Screen.Licences -> putString(KEY_TYPE, TYPE_LICENCES)
            is Screen.Browse -> {
                putString(KEY_TYPE, TYPE_BROWSE)
                putString(KEY_URL, screen.initialUrl)
                putBoolean(KEY_AUTO_READER, screen.autoReader)
            }
            Screen.PageMore -> putString(KEY_TYPE, TYPE_PAGE_MORE)
            Screen.Tabs -> putString(KEY_TYPE, TYPE_TABS)
        }
    }

    private fun Bundle.toScreen(): Screen? = when (getString(KEY_TYPE)) {
        TYPE_HOME -> Screen.Home
        TYPE_ADDRESS -> Screen.Address
        TYPE_MORE -> {
            val filter = getString(KEY_FILTER)
                ?.let { runCatching { HomeFilter.valueOf(it) }.getOrNull() }
                ?: return null
            Screen.More(filter, getString(KEY_FOCUSED_URL))
        }
        TYPE_BOOKMARKS -> Screen.Bookmarks
        TYPE_HISTORY -> Screen.History
        TYPE_SETTINGS -> Screen.Settings
        TYPE_LICENCES -> Screen.Licences
        TYPE_BROWSE -> getString(KEY_URL)?.let { url ->
            Screen.Browse(url, autoReader = getBoolean(KEY_AUTO_READER, false))
        } ?: return null
        TYPE_PAGE_MORE -> Screen.PageMore
        TYPE_TABS -> Screen.Tabs
        else -> null
    }

    private companion object {
        const val KEY_ENTRIES = "navigator.entries"
        const val KEY_TOKENS = "navigator.entryTokens"
        const val KEY_NEXT_TOKEN = "navigator.nextEntryToken"
        const val KEY_PREFILL = "navigator.addressPrefill"
        const val KEY_NEW_TAB = "navigator.addressNewTab"

        const val KEY_TYPE = "type"
        const val KEY_FILTER = "filter"
        const val KEY_FOCUSED_URL = "focusedUrl"
        const val KEY_URL = "url"
        const val KEY_AUTO_READER = "autoReader"

        const val TYPE_HOME = "home"
        const val TYPE_ADDRESS = "address"
        const val TYPE_MORE = "more"
        const val TYPE_BOOKMARKS = "bookmarks"
        const val TYPE_HISTORY = "history"
        const val TYPE_SETTINGS = "settings"
        const val TYPE_LICENCES = "licences"
        const val TYPE_BROWSE = "browse"
        const val TYPE_PAGE_MORE = "page_more"
        const val TYPE_TABS = "tabs"
    }
}
