package com.anasexpenses.budget.data

import com.anasexpenses.budget.alerts.BudgetAlertCoordinator
import com.anasexpenses.budget.data.metrics.AppMetricsRepository
import com.anasexpenses.budget.data.local.dao.AccountDao
import com.anasexpenses.budget.data.local.dao.AccountIdentifierDao
import com.anasexpenses.budget.data.local.dao.BankTemplateDao
import com.anasexpenses.budget.data.local.dao.CategoryDao
import com.anasexpenses.budget.data.local.dao.CycleDao
import com.anasexpenses.budget.data.local.dao.RuleDao
import com.anasexpenses.budget.data.local.dao.TransactionDao
import com.anasexpenses.budget.data.local.entity.AccountIdentifierEntity
import com.anasexpenses.budget.data.local.entity.BankTemplateEntity
import com.anasexpenses.budget.data.local.entity.RuleEntity
import com.anasexpenses.budget.data.local.entity.TransactionEntity
import com.anasexpenses.budget.data.local.entity.RuleSource
import com.anasexpenses.budget.data.local.entity.TxSource
import com.anasexpenses.budget.data.local.entity.TxStatus
import com.anasexpenses.budget.domain.FeatureFlags
import com.anasexpenses.budget.domain.PrdConstants
import com.anasexpenses.budget.domain.dedup.DedupHash
import com.anasexpenses.budget.domain.dedup.DedupMatcher
import com.anasexpenses.budget.domain.manual.ManualLineParser
import com.anasexpenses.budget.domain.merchant.MerchantNormalizer
import com.anasexpenses.budget.domain.money.CurrencyToJodConverter
import com.anasexpenses.budget.domain.money.JodMoney
import com.anasexpenses.budget.domain.time.epochMillisFrom
import com.anasexpenses.budget.sms.parser.ParseOutcome
import com.anasexpenses.budget.sms.parser.ParsedBankSms
import com.anasexpenses.budget.sms.parser.RegexBankSmsParser
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/**
 * One SMS to ingest. [receivedAtMillis] dates messages whose body carries no timestamp of its
 * own (Click payments); null falls back to the moment of ingestion.
 */
data class IncomingSms(val body: String, val receivedAtMillis: Long? = null)

