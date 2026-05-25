package com.anasexpenses.budget.di

import com.anasexpenses.budget.alarm.BudgetAlarmScheduler
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AlarmReceiverEntryPoint {
    fun budgetAlarmScheduler(): BudgetAlarmScheduler
}
