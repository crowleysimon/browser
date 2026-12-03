package com.crowleysimon.browser.ui.screens.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.crowleysimon.browser.R
import com.crowleysimon.browser.ui.nav.HomeFilter
import com.crowleysimon.family.ui.input.isInitialPress

/**
 * Both Home filters as peer chips rather than one relabelled pill: the inactive
 * choice is always readable, so Bookmarks is discoverable without pressing
 * Left/Right first. The active chip is filled, and the focused bar outlines it
 * so a keypad user can see where the D-pad is.
 *
 * The row is the single focus target. Left/Right (and OK, matching the old
 * chip) select the other filter, Down enters the list, and the parent handles
 * Up back to the address row.
 */
@Composable
fun HomeFilterBar(
    active: HomeFilter,
    focused: Boolean,
    onSelect: (HomeFilter) -> Unit,
    onEnterList: () -> Unit,
    onFocused: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft, Key.DirectionRight -> {
                        onFocused()
                        onSelect(active.other())
                        true
                    }

                    Key.DirectionCenter, Key.Enter -> {
                        if (!isInitialPress(event.nativeKeyEvent.repeatCount)) {
                            return@onPreviewKeyEvent true
                        }
                        onFocused()
                        onSelect(active.other())
                        true
                    }

                    Key.DirectionDown -> {
                        onEnterList()
                        true
                    }

                    else -> false
                }
            },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            label = stringResource(R.string.home_filter_recents),
            isSelected = active == HomeFilter.RECENTS,
            focused = focused,
            onClick = {
                onFocused()
                if (active != HomeFilter.RECENTS) onSelect(HomeFilter.RECENTS)
            },
        )
        FilterChip(
            label = stringResource(R.string.home_filter_bookmarks),
            isSelected = active == HomeFilter.BOOKMARKS,
            focused = focused,
            onClick = {
                onFocused()
                if (active != HomeFilter.BOOKMARKS) onSelect(HomeFilter.BOOKMARKS)
            },
        )
    }
}

@Composable
private fun FilterChip(
    label: String,
    isSelected: Boolean,
    focused: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(999.dp)
    val motion = MaterialTheme.motionScheme
    val container by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = motion.fastEffectsSpec(),
        label = "filterChipContainer",
    )
    val border by animateColorAsState(
        targetValue = if (focused && isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            Color.Transparent
        },
        animationSpec = motion.fastEffectsSpec(),
        label = "filterChipBorder",
    )
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
        ),
        color = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .focusProperties { canFocus = false }
            .clip(shape)
            .background(color = container, shape = shape)
            .border(width = 2.dp, color = border, shape = shape)
            .clickable(onClick = onClick)
            .semantics { selected = isSelected }
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

/** The other filter; Home has exactly two, so this is also the cycle target. */
private fun HomeFilter.other(): HomeFilter = when (this) {
    HomeFilter.RECENTS -> HomeFilter.BOOKMARKS
    HomeFilter.BOOKMARKS -> HomeFilter.RECENTS
}