@Singleton
class TransactionRepository @Inject constructor(
    private val transactionDao: TransactionDao,
    private val cycleDao: CycleDao,
    private val categoryDao: CategoryDao,
    private val ruleDao: RuleDao,
    private val bankTemplateDao: BankTemplateDao,
    private val accountDao: AccountDao,
    private val accountIdentifierDao: AccountIdentifierDao,
    private val alertCoordinator: BudgetAlertCoordinator,
    private val appMetricsRepository: AppMetricsRepository,
) {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    /** Mirrors [FeatureFlags.ACCOUNTS_ENABLED]; a property so tests can exercise both modes. */
    internal var accountsEnabled: Boolean = FeatureFlags.ACCOUNTS_ENABLED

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

    suspend fun ingestSmsBodies(rawBodies: List<String>) = ingestSms(rawBodies.map { IncomingSms(it) })

    suspend fun ingestSms(messages: List<IncomingSms>) {
        val template = bankTemplateDao.getByBankAndLanguage(BudgetSeed.BANK_ID_ARAB, "en")
        for (message in messages) {
            ingestArabBankSms(normalizeBankSmsBody(message.body), template, message.receivedAtMillis)
        }
    }

    private fun normalizeBankSmsBody(raw: String): String {
        var s = raw.trim().replace('\r', '\n')
        s = s.replace(Regex("[\\u200e\\u200f\\u200c\\u200d\\ufeff]"), "")
        return s
            .replace(' ', ' ')
            .replace(' ', ' ')
    }

    private fun parseArabBankSms(
        rawSms: String,
        template: BankTemplateEntity?,
        receivedAtMillis: Long? = null,
    ): ParseOutcome {
        val receivedAt = receivedAtMillis?.let { Instant.ofEpochMilli(it).atZone(zone) }
        val fallbackDateEpochDay = receivedAt?.toLocalDate()?.toEpochDay()
        val fallbackTimeSecondOfDay = receivedAt?.toLocalTime()?.toSecondOfDay()
        if (rawSms.contains("حركة سحب")) {
            when (val withdrawal = RegexBankSmsParser.parseArabAccountWithdrawal(rawSms)) {
                is ParseOutcome.Success -> return withdrawal
                else -> {}
            }
        }
        if (rawSms.contains("كليك")) {
            when (
                val click = RegexBankSmsParser.parseArabClickCredit(
                    rawSms,
                    fallbackDateEpochDay,
                    fallbackTimeSecondOfDay,
                )
            ) {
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
        return RegexBankSmsParser.parseArabClickCredit(rawSms, fallbackDateEpochDay, fallbackTimeSecondOfDay)
    }

    private suspend fun ingestArabBankSms(
        rawSms: String,
        template: BankTemplateEntity?,
        receivedAtMillis: Long?,
    ) {
        if (rawSms.isEmpty()) return
        when (val outcome = parseArabBankSms(rawSms, template, receivedAtMillis)) {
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
        val parsedCurrency = fields.currency.uppercase(Locale.ROOT)
        val amountMilliJod = CurrencyToJodConverter.toMilliJod(fields.amountMilliJod, parsedCurrency) ?: return

        // Resolve the source account: first by the parsed identifier (card last4 or
        // account-mask last4 — both stored undifferentiated in card_last4); if that misses,
        // fall back to the most recent non-dismissed transaction with the same merchant token
        // that already has an account. This catches replacement cards, alternate SMS shapes,
        // and any case where the user has consistently bucketed a merchant.
        val accountId: Long? = if (!accountsEnabled) null else
            accountIdentifierDao.getByIdentifier(fields.cardLast4)?.accountId
                ?: transactionDao.getLatestAccountIdForMerchantToken(token)

        // Transfer routing: withdrawal SMS go from the source account to the user's cash account.
        // With accounts disabled there is no cash account to route to, so a withdrawal is
        // ingested as ordinary spend the user can categorise or dismiss.
        val isTransfer = accountsEnabled && fields.isTransfer
        val transferDestinationId: Long? = if (isTransfer) resolveDefaultCashAccountId() else null

        // Skip rule lookup / category resolution for transfers — they never count toward category
        // totals. For regular spend, fall through to the existing logic.
        val rule = if (isTransfer) null else ruleDao.getByMerchantToken(token)
        val merchantIsAmbiguous = !isTransfer &&
            transactionDao.distinctCategoryNamesForToken(token) > 1
        val categoryId: Long? = if (isTransfer) null else run {
            if (merchantIsAmbiguous) return@run null
            val ruleCategoryId = rule?.categoryId ?: return@run null
            val ruleCategory = categoryDao.getById(ruleCategoryId)
            val txnCycle = cycleDao.getByEpochDay(fields.dateEpochDay)
            if (ruleCategory == null || txnCycle == null) return@run null
            if (ruleCategory.cycleId == txnCycle.id) ruleCategory.id
            else categoryDao.getByCycleAndName(txnCycle.id, ruleCategory.name)?.id
        }

        val status =
            when {
                parsedCurrency != "JOD" -> TxStatus.NEEDS_REVIEW
                accountsEnabled && accountId == null -> TxStatus.NEEDS_REVIEW
                isTransfer -> TxStatus.AUTO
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
                accountId = accountId,
                transferAccountId = transferDestinationId,
                createdAtEpochMillis = now,
                updatedAtEpochMillis = now,
            ),
        )
        appMetricsRepository.recordSmsTransactionInserted()
        refreshAlertsForDate(fields.dateEpochDay)
    }

    /**
     * Idempotent data repairs run once per app start.
     *
     * - Recomputes merchant tokens stored as [MerchantNormalizer.UNKNOWN_TOKEN] (Arabic names
     *   used to collapse into it) and drops any rule keyed on that catch-all token.
     * - Accounts on: rows without an account are held for review. Accounts off: rows that were
     *   held only for an account reason are released again.
     */
    suspend fun runStartupMaintenance() {
        repairUnknownMerchantTokens()
        if (accountsEnabled) {
            transactionDao.markNullAccountAsNeedsReview(System.currentTimeMillis())
        } else {
            releaseAccountOnlyNeedsReview()
        }
    }

    private suspend fun repairUnknownMerchantTokens() {
        val now = System.currentTimeMillis()
        for (t in transactionDao.getAllByMerchantToken(MerchantNormalizer.UNKNOWN_TOKEN)) {
            val token = MerchantNormalizer.merchantToken(t.merchant)
            if (token != t.normalizedMerchantToken) {
                transactionDao.update(t.copy(normalizedMerchantToken = token, updatedAtEpochMillis = now))
            }
        }
        ruleDao.deleteByMerchantToken(MerchantNormalizer.UNKNOWN_TOKEN)
    }

    /**
     * Re-applies the ingest status rules, minus the account check, to rows in review. Covers
     * rows held for a missing account and rows whose account was back-applied later without
     * their status being revisited.
     */
    private suspend fun releaseAccountOnlyNeedsReview() {
        val now = System.currentTimeMillis()
        for (t in transactionDao.getNeedsReview()) {
            val released = when {
                t.source == TxSource.MANUAL -> TxStatus.MANUAL
                t.transferAccountId != null -> TxStatus.AUTO
                isForeignCurrencySms(t.rawSms) -> continue
                t.categoryId != null -> TxStatus.AUTO
                transactionDao.distinctCategoryNamesForToken(t.normalizedMerchantToken) > 1 -> continue
                t.confidence >= PrdConstants.CONFIDENCE_AUTO_MIN -> TxStatus.AUTO
                else -> continue
            }
            transactionDao.update(t.copy(status = released, updatedAtEpochMillis = now))
        }
    }

    /** True when [rawSms] is missing, unparseable, or in a currency other than JOD. */
    private fun isForeignCurrencySms(rawSms: String?): Boolean {
        val outcome = rawSms?.let { parseArabBankSms(it, template = null) } as? ParseOutcome.Success
        return outcome?.fields?.currency?.uppercase(Locale.ROOT) != "JOD"
    }

    private suspend fun resolveDefaultCashAccountId(): Long? = accountDao.firstId()

    /** One-line format: `merchant amount` (see [ManualLineParser]). */
    suspend fun insertManualLine(
        rawLine: String,
        chosenCategoryId: Long?,
        cycleId: Long,
        chosenAccountId: Long? = null,
    ): Boolean {
        val parsed = ManualLineParser.parse(rawLine) ?: return false
        return insertManualEntry(parsed.first, parsed.second, chosenCategoryId, cycleId, chosenAccountId)
    }

    /**
     * Structured manual entry. The transaction lands on today's date, clamped to the [cycleId]'s
     * start/end so it always appears in the user's chosen cycle view. When [chosenAccountId] is
     * null we fall back to the user's default cash account.
     */
    suspend fun insertManualEntry(
        merchantLabel: String,
        amountMilliJod: Long,
        chosenCategoryId: Long?,
        cycleId: Long,
        chosenAccountId: Long? = null,
    ): Boolean {
        val label = merchantLabel.trim()
        if (label.isEmpty() || amountMilliJod !in 1L..JodMoney.MAX_ENTRY_MILLI_JOD) return false
        val cycle = cycleDao.getById(cycleId) ?: return false
        val norm = MerchantNormalizer.normalizedMerchant(label)
        val token = MerchantNormalizer.merchantToken(label)
        val categoryId = chosenCategoryId?.takeIf { it > 0L }
        val accountId = if (!accountsEnabled) null else
            chosenAccountId?.takeIf { it > 0L } ?: resolveDefaultCashAccountId()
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
                accountId = accountId,
                transferAccountId = null,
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
        // The catch-all token stands for "no usable name"; a rule or back-apply keyed on it would
        // sweep up unrelated merchants.
        val tokenIsSpecific = token != MerchantNormalizer.UNKNOWN_TOKEN
        if (createRule && tokenIsSpecific) {
            ruleDao.insertReplace(
                RuleEntity(
                    merchantToken = token,
                    categoryId = categoryId,
                    source = RuleSource.USER_CORRECTION,
                    createdAtEpochMillis = now,
                ),
            )
        }
        if (backApplyUncategorizedSameCycle && tokenIsSpecific) {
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

    /**
     * Assigns [accountId] to [transactionId]. When [createIdentifierMapping] is true and the
     * row carries a 4-digit `card_last4`, the mapping is persisted so future SMS with the same
     * identifier auto-resolve. When [backApplyUnassignedSameCycle] is true, every other row in
     * the same cycle with that identifier and `account_id IS NULL` is updated too.
     *
     * Returns the number of additional rows touched by the back-apply pass (0 when the flag is
     * false or there are no other matches).
     */
    suspend fun assignAccountAndOptionalIdentifierMapping(
        transactionId: Long,
        accountId: Long,
        createIdentifierMapping: Boolean,
        backApplyUnassignedSameCycle: Boolean,
    ): Int {
        val t = transactionDao.getById(transactionId) ?: return 0
        val now = System.currentTimeMillis()
        transactionDao.update(t.copy(accountId = accountId, updatedAtEpochMillis = now))

        val identifier = t.cardLast4
        if (createIdentifierMapping && !identifier.isNullOrEmpty()) {
            accountIdentifierDao.insertReplace(
                AccountIdentifierEntity(
                    accountId = accountId,
                    identifier = identifier,
                    createdAtEpochMillis = now,
                ),
            )
        }

        var touched = 0
        if (backApplyUnassignedSameCycle && !identifier.isNullOrEmpty()) {
            val cycle = cycleDao.getByEpochDay(t.dateEpochDay)
            if (cycle != null) {
                touched = transactionDao.backApplyAccountForIdentifier(
                    identifier = identifier,
                    accountId = accountId,
                    startDay = cycle.startEpochDay,
                    endDay = cycle.endEpochDay,
                    now = now,
                )
            }
        }
        return touched
    }

    /** Count of `category_id IS NULL` rows in [transactionId]'s cycle that share its merchant token. */
    suspend fun countCategoryBackApplyCandidatesForTransaction(transactionId: Long): Int {
        val t = transactionDao.getById(transactionId) ?: return 0
        val cycle = cycleDao.getByEpochDay(t.dateEpochDay) ?: return 0
        val raw = transactionDao.countBackApplyCategoryCandidatesForToken(
            token = t.normalizedMerchantToken,
            startDay = cycle.startEpochDay,
            endDay = cycle.endEpochDay,
        )
        return (raw - 1).coerceAtLeast(0)
    }

    /** Count of `account_id IS NULL` rows in [transactionId]'s cycle that share its [cardLast4]. */
    suspend fun countBackApplyCandidatesForTransaction(transactionId: Long): Int {
        val t = transactionDao.getById(transactionId) ?: return 0
        val identifier = t.cardLast4 ?: return 0
        if (identifier.isEmpty()) return 0
        val cycle = cycleDao.getByEpochDay(t.dateEpochDay) ?: return 0
        // Exclude the row being assigned (it's the one the user is acting on).
        val raw = transactionDao.countBackApplyCandidatesForIdentifier(
            identifier = identifier,
            startDay = cycle.startEpochDay,
            endDay = cycle.endEpochDay,
        )
        return (raw - 1).coerceAtLeast(0)
    }

    suspend fun getTransaction(id: Long): TransactionEntity? = transactionDao.getById(id)

    private suspend fun refreshAlertsForDate(epochDay: Long) {
        val cycle = cycleDao.getByEpochDay(epochDay) ?: return
        alertCoordinator.refreshAlerts(cycle.id)
    }
}
