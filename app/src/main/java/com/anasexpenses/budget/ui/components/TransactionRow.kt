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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anasexpenses.budget.R
import com.anasexpenses.budget.data.local.entity.TransactionEntity
import com.anasexpenses.budget.data.local.entity.TxStatus
import com.anasexpenses.budget.domain.FeatureFlags
import com.anasexpenses.budget.domain.PrdConstants
import com.anasexpenses.budget.domain.money.CurrencyToJodConverter
import com.anasexpenses.budget.ui.theme.LocalSpacing
import com.anasexpenses.budget.ui.theme.categoryAccentFor
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val AvatarSize = 40.dp
private val TimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/**
 * One day's transactions as a single card: compact rows separated by hairlines. Callers put
 * the day label above it, so rows show the time rather than repeating the date.
 */
@Composable
fun TransactionDayCard(
    transactions: List<TransactionEntity>,
    onTransactionClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    categoryNamesById: Map<Long, String> = emptyMap(),
    accountNamesById: Map<Long, String> = emptyMap(),
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        transactions.forEachIndexed { index, t ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = LocalSpacing.current.lg + AvatarSize + LocalSpacing.current.md),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            TransactionRow(
                transaction = t,
                onClick = { onTransactionClick(t.id) },
                categoryName = t.categoryId?.let { categoryNamesById[it] },
                accountNamesById = accountNamesById,
                showDate = false,
            )
        }
    }
}

/**
 * One transaction: avatar tinted with its category accent, merchant over a one-line summary
 * (category, then time or date), and the amount on the trailing edge. A row that still needs
 * attention says why in the caution colour instead of the summary. Draws no background of its
 * own; place it in a [TransactionDayCard] or another surface.
 */
@Composable
fun TransactionRow(
    transaction: TransactionEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    categoryName: String? = null,
    accountNamesById: Map<Long, String> = emptyMap(),
    showDate: Boolean = true,
) {
    val s = LocalSpacing.current
    val cs = MaterialTheme.colorScheme
    val isTransfer = transaction.transferAccountId != null
    val dismissed = transaction.status == TxStatus.DISMISSED
    val needsCategory = !isTransfer && transaction.categoryId == null && !dismissed
    val needsReview = transaction.status == TxStatus.NEEDS_REVIEW
    val identifierUnmapped = FeatureFlags.ACCOUNTS_ENABLED &&
        transaction.accountId == null && !transaction.cardLast4.isNullOrEmpty()

    val whenText = remember(transaction.dateEpochDay, transaction.timeSecondOfDay, showDate) {
        if (showDate) {
            LocalDate.ofEpochDay(transaction.dateEpochDay).format(DateTimeFormatter.ISO_LOCAL_DATE)
        } else {
            LocalTime.ofSecondOfDay(transaction.timeSecondOfDay.toLong().coerceIn(0L, 86_399L))
                .format(TimeFormatter)
        }
    }
    val transferDestinationName = transaction.transferAccountId?.let { accountNamesById[it] }
    val what = when {
        isTransfer && transferDestinationName != null ->
            stringResource(R.string.transfer_to_account, transferDestinationName)
        needsCategory -> stringResource(R.string.transaction_needs_category)
        else -> categoryName
    }
    val attentionReason: Int? = when {
        !needsReview -> null
        identifierUnmapped -> R.string.needs_review_reason_unmapped_account
        transaction.confidence < PrdConstants.CONFIDENCE_AUTO_MIN -> R.string.needs_review_reason_low_confidence
        CurrencyToJodConverter.mentionsForeignCurrency(transaction.rawSms) -> R.string.needs_review_reason_currency
        else -> R.string.needs_review_reason_ambiguous
    }
    val accent = categoryAccentFor(categoryName)
    val initial = transaction.merchant.firstOrNull()?.uppercaseChar()?.toString().orEmpty()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = s.lg, vertical = s.md),
        horizontalArrangement = Arrangement.spacedBy(s.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(AvatarSize)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initial,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                // The neutral accent is too pale to carry a letter on its own tint.
                color = if (categoryName.isNullOrBlank()) cs.onSurfaceVariant else accent,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                transaction.merchant,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(s.xs)) {
                if (what != null) {
                    Text(
                        text = what,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (needsCategory) cs.tertiary else cs.onSurfaceVariant,
                        fontWeight = if (needsCategory) FontWeight.Medium else null,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text("·", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                Text(
                    text = whenText,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            if (attentionReason != null) {
                Text(
                    stringResource(attentionReason),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.tertiary,
                )
            }
        }
        MoneyText(
            milliJod = transaction.amountMilliJod,
            size = MoneySize.Medium,
            showCurrency = false,
            color = if (dismissed) cs.onSurfaceVariant else cs.onSurface,
        )
    }
}
