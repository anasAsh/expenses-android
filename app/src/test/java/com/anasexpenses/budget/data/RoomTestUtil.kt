package com.anasexpenses.budget.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.anasexpenses.budget.alerts.BudgetAlertCoordinator
import com.anasexpenses.budget.data.local.BudgetDatabase
import com.anasexpenses.budget.data.local.entity.AccountEntity
import com.anasexpenses.budget.data.local.entity.AccountIdentifierEntity
import com.anasexpenses.budget.data.local.entity.AccountKind
import com.anasexpenses.budget.data.local.entity.BankTemplateEntity
import com.anasexpenses.budget.data.local.entity.CategoryEntity
import com.anasexpenses.budget.data.local.entity.CycleEntity
import com.anasexpenses.budget.data.local.entity.RuleEntity
import com.anasexpenses.budget.data.local.entity.RuleSource
import com.anasexpenses.budget.data.local.entity.TransactionEntity
import com.anasexpenses.budget.data.local.entity.TxSource
import com.anasexpenses.budget.data.local.entity.TxStatus
import com.anasexpenses.budget.data.metrics.AppMetricsRepository
import com.anasexpenses.budget.domain.dedup.DedupHash
import com.anasexpenses.budget.domain.merchant.MerchantNormalizer
import com.anasexpenses.budget.domain.time.epochMillisFrom
import io.mockk.mockk
import java.time.LocalDate
import java.time.ZoneId
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Base class for repository / DAO tests. Spins up an in-memory Room database per test
 * (via Robolectric so the Room builder gets a real Context).
 *
 * Conventions:
 *  - Tests subclass this and call helpers on [db] / use the [Builders] factory.
 *  - The default cycle (`defaultCycle`) covers a one-month range anchored on day 20000 so
 *    every transaction-builder default lands inside it.
 *  - [alertCoordinator] and [metrics] are relaxed mocks — they accept any call and never
 *    throw. Tests that care about alerting/metric counts should mock them explicitly.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = android.app.Application::class)
abstract class BaseRepoTest {

    @get:Rule
    val instantTaskRule = androidx.arch.core.executor.testing.InstantTaskExecutorRule()

    protected lateinit var ctx: Context
    protected lateinit var db: BudgetDatabase
    protected lateinit var alertCoordinator: BudgetAlertCoordinator
    protected lateinit var metrics: AppMetricsRepository

    @Before
    fun setUpDb() {
        ctx = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(ctx, BudgetDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        alertCoordinator = mockk(relaxed = true)
        metrics = mockk(relaxed = true)
    }

    @After
    fun tearDownDb() {
        db.close()
    }
}

/**
 * Fixture builders for entity rows. All defaults are deterministic — no clock reads —
 * so the same test setup yields the same dedup hashes / sorts every run.
 *
 * Use named-arg overrides to vary just the fields a test cares about, e.g.:
 *   Builders.transaction(merchant = "STARBUCKS", cardLast4 = "1234")
 */
object Builders {

    /** Epoch day 20000 = 2024-10-04. Far enough in the past to not collide with `today`. */
    const val DEFAULT_DAY: Long = 20_000L
    /** A non-zero second-of-day so dedup-hash deltas are visible across rows. */
    const val DEFAULT_TIME_SECOND: Int = 12 * 3600 + 30 * 60

    fun cycle(
        id: Long = 0,
        startEpochDay: Long = DEFAULT_DAY - 5,
        endEpochDay: Long = DEFAULT_DAY + 25,
        label: String? = null,
        createdAtEpochMillis: Long = 1_700_000_000_000L,
    ) = CycleEntity(id, startEpochDay, endEpochDay, label, createdAtEpochMillis)

    fun category(
        id: Long = 0,
        cycleId: Long,
        name: String = "Groceries",
        monthlyTargetMilliJod: Long = 100_000L,
        excludedFromSpend: Boolean = false,
        createdAtEpochMillis: Long = 1_700_000_000_000L,
    ) = CategoryEntity(id, cycleId, name, monthlyTargetMilliJod, excludedFromSpend, createdAtEpochMillis)

    fun account(
        id: Long = 0,
        name: String = "Arab Bank Visa",
        kind: String = AccountKind.CARD,
        openingBalanceMilliJod: Long = 0L,
        createdAtEpochMillis: Long = 1_700_000_000_000L,
    ) = AccountEntity(id, name, kind, openingBalanceMilliJod, createdAtEpochMillis)

    fun accountIdentifier(
        id: Long = 0,
        accountId: Long,
        identifier: String,
        createdAtEpochMillis: Long = 1_700_000_000_000L,
    ) = AccountIdentifierEntity(id, accountId, identifier, createdAtEpochMillis)

    fun rule(
        id: Long = 0,
        merchantToken: String = "carrefour",
        categoryId: Long,
        source: String = RuleSource.USER_CORRECTION,
        createdAtEpochMillis: Long = 1_700_000_000_000L,
    ) = RuleEntity(id, merchantToken, categoryId, source, createdAtEpochMillis)

    fun bankTemplate(
        id: Long = 0,
        bankId: String = "arab_bank",
        language: String = "en",
        regexPattern: String,
        version: Int = 1,
    ) = BankTemplateEntity(id, bankId, language, regexPattern, version)

    /**
     * Default: an SMS-sourced transaction at "Carrefour" for 10.000 JOD on [DEFAULT_DAY],
     * card last4 "1234", no account assignment, no category, status auto. The dedup hash is
     * computed correctly so dedup-detection tests work against builder rows out of the box.
     */
    fun transaction(
        id: Long = 0,
        amountMilliJod: Long = 10_000L,
        currency: String = "JOD",
        merchant: String = "Carrefour",
        categoryId: Long? = null,
        dateEpochDay: Long = DEFAULT_DAY,
        timeSecondOfDay: Int = DEFAULT_TIME_SECOND,
        source: String = TxSource.SMS,
        confidence: Float = 0.95f,
        status: String = TxStatus.AUTO,
        isRefund: Boolean = false,
        rawSms: String? = "raw",
        cardLast4: String? = "1234",
        bankTemplateId: Long? = null,
        accountId: Long? = null,
        transferAccountId: Long? = null,
        createdAtEpochMillis: Long = 1_700_000_000_000L,
        updatedAtEpochMillis: Long = 1_700_000_000_000L,
    ): TransactionEntity {
        val normalized = MerchantNormalizer.normalizedMerchant(merchant)
        val token = MerchantNormalizer.merchantToken(merchant)
        val dedupHash = DedupHash.hash(
            cardLast4 = cardLast4,
            amountMilliJod = amountMilliJod,
            instantEpochMillis = epochMillisFrom(dateEpochDay, timeSecondOfDay, ZoneId.systemDefault()),
            merchantToken = token,
        )
        return TransactionEntity(
            id = id,
            amountMilliJod = amountMilliJod,
            currency = currency,
            merchant = merchant,
            normalizedMerchant = normalized,
            normalizedMerchantToken = token,
            categoryId = categoryId,
            dateEpochDay = dateEpochDay,
            timeSecondOfDay = timeSecondOfDay,
            source = source,
            confidence = confidence,
            status = status,
            isRefund = isRefund,
            rawSms = rawSms,
            cardLast4 = cardLast4,
            dedupHash = dedupHash,
            bankTemplateId = bankTemplateId,
            accountId = accountId,
            transferAccountId = transferAccountId,
            createdAtEpochMillis = createdAtEpochMillis,
            updatedAtEpochMillis = updatedAtEpochMillis,
        )
    }

    /** Convenience: returns epoch day for [year]-[month]-[day]. */
    fun epochDay(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).toEpochDay()
}
