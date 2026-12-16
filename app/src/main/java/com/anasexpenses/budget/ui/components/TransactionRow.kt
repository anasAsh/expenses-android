package com.anasexpenses.budget.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anasexpenses.budget.R
import com.anasexpenses.budget.data.local.entity.TransactionEntity
import com.anasexpenses.budget.data.local.entity.TxStatus
import com.anasexpenses.budget.domain.FeatureFlags
import com.anasexpenses.budget.domain.PrdConstants
import com.anasexpenses.budget.domain.money.CurrencyToJodConverter
import com.anasexpenses.budget.ui.theme.LocalSpacing
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * One transaction in a list. Leading avatar (merchant initials in
 * primaryContainer), primary/secondary text in the center, a mono `MoneyText`
 * on the trailing edge, and an optional status pill for needs-review rows.
 */
@Composable
fun TransactionRow(
    transaction: TransactionEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accountNamesById: Map<Long, String> = emptyMap(),
) {
    val s = LocalSpacing.current
    val dateStr = remember(transaction.dateEpochDay) {
        LocalDate.ofEpochDay(transaction.dateEpochDay).format(DateTimeFormatter.ISO_LOCAL_DATE)
    }
    val isTransfer = transaction.transferAccountId != null
    val needsCategory =
        !isTransfer && transaction.categoryId == null && transaction.status != TxStatus.DISMISSED
    val needsReview = transaction.status == TxStatus.NEEDS_REVIEW
    val identifierUnmapped = FeatureFlags.ACCOUNTS_ENABLED &&
        transaction.accountId == null && !transaction.cardLast4.isNullOrEmpty()

    val container = if (needsCategory) {
        MaterialTheme.colorScheme.tertiaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val initial = transaction.merchant.firstOrNull()?.uppercaseChar()?.toString().orEmpty()
    val transferDestinationName = transaction.transferAccountId?.let { accountNamesById[it] }
    val subtitle = if (isTransfer && transferDestinationName != null) {
        stringResource(R.string.transfer_to_account, transferDestinationName) + " · " + dateStr
    } else {
        dateStr
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = container),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier.padding(s.lg),
            horizontalArrangement = Arrangement.spacedBy(s.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Leading avatar with merchant initial.
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            // Primary + secondary text.
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    transaction.merchant,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (needsCategory) {
                    Text(
                        stringResource(R.string.transaction_needs_category),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (needsReview) {
                    StatusPill(
                        label = stringResource(R.string.needs_review_badge),
                        tone = StatusPillTone.Caution,
                    )
                    val reasonRes = when {
                        identifierUnmapped ->
                            R.string.needs_review_reason_unmapped_account
                        transaction.confidence < PrdConstants.CONFIDENCE_AUTO_MIN ->
                            R.string.needs_review_reason_low_confidence
                        CurrencyToJodConverter.mentionsForeignCurrency(transaction.rawSms) ->
                            R.string.needs_review_reason_currency
                        else ->
                            R.string.needs_review_reason_ambiguous
                    }
                    Text(
                        stringResource(reasonRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // Trailing money.
            MoneyText(
                milliJod = transaction.amountMilliJod,
                size = MoneySize.Medium,
                showCurrency = false,
            )
        }
    }
}
