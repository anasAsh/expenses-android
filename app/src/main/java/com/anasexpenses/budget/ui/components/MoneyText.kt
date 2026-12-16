package com.anasexpenses.budget.ui.components

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import com.anasexpenses.budget.domain.money.formatJodDisplay
import com.anasexpenses.budget.ui.theme.LocalAmountTypography

enum class MoneySize { Small, Medium, Large }

/**
 * Render a milli-JOD amount using tabular figures and thousands separators.
 *
 * The amount is rendered LTR even inside an RTL row so that "12.450 JOD"
 * never re-orders. A trailing currency suffix is included unless [showCurrency]
 * is false.
 */
@Composable
fun MoneyText(
    milliJod: Long,
    modifier: Modifier = Modifier,
    size: MoneySize = MoneySize.Medium,
    showCurrency: Boolean = true,
    color: Color = LocalContentColor.current,
) {
    val styles = LocalAmountTypography.current
    val style: TextStyle = when (size) {
        MoneySize.Small -> styles.small
        MoneySize.Medium -> styles.medium
        MoneySize.Large -> styles.large
    }
    val text = buildString {
        append(formatJodDisplay(milliJod))
        if (showCurrency) append(" JOD")
    }
    // Force LTR for the numeric span so digits don't get re-ordered in Arabic.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            text = text,
            style = style,
            color = color,
            modifier = modifier,
        )
    }
}
