package com.anasexpenses.budget.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anasexpenses.budget.data.CategoryRepository
import com.anasexpenses.budget.data.CycleRepository
import com.anasexpenses.budget.data.preferences.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val categoryRepository: CategoryRepository,
    private val cycleRepository: CycleRepository,
    private val prefs: UserPreferencesRepository,
) : ViewModel() {

    /**
     * Returns the first cycle for the user — creating one if none exists. Defaults to a 30-day
     * cycle starting today. Used by both [ensureStarterCategoriesIfNeeded] and the post-onboard
     * finalize step.
     */
    private suspend fun ensureFirstCycleId(): Long {
        cycleRepository.getCurrent()?.let { return it.id }
        val today = LocalDate.now()
        return cycleRepository.createInitialCycle(today, today.plusDays(29L))
    }

    /** Idempotent: inserts starter categories for the user's first cycle if none exist yet. */
    fun ensureStarterCategoriesIfNeeded() {
        viewModelScope.launch {
            val cycleId = ensureFirstCycleId()
            categoryRepository.ensureDefaultCategoriesForCycle(cycleId)
            categoryRepository.ensureMerchantRuleSeedsForCycle(cycleId)
            prefs.setSelectedCycleId(cycleId)
        }
    }

    /** Ensures starter categories and merchant rule seeds, then marks onboarding complete. */
    fun finishOnboarding() {
        viewModelScope.launch {
            val cycleId = ensureFirstCycleId()
            categoryRepository.ensureDefaultCategoriesForCycle(cycleId)
            categoryRepository.ensureMerchantRuleSeedsForCycle(cycleId)
            prefs.setSelectedCycleId(cycleId)
            prefs.setOnboardingComplete(true)
        }
    }

    fun markSmsSkipped() {
        viewModelScope.launch { prefs.setSmsPermissionSkipped(true) }
    }
}
