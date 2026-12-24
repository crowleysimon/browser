package com.crowleysimon.browser.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.browser.R
import com.crowleysimon.browser.block.BlocklistStatus
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.browser.ui.components.ConfirmDialog
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.MutedText
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * The podcasts SettingsScreen pattern: the screen builds simple rows
 * (text + action + Left/Right adjust) from the ViewModel state, and one
 * DpadList renders and moves them. Display rows carry [SettingsDisplayRow]
 * because the ViewModel state keeps its richer [SettingsRow] shape.
 */
private data class SettingsDisplayRow(
    val key: String,
    val text: String,
    val action: (() -> Unit)?,
    val adjust: ((Int) -> Unit)? = null,
    val detail: String? = null,
)

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(),
) {
    val controller = LocalAppController.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(state.rows.size) {
        selected = selected.coerceIn(0, state.rows.lastIndex.coerceAtLeast(0))
    }

    val engineNames = listOf(
        stringResource(R.string.engine_duckduckgo),
        stringResource(R.string.engine_startpage),
        stringResource(R.string.engine_google),
        stringResource(R.string.engine_bing),
    )
    val hintStyleNames = listOf(
        stringResource(R.string.hint_style_default),
        stringResource(R.string.hint_style_compact),
        stringResource(R.string.hint_style_off),
    )
    val onOff: @Composable (Boolean) -> String = { on ->
        stringResource(if (on) R.string.settings_on else R.string.settings_off)
    }

    val rows = state.rows.map { entry ->
        val label = settingsRowLabel(entry.kind)
        val value = when (val stateValue = entry.value) {
            is SettingsValue.Engine -> engineNames.getOrNull(stateValue.engine.ordinal) ?: stateValue.engine.name
            is SettingsValue.Percent -> stateValue.percent.toString() + "%"
            is SettingsValue.Toggle -> onOff(stateValue.on)
            is SettingsValue.HintStyle -> hintStyleNames.getOrNull(stateValue.style.ordinal) ?: stateValue.style.name
            SettingsValue.Action -> null
        }
        SettingsDisplayRow(
            key = entry.id,
            text = if (value != null) "$label: $value" else label,
            action = {
                if (entry.kind == SettingsKind.CLEAR_HISTORY) {
                    controller.modalOpen = true
                }
                viewModel.activate(entry.kind)
            },
            adjust = if (entry.kind in ADJUSTABLE_KINDS) {
                { direction -> viewModel.adjust(entry.kind, left = direction < 0) }
            } else {
                null
            },
            detail = if (entry.kind == SettingsKind.UPDATE_BLOCKLIST) {
                if (state.blocklistUpdatedAt != null) {
                    stringResource(
                        R.string.settings_blocklist_updated,
                        formatDate(state.blocklistUpdatedAt),
                    )
                } else {
                    stringResource(R.string.settings_blocklist_never)
                }
            } else {
                null
            },
        )
    }
    val numbered = rows.mapIndexed { index, row -> index to row }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.settings_title))
        DpadList(
            items = numbered,
            keyOf = { (_, row) -> row.key },
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            onConfirm = { (_, row) -> row.action?.invoke() },
            numberedItems = numbered.size.coerceAtMost(9),
            selectionVisible = !state.pendingClear,
            modifier = Modifier.weight(1f),
            onHorizontal = { direction ->
                numbered.getOrNull(selected)?.second?.adjust?.invoke(direction) != null
            },
        ) { (index, item), focused ->
            FocusableRow(
                focused = focused,
                shortcutNumber = shortcutNumberFor(index),
                hideShortcutSemantics = true,
                onClick = item.action,
            ) {
                Text(
                    text = item.text,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.numberedSemantics(index, item.text),
                )
                item.detail?.let { detail -> MutedText(text = detail) }
            }
        }
        if (state.blocklistStatus == BlocklistStatus.FAILED) {
            MutedText(
                text = stringResource(R.string.settings_blocklist_failed),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
        if (state.storageFailed) {
            MutedText(
                text = stringResource(R.string.settings_write_failed),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
        val adjustLabel = stringResource(R.string.hint_adjust)
        HintBar(
            hints = listOfNotNull(
                numbered.getOrNull(selected)?.second?.adjust?.let { adjust ->
                    Hint(key = "◀▶", label = adjustLabel, onClick = { adjust(1) })
                },
            ),
        )
    }

    if (state.pendingClear) {
        ConfirmDialog(
            title = stringResource(R.string.clear_history_confirm_title),
            message = stringResource(R.string.clear_history_confirm_message),
            confirmLabel = stringResource(R.string.clear_history_confirm_button),
            onConfirm = viewModel::clearHistoryConfirmed,
            onDismiss = viewModel::cancelClear,
        )
    }
}

private val ADJUSTABLE_KINDS = setOf(
    SettingsKind.SEARCH_ENGINE,
    SettingsKind.TEXT_ZOOM,
    SettingsKind.PAGE_ZOOM,
    SettingsKind.BLOCKLIST,
    SettingsKind.NIGHT_MODE,
    SettingsKind.HINT_BAR,
)

@Composable
private fun settingsRowLabel(kind: SettingsKind): String = when (kind) {
    SettingsKind.SEARCH_ENGINE -> stringResource(R.string.settings_search_engine)
    SettingsKind.TEXT_ZOOM -> stringResource(R.string.settings_text_zoom)
    SettingsKind.PAGE_ZOOM -> stringResource(R.string.settings_page_zoom)
    SettingsKind.BLOCKLIST -> stringResource(R.string.settings_blocklist)
    SettingsKind.UPDATE_BLOCKLIST -> stringResource(R.string.settings_update_blocklist)
    SettingsKind.NIGHT_MODE -> stringResource(R.string.settings_night_mode)
    SettingsKind.HINT_BAR -> stringResource(R.string.settings_hint_bar)
    SettingsKind.CLEAR_HISTORY -> stringResource(R.string.settings_clear_history)
    SettingsKind.LICENCES -> stringResource(R.string.settings_licences)
    SettingsKind.FOLLOW_FAMILY -> stringResource(R.string.settings_follow_family)
}

private fun formatDate(epochMillis: Long?): String {
    if (epochMillis == null) return ""
    return DateTimeFormatter.ofPattern("d MMM")
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(epochMillis))
}
