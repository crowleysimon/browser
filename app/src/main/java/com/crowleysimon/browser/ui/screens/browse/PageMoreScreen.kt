package com.crowleysimon.browser.ui.screens.browse

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.browser.R
import com.crowleysimon.browser.reader.Article
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.nav.Screen
import com.crowleysimon.browser.web.CrossAppIntents
import com.crowleysimon.browser.web.DiscoveredFeed
import com.crowleysimon.browser.web.UrlRules
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.MutedText
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor

/** One numbered action in the Browse Page actions (`7`) screen. */
sealed interface PageMoreRow {
    val id: String

    data object SharePage : PageMoreRow {
        override val id: String = "share_page"
    }

    data object SaveArticle : PageMoreRow {
        override val id: String = "save_article"
    }

    data class SubscribeFeed(val feed: DiscoveredFeed) : PageMoreRow {
        override val id: String = "feed:${feed.url}"
    }

    data object Settings : PageMoreRow {
        override val id: String = "settings"
    }
}

/** Pure row builder for [PageMoreScreen], capped at 9 numbered items. */
fun buildPageMoreRows(state: BrowseState): List<PageMoreRow> = buildList {
    if (state.url.isNotBlank()) {
        add(PageMoreRow.SharePage)
    }
    if (state.mode == BrowseMode.READER && state.readerArticle != null) {
        add(PageMoreRow.SaveArticle)
    }
    for (feed in state.feeds) {
        // Keep the last slot for Settings so it is always reachable.
        if (size >= 8) break
        add(PageMoreRow.SubscribeFeed(feed))
    }
    add(PageMoreRow.Settings)
}

/**
 * Pushed Page actions menu from Browse (`7`): Share page, Save article to Notes
 * (when Reader mode is active), and Subscribe to feed (when feeds are detected).
 */
@Composable
fun PageMoreScreen(
    navigator: Navigator,
    viewModel: BrowseViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val shareChooserTitle = stringResource(R.string.page_more_chooser_share)
    val subscribeChooserTitle = stringResource(R.string.page_more_chooser_subscribe)

    val activate: (PageMoreRow) -> Unit = { row ->
        when (row) {
            PageMoreRow.SharePage -> {
                val intent = CrossAppIntents.sharePageIntent(state.title, state.url)
                runCatching {
                    context.startActivity(Intent.createChooser(intent, shareChooserTitle))
                }
                navigator.pop()
            }

            PageMoreRow.SaveArticle -> {
                val article: Article? = state.readerArticle
                if (article != null) {
                    val intent = CrossAppIntents.shareArticleIntent(article, state.url)
                    runCatching {
                        context.startActivity(Intent.createChooser(intent, shareChooserTitle))
                    }
                }
                navigator.pop()
            }

            is PageMoreRow.SubscribeFeed -> {
                val chooser = CrossAppIntents.createSubscribeChooser(
                    context = context,
                    feed = row.feed,
                    chooserTitle = subscribeChooserTitle,
                )
                runCatching { context.startActivity(chooser) }
                    .onFailure { viewModel.onExternalAppUnavailable() }
                navigator.pop()
            }

            PageMoreRow.Settings -> {
                // Replace the menu so Back from Settings returns to the page.
                navigator.pop()
                navigator.push(Screen.Settings)
            }
        }
    }

    PageMoreContent(
        rows = buildPageMoreRows(state),
        subtitle = UrlRules.hostOf(state.url) ?: state.url,
        onActivate = activate,
    )
}

/** Rendering-only Page actions menu (testable without VM/context). */
@Composable
fun PageMoreContent(
    rows: List<PageMoreRow>,
    subtitle: String,
    onActivate: (PageMoreRow) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(rows.size) {
        selected = selected.coerceIn(0, rows.lastIndex.coerceAtLeast(0))
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            title = stringResource(R.string.page_more_title),
            subtitle = subtitle.takeIf { it.isNotBlank() },
        )
        DpadList(
            items = rows,
            keyOf = { it.id },
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            onConfirm = onActivate,
            numberedItems = rows.size.coerceAtMost(9),
            modifier = Modifier.weight(1f),
        ) { item, focused ->
            val index = rows.indexOf(item)
            val label = when (item) {
                PageMoreRow.SharePage -> stringResource(R.string.page_more_share_page)
                PageMoreRow.SaveArticle -> stringResource(R.string.page_more_save_article)
                is PageMoreRow.SubscribeFeed -> {
                    if (item.feed.title.isNotBlank()) {
                        stringResource(R.string.page_more_subscribe_feed_named, item.feed.title)
                    } else {
                        stringResource(R.string.page_more_subscribe_feed)
                    }
                }

                PageMoreRow.Settings -> stringResource(R.string.settings_title)
            }
            val secondary = when (item) {
                is PageMoreRow.SubscribeFeed -> UrlRules.hostOf(item.feed.url) ?: item.feed.url
                else -> null
            }
            FocusableRow(
                focused = focused,
                shortcutNumber = shortcutNumberFor(index),
                hideShortcutSemantics = true,
                onClick = { onActivate(item) },
            ) {
                Column {
                    Text(
                        text = label,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.numberedSemantics(index, label),
                    )
                    if (secondary != null) {
                        MutedText(text = secondary)
                    }
                }
            }
        }
        HintBar(hints = emptyList())
    }
}
