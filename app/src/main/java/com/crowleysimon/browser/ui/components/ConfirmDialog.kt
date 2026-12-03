package com.crowleysimon.browser.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.res.stringResource
import com.crowleysimon.browser.R
import com.crowleysimon.browser.ui.LocalAppController
import com.crowleysimon.family.ui.components.ConfirmDialog as FamilyConfirmDialog

/** Thin wrapper around [FamilyConfirmDialog] that keeps [LocalAppController.modalOpen] in sync. */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val controller = LocalAppController.current
    DisposableEffect(controller) {
        controller.modalOpen = true
        onDispose { controller.modalOpen = false }
    }
    FamilyConfirmDialog(
        title = title,
        message = message,
        confirmLabel = confirmLabel,
        cancelLabel = stringResource(R.string.confirm_cancel),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
