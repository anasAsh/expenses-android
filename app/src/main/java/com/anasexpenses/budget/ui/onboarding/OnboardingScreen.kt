package com.anasexpenses.budget.ui.onboarding

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.anasexpenses.budget.R
import com.anasexpenses.budget.ui.components.BudgetButton
import com.anasexpenses.budget.ui.components.BudgetOutlinedButton
import com.anasexpenses.budget.ui.theme.LocalSpacing

@Composable
fun OnboardingScreen(
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val smsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        // Whether granted or not, the user has made a decision — finish onboarding.
        viewModel.finishOnboarding()
    }

    LaunchedEffect(Unit) {
        viewModel.ensureStarterCategoriesIfNeeded()
    }

    val s = LocalSpacing.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = s.xl)
            .padding(top = s.xxxl, bottom = s.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(s.lg),
    ) {
        // Brand mark.
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.AccountBalanceWallet,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(48.dp),
            )
        }

        Spacer(modifier = Modifier.padding(top = s.sm))

        // Two-line headline.
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(s.xs),
        ) {
            Text(
                text = stringResource(R.string.onboarding_headline_line1),
                style = MaterialTheme.typography.displaySmall,
            )
            Text(
                text = stringResource(R.string.onboarding_headline_line2),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        // Pitch paragraph.
        Text(
            text = stringResource(R.string.onboarding_pitch),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Reassurance bullets.
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(s.sm),
        ) {
            ReassuranceBullet(text = stringResource(R.string.onboarding_bullet_local))
            ReassuranceBullet(text = stringResource(R.string.onboarding_bullet_offline))
            ReassuranceBullet(text = stringResource(R.string.onboarding_bullet_no_account))
        }

        Spacer(modifier = Modifier.padding(top = s.lg))

        // Buttons.
        BudgetButton(
            label = stringResource(R.string.sms_permission_grant),
            onClick = {
                smsLauncher.launch(
                    arrayOf(
                        Manifest.permission.RECEIVE_SMS,
                        Manifest.permission.READ_SMS,
                    ),
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
        BudgetOutlinedButton(
            label = stringResource(R.string.onboarding_continue_without_sms),
            onClick = {
                viewModel.markSmsSkipped()
                viewModel.finishOnboarding()
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ReassuranceBullet(text: String) {
    val s = LocalSpacing.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(s.sm),
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Start,
        )
    }
}
