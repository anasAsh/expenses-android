package com.anasexpenses.budget.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.anasexpenses.budget.data.local.BudgetDatabase
import com.anasexpenses.budget.data.local.Migration1to2
import com.anasexpenses.budget.data.local.Migration2to3
import com.anasexpenses.budget.data.local.Migration3to4
import com.anasexpenses.budget.data.local.dao.AccountDao
import com.anasexpenses.budget.data.local.dao.AccountIdentifierDao
import com.anasexpenses.budget.data.local.dao.AlertEventDao
import com.anasexpenses.budget.data.local.dao.BankTemplateDao
import com.anasexpenses.budget.data.local.dao.CategoryDao
import com.anasexpenses.budget.data.local.dao.CycleDao
import com.anasexpenses.budget.data.local.dao.RuleDao
import com.anasexpenses.budget.data.local.dao.TransactionDao
import com.anasexpenses.budget.data.preferences.UserPreferencesRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideBudgetDatabase(
        @ApplicationContext context: Context,
        userPreferencesRepository: UserPreferencesRepository,
    ): BudgetDatabase {
        // Read the legacy cycle start day once so the migration can map old months to cycles.
        // Existing installs need this; fresh installs land on the current schema directly.
        val legacyStartDay = runBlocking { userPreferencesRepository.legacyCycleStartDay.first() }
        return Room.databaseBuilder(context, BudgetDatabase::class.java, "budget.db")
            .addMigrations(Migration1to2(legacyStartDay), Migration2to3(), Migration3to4())
            // Fresh installs land at v4 without running migrations; seed a default account.
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val now = System.currentTimeMillis()
                    db.execSQL(
                        "INSERT INTO accounts(name, created_at_epoch_millis) VALUES (?, ?)",
                        arrayOf<Any>("Cash", now),
                    )
                }
            })
            .build()
    }

    @Provides fun provideTransactionDao(db: BudgetDatabase): TransactionDao = db.transactionDao()
    @Provides fun provideCategoryDao(db: BudgetDatabase): CategoryDao = db.categoryDao()
    @Provides fun provideCycleDao(db: BudgetDatabase): CycleDao = db.cycleDao()
    @Provides fun provideRuleDao(db: BudgetDatabase): RuleDao = db.ruleDao()
    @Provides fun provideBankTemplateDao(db: BudgetDatabase): BankTemplateDao = db.bankTemplateDao()
    @Provides fun provideAlertEventDao(db: BudgetDatabase): AlertEventDao = db.alertEventDao()
    @Provides fun provideAccountDao(db: BudgetDatabase): AccountDao = db.accountDao()
    @Provides fun provideAccountIdentifierDao(db: BudgetDatabase): AccountIdentifierDao = db.accountIdentifierDao()
}
