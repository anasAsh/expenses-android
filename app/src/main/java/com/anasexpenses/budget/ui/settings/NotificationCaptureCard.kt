package com.anasexpenses.budget.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.anasexpenses.budget.R
import com.anasexpenses.budget.notifications.capture.CapturedNotification
import com.anasexpenses.budget.notifications.capture.OrderNotificationListener
import com.anasexpenses.budget.ui.components.BudgetButton
import com.anasexpenses.budget.ui.components.BudgetCard
import com.anasexpenses.budget.ui.components.BudgetTextButton
import com.anasexpenses.budget.ui.theme.LocalSpacing
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How many captured notifications the card lists; Share sends all of them. */
private const val VISIBLE_ENTRIES = 15

/**
 * Debug card for the Talabat notification capture: shows whether notification access is
 * granted, links to the system screen that grants it, and lists what has been captured so the
 * text can be read or shared.
 */
@Composable
fun NotificationCaptureCard(
    captured: List<CapturedNotification>,
    onRefresh: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val s = LocalSpacing.current
    var accessGranted by remember { mutableStateOf(OrderNotificationListener.isAccessGranted(context)) }
    // Access is granted on a system screen and captures arrive in the background, so re-read
    // both whenever the user comes back.
    LifecycleResumeEffect(Unit) {
        accessGranted = OrderNotificationListener.isAccessGranted(context)
        onRefresh()
        onPauseOrDispose { }
    }
    val timeFormatter = remember { DateTimeFormatter.ofPattern("MMM d HH:mm:ss", Locale.getDefault()) }
    fun describe(n: CapturedNotification): String {
        val at = Instant.ofEpochMilli(n.postedAtMillis).atZone(ZoneId.systemDefault()).format(timeFormatter)
        return "$at · ${n.channelId}\n${n.title}\n${n.text}"
    }

    BudgetCard(modifier = modifier) {
        Text(
            stringResource(R.string.settings_capture_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(modifier = Modifier.height(s.xs))
        Text(
            stringResource(
                if (accessGranted) R.string.settings_capture_on else R.string.settings_capture_off,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(s.sm))
        if (!accessGranted) {
            BudgetButton(
                label = stringResource(R.string.settings_capture_grant),
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Text(
            stringResource(R.string.settings_capture_count, captured.size),
            style = MaterialTheme.typography.labelLarge,
        )
        if (captured.isNotEmpty()) {
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(s.sm)) {
                    captured.asReversed().take(VISIBLE_ENTRIES).forEach { n ->
                        Text(describe(n), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(s.sm)) {
                BudgetTextButton(
                    label = stringResource(R.string.settings_capture_share),
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, captured.joinToString("\n\n") { describe(it) })
                        }
                        context.startActivity(Intent.createChooser(send, null))
                    },
                )
                BudgetTextButton(
                    label = stringResource(R.string.settings_capture_clear),
                    onClick = onClear,
                )
            }
        }
    }
}
