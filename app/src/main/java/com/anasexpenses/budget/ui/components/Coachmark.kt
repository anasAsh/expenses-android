package com.anasexpenses.budget.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.anasexpenses.budget.ui.theme.LocalSpacing
import kotlinx.coroutines.delay

/**
 * Lightweight onboarding tooltip. Renders as a small popup that auto-dismisses
 * after [autoDismissMs] (default 6 s) or on tap of its action button.
 *
 * @param visible whether to show the popup
 * @param onDismiss invoked when the tooltip dismisses for any reason
 * @param body the primary message
 * @param actionLabel label of the dismiss button (e.g., "Got it")
 * @param alignment where the popup sits within its parent
 * @param offset pixel nudge from [alignment], e.g. to clear a FAB
 */
@Composable
fun Coachmark(
    visible: Boolean,
    onDismiss: () -> Unit,
    body: String,
    actionLabel: String,
    modifier: Modifier = Modifier,
    autoDismissMs: Long = 6_000L,
    alignment: Alignment = Alignment.TopStart,
    offset: IntOffset = IntOffset.Zero,
) {
    if (!visible) return
    LaunchedEffect(visible) {
        if (visible) {
            delay(autoDismissMs)
            onDismiss()
        }
    }
    Popup(
        alignment = alignment,
        offset = offset,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false),
    ) {
        val s = LocalSpacing.current
        Surface(
            modifier = modifier.padding(s.lg),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier.padding(s.md),
                verticalArrangement = Arrangement.spacedBy(s.xs),
            ) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = onDismiss) { Text(actionLabel) }
            }
        }
    }
}
