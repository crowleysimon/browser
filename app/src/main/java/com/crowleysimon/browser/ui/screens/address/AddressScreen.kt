package com.crowleysimon.browser.ui.screens.address

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.crowleysimon.family.ui.input.isInitialPress
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.browser.R
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.MutedText
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.web.Suggestion
import com.crowleysimon.browser.web.TypedAction

/**
 * The Address screen, following the podcasts SearchScreen pattern: a
 * BasicTextField with system IME over a self-moving suggestion list. Hardware
 * shortcuts are disabled while the field has focus (IME gate). The bar offers
 * an app-owned Hide keyboard action rather than trusting the IME to pass Back
 * through; if Back does reach the screen, it also releases the field so the
 * next Back reaches BrowserRoot and pops the screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddressScreen(
    navigator: Navigator,
    viewModel: AddressViewModel = hiltViewModel(),
) {
    val controller = LocalAppController.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    // The field takes focus on entry (below), so hints start in the IME state;
    // the callback keeps this in step with the same signal as the shortcut gate.
    var fieldFocused by remember { mutableStateOf(true) }
    var imeWasVisible by remember { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }
    val resultsFocus = remember { FocusRequester() }
    // The field is a controlled TextFieldValue so an entry prefilled from the
    // current page can select the whole URL; typing then replaces it.
    var fieldValue by remember { mutableStateOf(TextFieldValue(state.text)) }
    val keyboardController = LocalSoftwareKeyboardController.current

    val leaveField: () -> Unit = {
        keyboardController?.hide()
        controller.hardwareShortcutsEnabled = true
        // Always hand focus to the results surface, even when it has no rows.
        // Clearing focus looks equivalent, but it clears the Compose owner as
        // well as Android focus; Android then asks the root view for a new
        // focus target and Compose's search lands back on the text field, so
        // the IME immediately returns. A normal focus move stays inside
        // Compose and releases the field for real. With no rows the bar still
        // hides, because there is no action to describe.
        resultsFocus.requestFocus()
    }

    LaunchedEffect(Unit) {
        // Activity-scoped ViewModel: reset only a fresh navigation entry, not
        // the composition rebuilt by a configuration change.
        viewModel.onScreenEntry(navigator.topEntryToken)
        fieldFocus.requestFocus()
    }
    // Keep the controlled field in step with the ViewModel, but only replace
    // its value when the text (or the entry selection) actually changed. An
    // ordinary keystroke already updated fieldValue in onValueChange; letting
    // this effect rebuild it would drop the IME's composing region.
    LaunchedEffect(state.text, state.selectAllOnEntry) {
        if (state.text != fieldValue.text || state.selectAllOnEntry) {
            fieldValue = TextFieldValue(
                text = state.text,
                selection = if (state.selectAllOnEntry) {
                    TextRange(0, state.text.length)
                } else {
                    TextRange(state.text.length)
                },
            )
        }
    }
    LaunchedEffect(state.suggestions.size) {
        selected = selected.coerceIn(0, state.suggestions.lastIndex.coerceAtLeast(0))
    }
    val imeVisible = WindowInsets.isImeVisible
    LaunchedEffect(imeVisible, fieldFocused) {
        if (imeWasVisible && !imeVisible && fieldFocused) {
            // The system IME consumes the first Back and hides itself but
            // leaves the field focused. Release it here so the IME stops
            // owning Back, the shortcut gate reopens, and the next Back can
            // pop through BrowserRoot. If Down already moved focus into the
            // suggestions, leave that focus alone.
            leaveField()
        }
        imeWasVisible = imeVisible
    }
    DisposableEffect(Unit) {
        onDispose { controller.hardwareShortcutsEnabled = true }
    }
    BackHandler(enabled = fieldFocused) {
        // Where the IME does not consume Back (a hardware keyboard, or the
        // JVM tests), the first Back still only dismisses the field.
        leaveField()
    }

    // OK on the field acts on the typed text only: browse-or-search it. A
    // suggestion opens only from the list, after Down/▼ moves focus there, so
    // an unhighlighted row is never a hidden target and the bar's verb always
    // names what OK will do.
    val activate: () -> Unit = {
        viewModel.activateFocused()
    }

    // The same focus container as the kit's rows and filter chip: a
    // surfaceContainerLow fill whose primary 2 dp border and larger corner
    // only appear while the field owns focus. Without it the empty field is
    // just a cursor, which does not tell a keypad user whether typing will
    // edit the address or move through the suggestions below.
    val motion = MaterialTheme.motionScheme
    val fieldBorderColor by animateColorAsState(
        targetValue = if (fieldFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = motion.fastEffectsSpec(),
        label = "addressFieldBorder",
    )
    val fieldCorner by animateDpAsState(
        targetValue = if (fieldFocused) 20.dp else 14.dp,
        animationSpec = motion.fastSpatialSpec(),
        label = "addressFieldCorner",
    )
    val fieldShape = RoundedCornerShape(fieldCorner)

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerLow, fieldShape)
                .border(2.dp, fieldBorderColor, fieldShape)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            BasicTextField(
                value = fieldValue,
                onValueChange = { value ->
                    fieldValue = value
                    viewModel.onTextChange(value.text)
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { activate() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(fieldFocus)
                    .onFocusChanged { focusState ->
                        fieldFocused = focusState.isFocused
                        controller.hardwareShortcutsEnabled = !focusState.isFocused
                    }
                    // Traditional T9 consumes Down for its candidate strip and
                    // OK as a commit of its composing word before the normal key
                    // preview runs. Intercept both ahead of the IME: Down moves
                    // into the list, and OK submits the typed query in one
                    // press instead of only appending a space and staying here.
                    // The typed text already includes the composing characters,
                    // so this is also the commit the IME would have performed.
                    .onPreInterceptKeyBeforeSoftKeyboard { event ->
                        if (event.type == KeyEventType.KeyDown &&
                            isInitialPress(event.nativeKeyEvent.repeatCount) &&
                            (event.key == Key.DirectionCenter || event.key == Key.Enter)
                        ) {
                            activate()
                            true
                        } else if (event.type == KeyEventType.KeyDown &&
                            event.key == Key.DirectionDown
                        ) {
                            // With rows, ▼ moves into the list. With none it is
                            // the bar's Hide keyboard action, so it must release
                            // the field rather than fall through to an IME that
                            // consumes Down for its candidate strip.
                            if (state.suggestions.isNotEmpty()) {
                                resultsFocus.requestFocus()
                            } else {
                                leaveField()
                            }
                            true
                        } else {
                            false
                        }
                    }
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown &&
                            isInitialPress(event.nativeKeyEvent.repeatCount) &&
                            (event.key == Key.DirectionCenter || event.key == Key.Enter)
                        ) {
                            // Fallback for dispatch paths where the IME did not
                            // take OK (a hardware keyboard, or the JVM tests
                            // that drive the Activity directly).
                            activate()
                            true
                        } else if (event.type == KeyEventType.KeyDown &&
                            event.key == Key.DirectionDown
                        ) {
                            // Fallback for dispatch paths where the IME did not
                            // take Down (a hardware keyboard, or the JVM tests
                            // that drive the Activity directly). With no rows,
                            // Down is the bar's Hide keyboard action.
                            if (state.suggestions.isNotEmpty()) {
                                resultsFocus.requestFocus()
                            } else {
                                leaveField()
                            }
                            true
                        } else if (event.type == KeyEventType.KeyDown &&
                            (event.key == Key.Backspace || event.key == Key.Delete)
                        ) {
                            // The T9 IME's Delete can move the caret instead of
                            // erasing; edit the text here and consume the key so
                            // the IME cannot. Repeats count, so a held key keeps
                            // erasing.
                            val currentText = fieldValue.text
                            val sel = fieldValue.selection
                            val (newText, newCursor) = if (!sel.collapsed) {
                                val start = sel.min.coerceIn(0, currentText.length)
                                val end = sel.max.coerceIn(start, currentText.length)
                                currentText.removeRange(start, end) to start
                            } else if (sel.start > 0) {
                                val pos = sel.start.coerceAtMost(currentText.length)
                                currentText.removeRange(pos - 1, pos) to (pos - 1)
                            } else if (currentText.isNotEmpty()) {
                                val trimmed = currentText.dropLast(1)
                                trimmed to trimmed.length
                            } else {
                                currentText to 0
                            }
                            fieldValue = TextFieldValue(newText, TextRange(newCursor))
                            viewModel.onTextChange(newText)
                            true
                        } else {
                            false
                        }
                    },
                decorationBox = { innerTextField ->
                    if (state.text.isEmpty()) {
                        Text(
                            text = stringResource(R.string.address_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            // A plain Text child merges into BasicTextField's
                            // own semantics, and the flow suites pin an empty
                            // bar's field text as exactly "". Asking for a
                            // merged node of its own keeps the prompt separate
                            // from the field, the way the old sibling label
                            // was.
                            modifier = Modifier.semantics(mergeDescendants = true) {},
                        )
                    }
                    innerTextField()
                },
            )
        }
        if (state.suggestions.isEmpty() && state.text.isNotBlank()) {
            EmptyState(
                title = stringResource(R.string.address_no_matches),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(resultsFocus)
                    .focusable()
                    .testTag("address-results"),
            )
        } else {
            DpadList(
                items = state.suggestions,
                keyOf = { it.url },
                selectedIndex = selected,
                onSelectedIndexChange = { selected = it },
                onConfirm = { suggestion -> viewModel.activateFocused(suggestion) },
                modifier = Modifier.weight(1f).testTag("address-results"),
                focusRequester = resultsFocus,
                autoFocus = false,
                onVerticalMove = { index, down ->
                    // Like Home's list: Up only leaves the suggestions from the
                    // first row, so it steps back through the rows above the
                    // current one instead of abandoning the list from any row.
                    if (!down && index == 0) {
                        fieldFocus.requestFocus()
                        true
                    } else {
                        false
                    }
                },
            ) { item, focused ->
                FocusableRow(
                    focused = focused,
                    onClick = { viewModel.activateFocused(item) },
                ) {
                    Text(
                        text = when (item.typedAction) {
                            TypedAction.SEARCH -> stringResource(R.string.address_search_for, item.title)
                            TypedAction.OPEN -> stringResource(R.string.address_go_to, item.title)
                            null -> item.title.ifBlank { item.url }
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    MutedText(text = item.url)
                }
            }
        }
        // While the field owns the IME, the bar names only app-owned actions:
        // OK, the D-pad route into the suggestions, and the IME's mode key.
        // Back is the IME's key and can silently undo a T9 word instead of
        // hiding the keyboard, so it is not advertised. With no suggestions
        // there is nowhere for ▼ to go, so it becomes the explicit Hide
        // keyboard action rather than a dead chip. Once focus leaves the field,
        // the bar names the list instead: OK opens the selected row, ▲ returns
        // to the field, and Back closes the screen. With no rows there is no
        // action to describe, so the bar hides.
        val hasSuggestions = state.suggestions.isNotEmpty()
        HintBar(
            hints = when {
                fieldFocused -> listOf(
                    Hint(key = "OK", label = stringResource(R.string.hint_go), onClick = activate),
                    if (hasSuggestions) {
                        Hint(
                            key = "▼",
                            label = stringResource(R.string.hint_suggestions),
                            onClick = { resultsFocus.requestFocus() },
                        )
                    } else {
                        Hint(
                            key = "▼",
                            label = stringResource(R.string.hint_hide_keyboard),
                            onClick = leaveField,
                        )
                    },
                    // The field is edited through Traditional T9, whose default
                    // Next Input Mode key is `#` (abc → Predictive → 123). The
                    // app's own `#` shortcut is gated while the field has focus,
                    // so the key reaches the IME and is the only route to literal
                    // digits and punctuation for IP addresses, ports and query
                    // strings. Name it here, or nothing on the screen advertises
                    // that a 123 mode exists.
                    Hint(
                        key = "#",
                        label = stringResource(R.string.hint_digits),
                    ),
                )
                hasSuggestions -> buildList {
                    add(Hint(key = "OK", label = stringResource(R.string.hint_open), onClick = { viewModel.activateFocused(state.suggestions.getOrNull(selected)) }))
                    // Up only returns to the field from the first row; on any
                    // other row it steps up through the list, so the bar must
                    // not promise Field where it cannot go.
                    if (selected == 0) {
                        add(
                            Hint(
                                key = "▲",
                                label = stringResource(R.string.hint_field),
                                onClick = { fieldFocus.requestFocus() },
                            ),
                        )
                    }
                    add(
                        Hint(
                            key = "Back",
                            label = stringResource(R.string.hint_close),
                            onClick = { if (!controller.handleBack()) navigator.pop() },
                        ),
                    )
                }
                else -> emptyList()
            },
        )
    }
}
