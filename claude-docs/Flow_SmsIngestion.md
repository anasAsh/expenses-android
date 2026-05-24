# Flow: SMS Ingestion (live `SMS_RECEIVED`)

> Generated: 2026-05-21
> Flow Type: Event (Android `BroadcastReceiver`)

## Table of Contents

1. [Overview](#overview)
2. [Flow Diagram](#flow-diagram)
3. [Step-by-Step Flow](#step-by-step-flow)
4. [Data Transformations](#data-transformations)
5. [External Service Interactions](#external-service-interactions)
6. [Error Handling](#error-handling)
7. [Performance Considerations](#performance-considerations)
8. [Next Steps: Related Flows](#next-steps-related-flows)

---

## Overview

**Purpose**: Convert an incoming bank SMS into a categorized, deduplicated `TransactionEntity` row in Room and refresh budget alerts for the affected month.

**Trigger**: Android Telephony broadcasts `android.provider.Telephony.SMS_RECEIVED` to every registered receiver.

**Entry Point**: [SmsTransactionReceiver.kt](../app/src/main/java/com/anasexpenses/budget/sms/SmsTransactionReceiver.kt) (Line 24)

**End State**: Either
- A new `TransactionEntity` exists in the `transactions` table with `currency = "JOD"` and an idempotent `dedupHash`, **and** `BudgetAlertCoordinator.refreshAlerts(month)` has been invoked for the affected `YearMonth`; or
- The SMS was silently dropped (no match, parse failure, unknown currency, or detected as a duplicate).

> Note: `ArabBankSmsFilter` is **not** used on the live `SMS_RECEIVED` path — it's only an inbox-backfill heuristic. Live SMS go through the parser chain unfiltered.

## Flow Diagram

```mermaid
sequenceDiagram
    participant Telephony as Android Telephony
    participant Receiver as SmsTransactionReceiver
    participant Repo as TransactionRepository
    participant Parser as RegexBankSmsParser
    participant Money as CurrencyToJodConverter
    participant Dedup as DedupMatcher
    participant DAO as TransactionDao
    participant Coord as BudgetAlertCoordinator

    Telephony->>Receiver: onReceive(SMS_RECEIVED)
    Receiver->>Receiver: SmsIntentReader.bodiesFrom(intent)
    Receiver->>Repo: ingestSmsBodies(bodies) [IO dispatcher]
    loop per body
        Repo->>Repo: normalizeBankSmsBody (strip BiDi marks, NBSP)
        Repo->>Parser: parseArabClickCredit (if "كليك")
        Parser-->>Repo: ParseOutcome
        alt no match yet
            Repo->>Parser: parse(template.regex, sms)
            Parser-->>Repo: ParseOutcome
        end
        alt still no match
            Repo->>Parser: parse(BudgetSeed.ARAB_BANK_TRX_EN_REGEX, sms)
            Parser-->>Repo: ParseOutcome
        end
        alt Success
            Repo->>Money: toMilliJod(amount, parsedCurrency)
            Money-->>Repo: Long? (null if unknown currency)
            Repo->>DAO: findSameDayAndAmount(amount, day)
            DAO-->>Repo: candidates
            Repo->>Dedup: isDuplicate(card, merchant, instant, existing) per candidate
            Dedup-->>Repo: Boolean
            opt not duplicate
                Repo->>DAO: insert(TransactionEntity)
                DAO-->>Repo: rowId
                Repo->>Coord: refreshAlerts(labeledYearMonth)
            end
        end
    end
    Receiver->>Receiver: pendingResult.finish()
```

## Step-by-Step Flow

### Step 1: BroadcastReceiver entry

**File**: [SmsTransactionReceiver.kt](../app/src/main/java/com/anasexpenses/budget/sms/SmsTransactionReceiver.kt) (Lines 23–45)

**Input**: Android `Intent` with action `android.provider.Telephony.SMS_RECEIVED` and `pdus` extras.

**Processing**:
- Line 25 gates on the action; non-matching intents are ignored.
- Lines 27–30 obtain the Hilt `EntryPoint` (`SmsReceiverEntryPoint`) via `EntryPointAccessors.fromApplication(...)`. Hilt cannot field-inject `BroadcastReceiver`, so the entry point pattern is mandatory — it provides `TransactionRepository`, `@ApplicationScope CoroutineScope`, and `@IoDispatcher`.
- Line 32: `goAsync()` extends the receiver's lifecycle past `onReceive` so the IO coroutine can complete.
- Line 34: `SmsIntentReader.bodiesFrom(intent)` reassembles multi-part SMS PDUs into a `List<String>` of full bodies.

**Output**: `bodies: List<String>` passed to `repository.ingestSmsBodies(bodies)` on the IO dispatcher.

**Code Reference**:
```kotlin
// SmsTransactionReceiver.kt:23–45
class SmsTransactionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val entry = EntryPointAccessors.fromApplication(context.applicationContext, SmsReceiverEntryPoint::class.java)
        val pendingResult = goAsync()
        val bodies = SmsIntentReader.bodiesFrom(intent)
        entry.applicationScope().launch(entry.ioDispatcher()) {
            try { entry.transactionRepository().ingestSmsBodies(bodies) }
            catch (e: Exception) { BudgetLog.v { "sms ingest failed: ${e.javaClass.simpleName}" } }
            finally { pendingResult.finish() }
        }
    }
}
```

---

### Step 2: Body normalization

**File**: [TransactionRepository.kt](../app/src/main/java/com/anasexpenses/budget/data/TransactionRepository.kt) (Lines 55–68)

**Input**: Raw SMS body (`String`).

**Processing**:
- Line 56 fetches the active `BankTemplateEntity` (bank = Arab, language = "en") via `BankTemplateDao.getByBankAndLanguage()`. Templates are user-editable rows in Room.
- Line 58 calls `ingestArabBankSms(normalizeBankSmsBody(body), template)` per body.
- `normalizeBankSmsBody` (Lines 62–68) trims, replaces `\r` → `\n`, strips invisible BiDi/zero-width characters (`‎`, `‏`, `‌`, `‍`, `﻿`), and replaces non-breaking spaces (` `, ` `) with regular spaces. This is critical for Arabic SMS where the carrier sometimes injects BiDi marks that break regex matches.

**Output**: Normalized SMS string ready for regex matching.

---

### Step 3: Regex parser chain

**File**: [TransactionRepository.kt](../app/src/main/java/com/anasexpenses/budget/data/TransactionRepository.kt) (Lines 74–92) and [RegexBankSmsParser.kt](../app/src/main/java/com/anasexpenses/budget/sms/parser/RegexBankSmsParser.kt) (Lines 54–88)

**Input**: Normalized SMS string + optional `BankTemplateEntity`.

**Processing** — `parseArabBankSms` tries patterns in this order:

1. **Arabic Click first** (Lines 75–80): if the body contains `كليك`, try `RegexBankSmsParser.parseArabClickCredit()`. Confidence = `0.82f` (below the 0.85 auto-confirm threshold, so these land as `NEEDS_REVIEW` unless a merchant rule matches).
2. **DB template regex** (Lines 81–86): if a `BankTemplateEntity` exists, run its user-editable regex via `RegexBankSmsParser.parse(template.regexPattern, sms)`. Confidence = `0.95f`.
3. **Shipped fallback** (Lines 87–90): try `BudgetSeed.ARAB_BANK_TRX_EN_REGEX` (the default English card-charge pattern). Confidence = `0.95f`.
4. **Click again** (Line 91): final attempt at Arabic Click in case the body had no `كليك` literal but matched another Click variant.

The parser extracts: card-last-4, merchant raw text, currency code, amount (parsed via `JodMoney.parseToMilliJod`), date (`LocalDate`), and time (`LocalTime`).

**Output**: `ParseOutcome.Success(ParsedBankSms, confidence)` | `ParseOutcome.NoMatch` | `ParseOutcome.Failure(message)`.

**Code Reference**:
```kotlin
// TransactionRepository.kt:74–92
private fun parseArabBankSms(rawSms: String, template: BankTemplateEntity?): ParseOutcome {
    if (rawSms.contains("كليك")) {
        when (val click = RegexBankSmsParser.parseArabClickCredit(rawSms)) {
            is ParseOutcome.Success -> return click
            else -> {}
        }
    }
    if (template != null) { /* try template.regexPattern */ }
    /* try BudgetSeed.ARAB_BANK_TRX_EN_REGEX */
    return RegexBankSmsParser.parseArabClickCredit(rawSms)
}
```

---

### Step 4: Insert-if-not-duplicate

**File**: [TransactionRepository.kt](../app/src/main/java/com/anasexpenses/budget/data/TransactionRepository.kt) (Lines 105–172)

**Input**: `ParsedBankSms` fields, raw SMS, optional `bankTemplateId`, parser confidence.

**Processing**:

**4a. Merchant normalization & rule lookup** (Lines 111–114)
```kotlin
val normalizedMerchant = MerchantNormalizer.normalizedMerchant(fields.merchantRaw)
val token = MerchantNormalizer.merchantToken(fields.merchantRaw)
val rule = ruleDao.getByMerchantToken(token)
val categoryId: Long? = rule?.categoryId
```
`MerchantNormalizer` lowercases and trims; the token is the stable join key for `RuleEntity`.

**4b. Currency conversion** (Lines 115–116)
```kotlin
val parsedCurrency = fields.currency.uppercase(Locale.ROOT)
val amountMilliJod = CurrencyToJodConverter.toMilliJod(fields.amountMilliJod, parsedCurrency) ?: return
```
`CurrencyToJodConverter` supports JOD, USD, EUR, GBP, SAR, AED, QAR, KWD, BHD, OMR via static `BigDecimal` rates. **Unknown currency → returns `null` → row is silently dropped** (early return at the elvis `?: return`).

**4c. Status assignment** (Lines 117–123)
```kotlin
val status = when {
    parsedCurrency != "JOD" -> TxStatus.NEEDS_REVIEW
    categoryId != null -> TxStatus.AUTO
    confidence >= PrdConstants.CONFIDENCE_AUTO_MIN -> TxStatus.AUTO
    else -> TxStatus.NEEDS_REVIEW
}
```
Non-JOD rows are stored with `currency = "JOD"` (already converted) but flagged `NEEDS_REVIEW` so the user can verify the FX rate.

**4d. Dedup check** (Lines 124–136)
```kotlin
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
```
`DedupMatcher.isDuplicate` (in `domain/dedup/DedupMatcher.kt`) requires **all three**: matching card-last-4, merchant similarity ≥ 0.9 (`MerchantSimilarity.isLikelyDuplicate`), and time within ±5 minutes (`DEDUP_WINDOW_MS = 300_000`).

**4e. Hash + insert** (Lines 138–168)
```kotlin
val dedupHash = DedupHash.hash(cardLast4 = fields.cardLast4,
    amountMilliJod = amountMilliJod,
    instantEpochMillis = instantMillis,
    merchantToken = token)
transactionDao.insert(TransactionEntity(
    amountMilliJod = amountMilliJod,
    currency = "JOD",                    // always stored as JOD
    merchant = fields.merchantRaw,
    normalizedMerchant = normalizedMerchant,
    normalizedMerchantToken = token,
    categoryId = categoryId,             // null if no rule matched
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
))
```
`DedupHash.hash` is SHA-256 over `cardLast4 | amountMilliJod | instantEpochMillis | merchantToken.lowercase()` (pipe-delimited), returned as lowercase hex.

**Output**: `Long` row id from `TransactionDao.insert` (or early-return if dropped).

---

### Step 5: Refresh alerts

**File**: [TransactionRepository.kt](../app/src/main/java/com/anasexpenses/budget/data/TransactionRepository.kt) (Lines 169–171)

**Input**: Newly-inserted transaction's date.

**Processing**:
```kotlin
val cycleStartDay = userPreferencesRepository.budgetCycleStartDay.first()
val txnDate = LocalDate.ofEpochDay(fields.dateEpochDay)
alertCoordinator.refreshAlerts(BudgetCycle.labeledYearMonthForDate(txnDate, cycleStartDay))
```
`BudgetCycle.labeledYearMonthForDate` translates the calendar date into the user's labeled cycle month (e.g., if cycle starts on day 25 and today is May 26, the labeled month is June). `refreshAlerts` then evaluates threshold (70/85/100%) and predictive (110%) tiers and posts notifications via `BudgetNotificationHelper`.

**Output**: Notifications posted (or not) on channel `budget_alerts`. See [Component_BudgetAlertCoordinator.md](./Component_BudgetAlertCoordinator.md).

**External Calls**: Reads from `CategoryDao`, `TransactionDao`, `AlertEventDao`, `UserPreferencesRepository`. Writes new `AlertEventEntity` rows. Calls `NotificationManagerCompat.notify`.

---

## Data Transformations

| Step | Input Shape | Output Shape | Transformation |
|------|------------|--------------|----------------|
| 1→2 | `Intent` (PDUs) | `List<String>` SMS bodies | `SmsIntentReader.bodiesFrom(intent)` |
| 2→3 | Raw `String` | Normalized `String` | Strip BiDi/zero-width, `\r`→`\n`, NBSP→space |
| 3→4 | Normalized SMS | `ParseOutcome.Success(ParsedBankSms, Float)` | Regex chain (Arabic Click → DB template → English fallback) |
| 4a | `merchantRaw: String` | `(normalizedMerchant, token)` | Lowercase + trim |
| 4b | `(amountMilliInSourceCurrency: Long, currency: String)` | `Long?` (milli-JOD) | `BigDecimal` rate × amount, scaled HALF_UP |
| 4d | `(card, merchant, instant, existing)` | `Boolean` | `MerchantSimilarity` + ±5 min window + card-last-4 |
| 4e | All parsed + computed fields | `TransactionEntity` (with `dedupHash`) | Build entity + SHA-256 hash |
| 5 | `LocalDate` | `YearMonth` | `BudgetCycle.labeledYearMonthForDate(date, startDay)` |

---

## External Service Interactions

### Room: `transactions` table — read

**Called At**: Step 4d, [TransactionRepository.kt:126](../app/src/main/java/com/anasexpenses/budget/data/TransactionRepository.kt)

**Operation**: `SELECT` via `TransactionDao.findSameDayAndAmount(amountMilliJod, dateEpochDay)`

**Purpose**: Fetch dedup candidates (same amount + same epoch day).

**Tables Affected**: `transactions` (read).

---

### Room: `transactions` table — write

**Called At**: Step 4e, [TransactionRepository.kt:146](../app/src/main/java/com/anasexpenses/budget/data/TransactionRepository.kt)

**Operation**: `INSERT` via `TransactionDao.insert(entity)` with `OnConflictStrategy.ABORT`.

**Purpose**: Persist the new transaction. ABORT on conflict means we rely on the dedup logic to prevent collisions; an unexpected primary-key collision will throw.

**Tables Affected**: `transactions` (insert).

---

### Room: `bank_templates` table

**Called At**: Step 2, [TransactionRepository.kt:56](../app/src/main/java/com/anasexpenses/budget/data/TransactionRepository.kt)

**Operation**: `SELECT` via `BankTemplateDao.getByBankAndLanguage("arab", "en")`.

**Purpose**: Fetch the user's active SMS regex template (if any).

**Tables Affected**: `bank_templates` (read).

---

### Room: `rules` table

**Called At**: Step 4a, [TransactionRepository.kt:113](../app/src/main/java/com/anasexpenses/budget/data/TransactionRepository.kt)

**Operation**: `SELECT` via `RuleDao.getByMerchantToken(token)`.

**Purpose**: Look up an existing merchant→category mapping to auto-categorize.

**Tables Affected**: `rules` (read).

---

### DataStore: `user_prefs`

**Called At**: Step 5, [TransactionRepository.kt:169](../app/src/main/java/com/anasexpenses/budget/data/TransactionRepository.kt)

**Operation**: Flow read of `budgetCycleStartDay`.

**Purpose**: Resolve the labeled month for the new transaction.

---

### Android NotificationManager

**Called At**: Indirectly via Step 5 → `BudgetAlertCoordinator.refreshAlerts` → `BudgetNotificationHelper.showBudgetAlert` / `showBudgetAlertDigest`.

**Purpose**: Post user-visible budget threshold or predictive alerts.

**Channels**: `budget_alerts` (`IMPORTANCE_DEFAULT`), `budget_summary` (`IMPORTANCE_DEFAULT`) — see `BudgetNotificationChannels.kt`.

**Error Handling**: Channel created idempotently in `BudgetApplication.onCreate()`. Notification posting silently no-ops on Android 13+ if `POST_NOTIFICATIONS` not granted.

---

## Error Handling

### Parse failure / no match

**File**: [TransactionRepository.kt](../app/src/main/java/com/anasexpenses/budget/data/TransactionRepository.kt) (Lines 96–98)

**Trigger**: `ParseOutcome.NoMatch` (no regex matched) or `ParseOutcome.Failure(msg)` (regex matched but field extraction threw).

**Handling**: Silent return — the SMS is dropped without inserting a row. No log other than the receiver's `BudgetLog.v` outer catch.

**Response**: None (no row, no notification).

---

### Unknown currency

**File**: [TransactionRepository.kt:116](../app/src/main/java/com/anasexpenses/budget/data/TransactionRepository.kt)

**Trigger**: `CurrencyToJodConverter.toMilliJod` returns `null` for currency codes outside the supported set (JOD, USD, EUR, GBP, SAR, AED, QAR, KWD, BHD, OMR).

**Handling**: Elvis `?: return` — silent drop. The SMS is parseable but the amount cannot be converted, so we deliberately do not insert a misleading row.

**Response**: None.

---

### Duplicate detected

**File**: [TransactionRepository.kt:127–136](../app/src/main/java/com/anasexpenses/budget/data/TransactionRepository.kt)

**Trigger**: `DedupMatcher.isDuplicate` returns true for any candidate with same amount + same day.

**Handling**: Early return — no insert, no alert refresh. This is the dominant non-error skip path: re-broadcasts of the same SMS during ingest debugging are silently ignored.

**Response**: None.

---

### Receiver-level exception

**File**: [SmsTransactionReceiver.kt:38–42](../app/src/main/java/com/anasexpenses/budget/sms/SmsTransactionReceiver.kt)

**Trigger**: Any uncaught exception in the IO coroutine (e.g., `SQLiteConstraintException` from a primary-key collision in `TransactionDao.insert`, OOM, etc.).

**Handling**:
```kotlin
try { repository.ingestSmsBodies(bodies) }
catch (e: Exception) { BudgetLog.v { "sms ingest failed: ${e.javaClass.simpleName}" } }
finally { pendingResult.finish() }
```
The exception is swallowed with a log line containing only the class name (no stack trace, no body — to avoid leaking SMS contents in logcat). `pendingResult.finish()` always runs so Android can release the receiver wakelock.

**Response**: SMS is lost; user sees nothing. This is a deliberate trade-off between observability and PII.

---

## Performance Considerations

- **Receiver runtime budget**: Android grants ~10 seconds before ANR. The receiver hands work to a coroutine on the IO dispatcher and returns immediately; `goAsync()` extends the lifecycle so the actual DB write can take longer.
- **No caching layer**: dedup and rule lookups hit Room every time. With O(10 SMS/day) per user this is fine; no caching is warranted.
- **Single-row inserts**: each SMS is processed one at a time inside the per-body loop. There's no batched insert because each row needs a fresh dedup check against the latest state of the table.
- **Synchronous `refreshAlerts`**: after every successful insert, alert evaluation runs in the same coroutine. For a single SMS, alert evaluation is O(top-5-categories × 4 thresholds) ≈ a handful of DAO calls — negligible.
- **Inbox backfill is a separate path**: large historical scans use `ArabBankSmsFilter` to pre-filter bodies before parsing, which avoids running regexes on every SMS in the user's inbox.

---

## Next Steps: Related Flows

After understanding this flow, consider exploring:

| Flow | Relationship | Documentation |
|------|-------------|---------------|
| BudgetAlertCoordinator deep dive | This flow ends with a call to `refreshAlerts` — that's where threshold/predictive logic lives | [Component_BudgetAlertCoordinator.md](./Component_BudgetAlertCoordinator.md) |
| Daily Budget Worker | Same `refreshAlerts` path is invoked on a 24h schedule | Not yet documented (`/generate-project-docs` → option 2) |
| Manual transaction insert | Mirror of this flow without parsing — see `insertManualEntry` in [TransactionRepository.kt:187](../app/src/main/java/com/anasexpenses/budget/data/TransactionRepository.kt) | Not yet documented |
| Inbox backfill | Uses `ArabBankSmsFilter` heuristics to scan historical SMS — different entry, same parser/dedup core | Not yet documented |
| Onboarding seeds | First successful SMS only inserts cleanly after `ensureDefaultCategoriesForMonth` has run | Not yet documented |

---

> **Note on diagrams**: Mermaid CLI (`mmdc`) was not installed when this document was generated. The sequence diagram above is in Mermaid source. Paste it into the [Mermaid Live Editor](https://mermaid.live) to render, or install `mmdc` and re-run the documentation generator.

*This document traces the actual code path. Every step has a file:line reference and was verified against the current source.*
