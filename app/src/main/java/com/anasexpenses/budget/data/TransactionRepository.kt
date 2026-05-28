package com.anasexpenses.budget.data

import com.anasexpenses.budget.alerts.BudgetAlertCoordinator
import com.anasexpenses.budget.data.metrics.AppMetricsRepository
import com.anasexpenses.budget.data.local.dao.BankTemplateDao
import com.anasexpenses.budget.data.local.dao.CategoryDao
import com.anasexpenses.budget.data.local.dao.CycleDao
import com.anasexpenses.budget.data.local.dao.RuleDao
import com.anasexpenses.budget.data.local.dao.TransactionDao
import com.anasexpenses.budget.data.local.entity.BankTemplateEntity
import com.anasexpenses.budget.data.local.entity.RuleEntity
import com.anasexpenses.budget.data.local.entity.TransactionEntity
import com.anasexpenses.budget.data.local.entity.RuleSource
import com.anasexpenses.budget.data.local.entity.TxSource
import com.anasexpenses.budget.data.local.entity.TxStatus
import com.anasexpenses.budget.domain.PrdConstants
import com.anasexpenses.budget.domain.dedup.DedupHash
import com.anasexpenses.budget.domain.dedup.DedupMatcher
import com.anasexpenses.budget.domain.manual.ManualLineParser
import com.anasexpenses.budget.domain.merchant.MerchantNormalizer
import com.anasexpenses.budget.domain.money.CurrencyToJodConverter
import com.anasexpenses.budget.domain.time.epochMillisFrom
import com.anasexpenses.budget.sms.parser.ParseOutcome
import com.anasexpenses.budget.sms.parser.ParsedBankSms
import com.anasexpenses.budget.sms.parser.RegexBankSmsParser
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class TransactionRepository @Inject constructor(
    private val transactionDao: TransactionDao,
    private val cycleDao: CycleDao,
    private val categoryDao: CategoryDao,
    private val ruleDao: RuleDao,
    private val bankTemplateDao: BankTemplateDao,
    private val alertCoordinator: BudgetAlertCoordinator,
    private val appMetricsRepository: AppMetricsRepository,
) {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    /** Observe non-dismissed transactions falling within [cycleId]'s start/end day range. */
    fun observeTransactionsInCycle(cycleId: Long): Flow<List<TransactionEntity>> =
        kotlinx.coroutines.flow.flow {
            val c = cycleDao.getById(cycleId)
            if (c == null) {
                emit(emptyList())
                return@flow
            }
            transactionDao.observeBetweenDays(c.startEpochDay, c.endEpochDay).collect { emit(it) }
        }

    fun observeNeedsReviewCount(): Flow<Int> = transactionDao.observeNeedsReviewCount()

    /** Needs-review count restricted to the day range of [cycleId]. */
    fun observeNeedsReviewCountInCycle(cycleId: Long): Flow<Int> =
        kotlinx.coroutines.flow.flow {
            val c = cycleDao.getById(cycleId)
            if (c == null) {
                emit(0)
                return@flow
            }
            transactionDao.observeNeedsReviewCountBetweenDays(c.startEpochDay, c.endEpochDay)
                .collect { emit(it) }
        }

    suspend fun ingestSmsBodies(rawBodies: List<String>) {
        val template = bankTemplateDao.getByBankAndLanguage(BudgetSeed.BANK_ID_ARAB, "en")
        for (body in rawBodies) {
            ingestArabBankSms(normalizeBankSmsBody(body), template)
        }
    }

    private fun normalizeBankSmsBody(raw: String): String {
        var s = raw.trim().replace('\r', '\n')
        s = s.replace(Regex("[\\u200e\\u200f\\u200c\\u200d\\ufeff]"), "")
        return s
            .replace(' ', ' ')
            .replace(' ', ' ')
    }

    private fun parseArabBankSms(rawSms: String, template: BankTemplateEntity?): ParseOutcome {
        if (rawSms.contains("كليك")) {
            when (val click = RegexBankSmsParser.parseArabClickCredit(rawSms)) {
                is ParseOutcome.Success -> return click
                else -> {}
            }
        }
        if (template != null) {
            when (val o = RegexBankSmsParser.parse(template.regexPattern, rawSms)) {
                is ParseOutcome.Success -> return o
                else -> {}
            }
        }
        when (val o = RegexBankSmsParser.parse(BudgetSeed.ARAB_BANK_TRX_EN_REGEX, rawSms)) {
            is ParseOutcome.Success -> return o
            else -> {}
        }
        return RegexBankSmsParser.parseArabClickCredit(rawSms)
    }

    private suspend fun ingestArabBankSms(rawSms: String, template: BankTemplateEntity?) {
        if (rawSms.isEmpty()) return
        when (val outcome = parseArabBankSms(rawSms, template)) {
            ParseOutcome.NoMatch -> return
            is ParseOutcome.Failure -> return
            is ParseOutcome.Success -> {
                insertIfNotDuplicate(rawSms, template?.id, outcome.fields, outcome.confidence)
            }
        }
    }

    private suspend fun insertIfNotDuplicate(
        rawSms: String,
        bankTemplateId: Long?,
        fields: ParsedBankSms,
        confidence: Float,
    ) {
        val normalizedMerchant = MerchantNormalizer.normalizedMerchant(fields.merchantRaw)
        val token = MerchantNormalizer.merchantToken(fields.merchantRaw)
        val rule = ruleDao.getByMerchantToken(token)
        // If this merchant has been categorized under more than one category name across cycle
        // history, treat it as ambiguous: skip auto-cat and force user review.
        val merchantIsAmbiguous = transactionDao.distinctCategoryNamesForToken(token) > 1
        // Rules persist a categoryId across cycles, but each cycle has its own category rows. Map
        // the rule's category to the same-named category in the cycle that contains this txn.
        val categoryId: Long? = run {
            if (merchantIsAmbiguous) return@run null
            val ruleCategoryId = rule?.categoryId ?: return@run null
            val ruleCategory = categoryDao.getById(ruleCategoryId)
            val txnCycle = cycleDao.getByEpochDay(fields.dateEpochDay)
            if (ruleCategory == null || txnCycle == null) return@run null
            if (ruleCategory.cycleId == txnCycle.id) ruleCategory.id
            else categoryDao.getByCycleAndName(txnCycle.id, ruleCategory.name)?.id
        }
        val parsedCurrency = fields.currency.uppercase(Locale.ROOT)
        val amountMilliJod = CurrencyToJodConverter.toMilliJod(fields.amountMilliJod, parsedCurrency) ?: return
        val status =
            when {
                parsedCurrency != "JOD" -> TxStatus.NEEDS_REVIEW
                merchantIsAmbiguous -> TxStatus.NEEDS_REVIEW
                categoryId != null -> TxStatus.AUTO
                confidence >= PrdConstants.CONFIDENCE_AUTO_MIN -> TxStatus.AUTO
                else -> TxStatus.NEEDS_REVIEW
            }
        val instantMillis = epochMillisFrom(fields.dateEpochDay, fields.timeSecondOfDay, zone)

        val candidates = transactionDao.findSameDayAndAmount(amountMilliJod, fields.dateEpochDay)
        val duplicate = candidates.any { existing ->
            DedupMatcher.isDuplicate(
                cardLast4 = fields.cardLast4,
                normalizedMerchant = normalizedMerchant,
                instantMillis = instantMillis,
                existing = existing,
                zone = zone,
            )
        }
        if (duplicate) return

        val dedupHash = DedupHash.hash(
            cardLast4 = fields.cardLast4,
            amountMilliJod = amountMilliJod,
            instantEpochMillis = instantMillis,
            merchantToken = token,
        )

        val now = System.currentTimeMillis()
        transactionDao.insert(
            TransactionEntity(
                amountMilliJod = amountMilliJod,
                currency = "JOD",
                merchant = fields.merchantRaw,
                normalizedMerchant = normalizedMerchant,
                normalizedMerchantToken = token,
                categoryId = categoryId,
                dateEpochDay = fields.dateEpochDay,
                timeSecondOfDay = fields.timeSecondOfDay,
                source = TxSource.SMS,
                confidence = confidence,
                status = status,
                isRefund = false,
                rawSms = rawSms,
                cardLast4 = fields.cardLast4,
                dedupHash = dedupHash,
                bankTemplateId = bankTemplateId,
                createdAtEpochMillis = now,
                updatedAtEpochMillis = now,
            ),
        )
        appMetricsRepository.recordSmsTransactionInserted()
        refreshAlertsForDate(fields.dateEpochDay)
    }

    /** One-line format: `merchant amount` (see [ManualLineParser]). */
    suspend fun insertManualLine(
        rawLine: String,
        chosenCategoryId: Long?,
        cycleId: Long,
    ): Boolean {
        val parsed = ManualLineParser.parse(rawLine) ?: return false
        return insertManualEntry(parsed.first, parsed.second, chosenCategoryId, cycleId)
    }

    /**
     * Structured manual entry. The transaction lands on today's date, clamped to the [cycleId]'s
     * start/end so it always appears in the user's chosen cycle view.
     */
    suspend fun insertManualEntry(
        merchantLabel: String,
        amountMilliJod: Long,
        chosenCategoryId: Long?,
        cycleId: Long,
    ): Boolean {
        val label = merchantLabel.trim()
        if (label.isEmpty() || amountMilliJod <= 0L) return false
        val cycle = cycleDao.getById(cycleId) ?: return false
        val norm = MerchantNormalizer.normalizedMerchant(label)
        val token = MerchantNormalizer.merchantToken(label)
        val categoryId = chosenCategoryId?.takeIf { it > 0L }
        val todayEpoch = LocalDate.now(zone).toEpochDay()
        val dateEpochDay = todayEpoch.coerceIn(cycle.startEpochDay, cycle.endEpochDay)
        val now = System.currentTimeMillis()
        val dedupHash = DedupHash.hash(null, amountMilliJod, epochMillisFrom(dateEpochDay, 0, zone), token)
        transactionDao.insert(
            TransactionEntity(
                amountMilliJod = amountMilliJod,
                currency = "JOD",
                merchant = label,
                normalizedMerchant = norm,
                normalizedMerchantToken = token,
                categoryId = categoryId,
                dateEpochDay = dateEpochDay,
                timeSecondOfDay = java.time.LocalTime.now(zone).toSecondOfDay(),
                source = TxSource.MANUAL,
                confidence = 1f,
                status = TxStatus.MANUAL,
                isRefund = false,
                rawSms = null,
                cardLast4 = null,
                dedupHash = dedupHash,
                bankTemplateId = null,
                createdAtEpochMillis = now,
                updatedAtEpochMillis = now,
            ),
        )
        appMetricsRepository.recordManualTransactionInserted()
        alertCoordinator.refreshAlerts(cycleId)
        return true
    }

    suspend fun updateTransaction(entity: TransactionEntity) {
        transactionDao.update(entity.copy(updatedAtEpochMillis = System.currentTimeMillis()))
        refreshAlertsForDate(entity.dateEpochDay)
    }

    suspend fun deleteTransaction(id: Long): Boolean {
        val t = transactionDao.getById(id) ?: return false
        if (transactionDao.deleteById(id) < 1) return false
        refreshAlertsForDate(t.dateEpochDay)
        return true
    }

    suspend fun assignCategoryAndOptionalRule(
        transactionId: Long,
        categoryId: Long,
        createRule: Boolean,
        backApplyUncategorizedSameCycle: Boolean,
    ) {
        val t = transactionDao.getById(transactionId) ?: return
        val token = t.normalizedMerchantToken
        val now = System.currentTimeMillis()
        transactionDao.update(
            t.copy(
                categoryId = categoryId,
                updatedAtEpochMillis = now,
            ),
        )
        if (createRule) {
            ruleDao.insertReplace(
                RuleEntity(
                    merchantToken = token,
                    categoryId = categoryId,
                    source = RuleSource.USER_CORRECTION,
                    createdAtEpochMillis = now,
                ),
            )
        }
        if (backApplyUncategorizedSameCycle) {
            val cycle = cycleDao.getByEpochDay(t.dateEpochDay)
            if (cycle != null) {
                transactionDao.backApplyCategoryForToken(
                    token = token,
                    catId = categoryId,
                    startDay = cycle.startEpochDay,
                    endDay = cycle.endEpochDay,
                    now = now,
                )
            }
        }
        refreshAlertsForDate(t.dateEpochDay)
    }

    suspend fun getTransaction(id: Long): TransactionEntity? = transactionDao.getById(id)

    private suspend fun refreshAlertsForDate(epochDay: Long) {
        val cycle = cycleDao.getByEpochDay(epochDay) ?: return
        alertCoordinator.refreshAlerts(cycle.id)
    }
}
