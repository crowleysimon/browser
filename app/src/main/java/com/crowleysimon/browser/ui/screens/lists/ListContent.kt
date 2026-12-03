package com.crowleysimon.browser.ui.screens.lists

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.crowleysimon.browser.R
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.MutedText
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor

/**
 * Shared rendering for the Bookmarks/History screens: numbered self-moving
 * rows, wrapping, empty state, and a `*` hint naming the action it triggers.
 * Strings come from resources; tests pin the literal copy.
 *
 * [moreLabel] lets a screen name the destructive action `*` performs instead
 * of the generic "More"; [showMoreHint] omits the hint when that action cannot
 * run (for example an empty Bookmarks list).
 */
@Composable
fun ListContent(
    title: String,
    emptyTitle: String,
    rows: List<ListRow>,
    selected: Int,
    onSelectedChange: (Int) -> Unit,
    onActivate: (String) -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    emptyHint: String = "",
    selectionVisible: Boolean = true,
    moreLabel: String = stringResource(R.string.hint_more),
    showMoreHint: Boolean = true,
) {
    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(title = title)
        if (rows.isEmpty()) {
            EmptyState(
                title = emptyTitle,
                subtitle = emptyHint.ifEmpty { null },
                modifier = Modifier.weight(1f),
            )
        } else {
            val indexed = rows.mapIndexed { index, row -> index to row }
            DpadList(
                items = indexed,
                keyOf = { (_, row) -> row.id },
                selectedIndex = selected,
                onSelectedIndexChange = onSelectedChange,
                onConfirm = { (_, row) -> onActivate(row.url) },
                numberedItems = indexed.size.coerceAtMost(9),
                selectionVisible = selectionVisible,
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) { (index, item), focused ->
                FocusableRow(
                    focused = focused,
                    shortcutNumber = shortcutNumberFor(index),
                    hideShortcutSemantics = true,
                    onClick = { onActivate(item.url) },
                ) {
                    Text(
                        text = item.title,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.numberedSemantics(index, item.title),
                    )
                    MutedText(text = item.url)
                }
            }
        }
        HintBar(
            hints = if (showMoreHint) {
                listOf(Hint(key = "*", label = moreLabel, onClick = onMore))
            } else {
                emptyList()
            },
        )
    }
}
