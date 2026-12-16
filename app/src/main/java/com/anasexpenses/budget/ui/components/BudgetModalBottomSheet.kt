package com.anasexpenses.budget.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.anasexpenses.budget.ui.theme.ShapeSheet

/**
 * Standard bottom sheet wrapper. Uses the shape and color tokens from theme,
 * applies IME (keyboard) padding so the sheet content lifts above the soft
 * keyboard, and uses a 50%-opacity scrim.
 *
 * @param onDismissRequest invoked when the user swipes down or taps outside
 * @param sheetState pass [rememberModalBottomSheetState] if the caller needs
 *                   programmatic control; otherwise the default is fine
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier.imePadding(),
        sheetState = sheetState,
        shape = ShapeSheet,
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f),
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        content = content,
    )
}
