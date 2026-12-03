package com.crowleysimon.browser.ui.screens.licences

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.crowleysimon.browser.R
import com.crowleysimon.browser.data.Licenses
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.browser.ui.nav.Navigator

/**
 * Read-only licences list (podcasts read-only pattern): one DpadList moves
 * itself so Up/Down scrolls (wrapUp=false — a control-less screen doesn't
 * wrap); OK does nothing; `Back · Close` hint bar.
 */
@Composable
fun LicencesScreen(navigator: Navigator) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val entries = remember { Licenses.entries }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.licences_title))
        DpadList(
            items = entries,
            keyOf = { it.groupPrefix },
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            onConfirm = {},
            wrapUp = false,
            modifier = Modifier.weight(1f),
        ) { entry, focused ->
            FocusableRow(focused = focused, onClick = {}) {
                Text(
                    text = entry.name,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = entry.licence,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        HintBar(hints = emptyList())
    }
}
