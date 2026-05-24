# anasExpenses (Budget Tracker) — Onboarding Guide

> Generated: 2026-05-21
>
> **This is your entry point.** After reading this guide, use `/generate-project-docs` to explore specific flows, components, or APIs in detail.

## Table of Contents
1. [Executive Summary](#executive-summary)
2. [Technology Stack](#technology-stack)
3. [Project Structure](#project-structure)
4. [Architecture Overview](#architecture-overview)
5. [Key Components](#key-components)
6. [Main Flows](#main-flows)
7. [API Contract (Integration Surface)](#api-contract-integration-surface)
8. [Local Development Setup](#local-development-setup)
9. [Testing](#testing)
10. [Key Concepts](#key-concepts)
11. [Troubleshooting](#troubleshooting)
12. [Next Steps](#next-steps)
13. [Additional Resources](#additional-resources)

---

## Executive Summary

### What is anasExpenses?

**anasExpenses** (Budget Tracker) is an offline-first **Android app** for personal expense tracking. It captures spending automatically by parsing bank SMS notifications and lets the user assign categories, set monthly budgets, and receive threshold and predictive overspend alerts. All data is stored locally in Room/SQLite — there is no backend, no third-party APIs, no telemetry.

### Key Characteristics

- **What**: Native Android app (Kotlin + Jetpack Compose, single `:app` Gradle module)
- **Why**: Replace manual budget tracking by automatically ingesting Arab Bank SMS messages (English card SMS + Arabic "كليك" Click), normalizing merchants, deduplicating transactions, and surfacing budget pressure before the month closes
- **Who**: Single user on a personal device. No accounts, no sync, no cloud
- **Scale**: Single-tenant offline app. SMS broadcasts arrive O(10/day) per user; daily WorkManager job recomputes alerts and (optionally) backs up the database

### Business Value

When a user receives a bank SMS:
1. Android delivers `SMS_RECEIVED` to the registered receiver
2. **anasExpenses** parses the SMS, normalizes the merchant, dedupes against recent transactions, converts foreign currency to JOD, and inserts a row in Room
3. **anasExpenses** recomputes budget rollups for the affected category and posts a notification if a threshold (70%/85%/100%) or predictive (110% projected) tier is crossed
4. The user opens the app to review, recategorize, or dismiss

---

## Technology Stack

### Core Technologies

| Technology | Version | Purpose |
|------------|---------|---------|
| Kotlin | 2.0.21 | Primary language |
| Android Gradle Plugin | 8.7.2 | Build tooling |
| Jetpack Compose BOM | 2024.12.01 | UI toolkit |
| Compile / Target SDK | 35 (Android 15) | Build target |
| Min SDK | 26 (Android 8.0) | Minimum supported runtime |
| JVM Target | 17 | Source/target compatibility |
| Hilt | 2.52 | Dependency injection |
| Room | 2.6.1 | SQLite ORM |
| WorkManager | 2.10.0 | Background scheduling |
| DataStore (Preferences) | 1.1.1 | User preferences |
| Coroutines | 1.9.0 | Async/concurrency |
| KSP | 2.0.21-1.0.28 | Annotation processing for Hilt + Room |
| JUnit 4 | 4.13.2 | Unit testing |

### Key Dependencies

| Library | Version | Purpose |
|---------|---------|---------|
| `androidx.core:core-ktx` | 1.15.0 | Kotlin extensions for Android framework |
| `androidx.lifecycle:lifecycle-*` | 2.8.7 | ViewModel + Compose integration |
| `androidx.activity:activity-compose` | 1.9.3 | Compose host activity |
| `androidx.compose.material3:material3` | (BOM) | Material 3 UI components |
| `androidx.navigation:navigation-compose` | 2.8.5 | In-app routing |
| `androidx.hilt:hilt-navigation-compose` | 1.2.0 | Hilt + Compose ViewModel scoping |
| `androidx.room:room-runtime` / `room-ktx` | 2.6.1 | Local DB |
| `androidx.datastore:datastore-preferences` | 1.1.1 | Encrypted-key prefs |
| `androidx.work:work-runtime-ktx` | 2.10.0 | `DailyBudgetWorker` scheduling |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | 1.9.0 | Main/IO dispatchers |

Source: [gradle/libs.versions.toml](../gradle/libs.versions.toml).

---

## Project Structure

```
anasExpenses/
├── app/
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   └── java/com/anasexpenses/budget/
│       │       ├── BudgetApplication.kt        # @HiltAndroidApp; enqueues DailyBudgetWorker
│       │       ├── MainActivity.kt             # Compose host; deep-link handling
│       │       ├── alarm/                      # AlarmManager receivers (boot, monthly rollover)
│       │       ├── alerts/                     # BudgetAlertCoordinator (threshold + predictive)
│       │       ├── data/                       # Room entities, DAOs, repositories, DataStore
│       │       ├── di/                         # Hilt modules + qualifiers (@IoDispatcher, @ApplicationScope)
│       │       ├── domain/                     # Pure-Kotlin: dedup, money, merchant, time, alerts
│       │       ├── notifications/              # NotificationCompat helpers + channel setup
│       │       ├── sms/                        # SMS receiver, intent reader, regex parser, filter
│       │       ├── ui/                         # Jetpack Compose screens + ViewModels (Home, Tx, Settings, onboarding)
│       │       ├── util/                       # BudgetLog wrapper
│       │       └── work/                       # DailyBudgetWorker (24h periodic)
│       └── test/                               # JVM unit tests for domain + parsers
├── gradle/libs.versions.toml                   # Single source of dependency versions
├── ARCHITECTURE.md                             # Design decisions for SMS pipeline, DB, alerts
├── Budget_Tracker_PRD.md                       # Product requirements
├── TASKS.md                                    # Implementation backlog
├── STORE_CHECKLIST.md                          # Play Store release checklist
├── docs/DATA_SAFETY_PLAY_CONSOLE.md            # Play data safety form copy
└── README.md
```

**Statistics**:
- **79** Kotlin source files in `app/src/main`
- **~5,381** lines of Kotlin (main source set)
- **MVVM + layered architecture** (UI → Domain → Data → Integration), single `:app` module

---

## Architecture Overview

### System Architecture

The architecture is **MVVM on top of a four-layer split**:

- **UI layer** (`ui/`) — Jetpack Compose screens with `StateFlow`-backed `ViewModel`s. A bottom-nav shell hosts Home / Transactions / Settings, gated by `RootViewModel` until onboarding completes.
- **Domain layer** (`domain/`) — Pure Kotlin. No Android imports. Contains rollups, dedup logic, merchant normalization, predictive evaluation, quiet-hours queue, money math. Unit-testable on JVM.
- **Data layer** (`data/`) — Room database + DAOs + repositories. DataStore for user preferences. Single source of truth for all persisted state.
- **Integration layer** (`sms/`, `alerts/`, `work/`, `alarm/`, `notifications/`) — Android-specific glue: broadcast receivers, WorkManager, AlarmManager, NotificationManager.

```mermaid
flowchart TB
    %% === EXTERNAL ===
    subgraph External["External (Android Framework)"]
        direction LR
        SMS[SMS Telephony]
        WM[WorkManager]
        AM[AlarmManager]
        SAF[Storage Access Framework]
        NM[NotificationManager]
    end

    %% === INTEGRATION ===
    subgraph Integration["Integration Layer"]
        direction LR
        Receiver[SmsTransactionReceiver]
        Worker[DailyBudgetWorker]
        Alarms[Rollover/Boot Receivers]
    end

    %% === UI ===
    subgraph UI["UI Layer (Compose + ViewModels)"]
        direction LR
        HomeVM[HomeViewModel]
        TxVM[TransactionsViewModel]
        SettingsVM[SettingsViewModel]
    end

    %% === DOMAIN ===
    subgraph Domain["Domain Layer (pure Kotlin)"]
        direction LR
        Parser[RegexBankSmsParser]
        Dedup[DedupMatcher / DedupHash]
        Merchant[MerchantNormalizer]
        Money[CurrencyToJodConverter]
        Predict[PredictiveEvaluator]
        Gate[SmallCategoryGate]
    end

    %% === ALERTS ===
    subgraph Alerts["Alerts"]
        Coordinator[BudgetAlertCoordinator]
        NotifHelper[BudgetNotificationHelper]
    end

    %% === DATA ===
    subgraph Data["Data Layer"]
        direction LR
        Repo[Repositories]
        DB[(Room: BudgetDatabase)]
        Prefs[(DataStore: user_prefs)]
    end

    %% === EDGES ===
    SMS --> Receiver
    WM --> Worker
    AM --> Alarms
    Receiver --> Repo
    Worker --> Coordinator
    Worker --> SAF
    Alarms --> Repo
    UI --> Repo
    Repo --> Parser
    Repo --> Dedup
    Repo --> Merchant
    Repo --> Money
    Repo --> DB
    Repo --> Coordinator
    Coordinator --> Predict
    Coordinator --> Gate
    Coordinator --> DB
    Coordinator --> NotifHelper
    NotifHelper --> NM
    UI --> Prefs
```

### How Requests (Events) Flow

1. **External event** arrives — incoming SMS, WorkManager tick, AlarmManager fires, or user taps a UI control.
2. **Integration layer** receives it (`BroadcastReceiver`, `Worker`, `Activity`/`Composable`).
3. The integration layer obtains a **repository** via Hilt (BroadcastReceivers/Workers use `EntryPointAccessors` because Hilt does not field-inject them).
4. The repository runs **domain logic** (parse, normalize, dedup, convert) and writes to **Room**.
5. After mutating data, the repository calls `BudgetAlertCoordinator.refreshAlerts(month)`, which queries the DB, applies threshold + predictive checks, and posts notifications (idempotent via `(categoryId, month, thresholdType)` unique index).
6. The **UI layer** observes Room flows and recomposes — no manual refresh needed.

### Key Design Patterns

- **Layered + MVVM**: UI never reaches into DAOs directly; it talks to repositories or to ViewModels that talk to repositories.
- **Hilt DI** with custom qualifiers (`@IoDispatcher`, `@ApplicationScope`) and `@EntryPoint` interfaces for receivers/workers that Hilt cannot field-inject.
- **Idempotent alerting**: `AlertEventEntity` has a unique index on `(categoryId, month, thresholdType)` so re-running `refreshAlerts` never fires the same notification twice.
- **Fuzzy + hash dedup**: `DedupMatcher` (±5 min, amount, card-last4, merchant similarity ≥ 0.9) prevents duplicates from re-ingested SMS; `DedupHash` (SHA-256) is stored on each row for pending/settled linkage.
- **Templated SMS parsing**: bank SMS regexes live in a Room table (`BankTemplateEntity`) so users can adjust patterns without rebuilding; `BudgetSeed` provides shipped fallbacks.
- **Quiet hours queue**: notifications between 22:00–08:00 are queued and flushed at 08:00 to avoid waking the user.

---

## Key Components

### BudgetAlertCoordinator

**Location**: `app/src/main/java/com/anasexpenses/budget/alerts/`

**What it does**: Singleton orchestrator that recomputes budget alerts for a given `YearMonth`. It evaluates threshold tiers (70/85/100% of monthly target) and a predictive month-end projection (≥110% of target), then posts a single notification or a digest via `BudgetNotificationHelper`. Idempotency is enforced through a unique `(categoryId, month, thresholdType)` row in `AlertEventEntity`.

**Key files**:
- [BudgetAlertCoordinator.kt](../app/src/main/java/com/anasexpenses/budget/alerts/BudgetAlertCoordinator.kt) — orchestrator (132 lines)
- [PredictiveEvaluator.kt](../app/src/main/java/com/anasexpenses/budget/domain/alerts/PredictiveEvaluator.kt) — linear month-end projection
- [SmallCategoryGate.kt](../app/src/main/java/com/anasexpenses/budget/domain/alerts/SmallCategoryGate.kt) — suppresses tiny budgets (<30 JOD or <5% of total)

**Depends on**: `CategoryDao`, `TransactionDao`, `AlertEventDao`, `UserPreferencesRepository`, `BudgetNotificationHelper`
**Used by**: `DailyBudgetWorker`, `TransactionRepository`, `CategoryRepository` (11 call sites total)

> **Deep dive**: see [Component_BudgetAlertCoordinator.md](./Component_BudgetAlertCoordinator.md), or run `/generate-project-docs` → option 3 → "BudgetAlertCoordinator"

---

### SMS Ingestion Pipeline

**Location**: `app/src/main/java/com/anasexpenses/budget/sms/` + `domain/dedup/`, `domain/money/`, `domain/merchant/`

**What it does**: Receives `SMS_RECEIVED` broadcasts, parses each body with regexes (Arabic Click first, then DB-stored bank template, then shipped English fallback), normalizes the merchant, converts foreign currency to JOD, deduplicates against recent transactions, and inserts into Room.

**Key files**:
- [SmsTransactionReceiver.kt](../app/src/main/java/com/anasexpenses/budget/sms/SmsTransactionReceiver.kt) — entry point (`BroadcastReceiver`)
- [RegexBankSmsParser.kt](../app/src/main/java/com/anasexpenses/budget/sms/parser/RegexBankSmsParser.kt) — Arabic Click + English card SMS patterns
- [TransactionRepository.kt](../app/src/main/java/com/anasexpenses/budget/data/TransactionRepository.kt) — `ingestSmsBodies()` + `insertIfNotDuplicate()`

**Depends on**: `BankTemplateDao`, `RuleDao`, `TransactionDao`, `UserPreferencesRepository`, `BudgetAlertCoordinator`
**Used by**: triggered externally by Android Telephony

> **Deep dive**: see [Flow_SmsIngestion.md](./Flow_SmsIngestion.md), or run `/generate-project-docs` → option 2 → "SMS Ingestion"

---

### Room Database

**Location**: `app/src/main/java/com/anasexpenses/budget/data/local/`

**What it does**: Single Room database (`BudgetDatabase`) with five entities: `TransactionEntity`, `CategoryEntity`, `RuleEntity`, `BankTemplateEntity`, `AlertEventEntity`. Schema is v1 with `fallbackToDestructiveMigration` — adding columns requires writing a real migration or installs will be wiped.

**Key files**:
- `data/local/BudgetDatabase.kt`
- `data/local/dao/*.kt` — TransactionDao, CategoryDao, RuleDao, BankTemplateDao, AlertEventDao
- `data/local/entity/*.kt` — entity definitions

**Depends on**: nothing
**Used by**: every repository

> **Deep dive**: `/generate-project-docs` → option 3 → "BudgetDatabase"

---

### UserPreferencesRepository (DataStore)

**Location**: `app/src/main/java/com/anasexpenses/budget/data/preferences/`

**What it does**: Wraps the `user_prefs` DataStore. Exposes flows for onboarding completion, SMS-permission-skipped flag, currently-selected `YearMonth`, budget cycle start day (clamped 1–28), SAF tree URI for daily backup, and the first-launch tour completion flag.

**Key files**:
- [UserPreferencesRepository.kt](../app/src/main/java/com/anasexpenses/budget/data/preferences/UserPreferencesRepository.kt)

**Depends on**: `androidx.datastore.preferences`
**Used by**: `RootViewModel`, `BudgetAlertCoordinator`, `DailyBudgetWorker`, `OnboardingScreen`, `SettingsScreen`

> **Deep dive**: `/generate-project-docs` → option 3 → "UserPreferencesRepository"

---

### DailyBudgetWorker + AlarmManager Receivers

**Location**: `app/src/main/java/com/anasexpenses/budget/work/` and `alarm/`

**What it does**: `DailyBudgetWorker` is a 24-hour periodic WorkManager job enqueued in `BudgetApplication.onCreate()`. Each run calls `BudgetAlertCoordinator.refreshAlerts()` for the current labeled month and, if the user has set a backup folder, copies the SQLite file to that SAF location. `RolloverAlarmReceiver` rolls categories over at the start of a new budget cycle. `BootCompletedReceiver` re-arms alarms after reboot.

**Key files**:
- [DailyBudgetWorker.kt](../app/src/main/java/com/anasexpenses/budget/work/DailyBudgetWorker.kt)
- [RolloverAlarmReceiver.kt](../app/src/main/java/com/anasexpenses/budget/alarm/RolloverAlarmReceiver.kt)
- [BootCompletedReceiver.kt](../app/src/main/java/com/anasexpenses/budget/alarm/BootCompletedReceiver.kt)

**Depends on**: `BudgetAlertCoordinator`, `DatabaseExportHelper`, `BudgetAlarmScheduler`
**Used by**: scheduled by Android framework

> **Deep dive**: `/generate-project-docs` → option 2 → "Daily Budget Worker"

---

### Component Dependency Map

```mermaid
flowchart LR
    Receiver[SmsTransactionReceiver] --> TxRepo[TransactionRepository]
    Worker[DailyBudgetWorker] --> Coordinator[BudgetAlertCoordinator]
    Worker --> ExportHelper[DatabaseExportHelper]
    UI[Compose UI / ViewModels] --> TxRepo
    UI --> CatRepo[CategoryRepository]
    UI --> Prefs[UserPreferencesRepository]
    TxRepo --> Coordinator
    CatRepo --> Coordinator
    TxRepo --> DB[(Room: BudgetDatabase)]
    CatRepo --> DB
    Coordinator --> DB
    Coordinator --> Notif[BudgetNotificationHelper]
```

---

## Main Flows

### Flow 1: SMS Ingestion (live)

**Trigger**: Android delivers `android.provider.Telephony.SMS_RECEIVED` to `SmsTransactionReceiver`.

**Summary**: The receiver hands the SMS bodies to `TransactionRepository.ingestSmsBodies()` on the IO dispatcher. The repository normalizes invisible Unicode, runs the SMS through `RegexBankSmsParser` (Arabic Click → DB template → shipped fallback), normalizes the merchant, converts the amount to milli-JOD via `CurrencyToJodConverter`, checks for duplicates with `DedupMatcher` (±5 min window), and inserts a `TransactionEntity`. It then calls `BudgetAlertCoordinator.refreshAlerts()` for the affected month.

**Components involved**: `SmsTransactionReceiver` → `TransactionRepository` → `RegexBankSmsParser` → `MerchantNormalizer` → `CurrencyToJodConverter` → `DedupMatcher` → `TransactionDao` → `BudgetAlertCoordinator`

**High-level steps**:
1. Receiver gates on action and gets a Hilt `EntryPoint`
2. Repository normalizes SMS body and parses with regex chain
3. Currency conversion + status assignment (JOD → AUTO/NEEDS_REVIEW)
4. Dedup check, then insert
5. Refresh alerts for the affected `YearMonth`

> **Deep dive**: see [Flow_SmsIngestion.md](./Flow_SmsIngestion.md)

---

### Flow 2: Daily Budget Refresh + Optional Backup

**Trigger**: WorkManager fires `DailyBudgetWorker` every 24 hours.

**Summary**: The worker resolves dependencies via `BudgetWorkerEntryPoint`, computes the current labeled `YearMonth`, calls `BudgetAlertCoordinator.refreshAlerts()`, and (if `dailyBackupTreeUri` is set in DataStore) calls `DatabaseExportHelper.checkpointAndCopyToTreeUri()` to write `anas-budget-daily-backup.db` into the user's SAF folder. Returns `Result.retry()` on backup failure.

**Components involved**: `DailyBudgetWorker` → `BudgetAlertCoordinator` → `DatabaseExportHelper`

**High-level steps**:
1. WorkManager invokes `doWork()`
2. Compute today's labeled month via `BudgetCycle`
3. `refreshAlerts(month)` evaluates thresholds + predictive
4. If backup URI configured, checkpoint WAL and copy DB to SAF tree
5. Return `Result.success()` or `Result.retry()`

> **Deep dive**: `/generate-project-docs` → option 2 → "Daily Budget Worker"

---

### Flow 3: Onboarding → First Launch

**Trigger**: User installs the app and `RootViewModel` reports `onboardingComplete == false`.

**Summary**: `OnboardingScreen` walks the user through an intro, requests `RECEIVE_SMS` + `READ_SMS` (or "Skip"), then `CategoryRepository.ensureDefaultCategoriesForMonth` seeds default categories from `DefaultCategorySeeds`, and `ensureMerchantRuleSeedsForMonth` seeds merchant→category rules from `MerchantRuleSeeds`. The shell loads, and `FirstLaunchTourDialog` runs once gated by `firstLaunchTourCompleted`.

**Components involved**: `OnboardingScreen` → `UserPreferencesRepository` → `CategoryRepository` → `DefaultCategorySeeds`/`MerchantRuleSeeds` → `MainActivity` → `FirstLaunchTourDialog`

**High-level steps**:
1. Show intro slides
2. Request SMS permissions
3. Seed default categories + merchant rules for the labeled month
4. Mark `onboardingComplete = true`
5. After shell load, run first-launch tour once

> **Deep dive**: `/generate-project-docs` → option 2 → "Onboarding"

---

## API Contract (Integration Surface)

This is an **offline Android app** — no REST or GraphQL endpoints. The "API" is the Android integration surface.

### Surface Overview

| Endpoint Group | Surface | Purpose |
|----------------|---------|---------|
| SMS receiver | `android.provider.Telephony.SMS_RECEIVED` (exported) | Live SMS ingest |
| Boot receiver | `android.intent.action.BOOT_COMPLETED` (exported) | Re-arm alarms |
| Internal alarm | `RolloverAlarmReceiver` (not exported) | Monthly rollover |
| Activity | `MainActivity` + deep link `anasexpenses://app` (exported) | Compose UI host |
| Periodic work | `DailyBudgetWorker` (24h) | Refresh alerts + backup |
| SAF | `OpenDocumentTree`, `CreateDocument` | User picks backup folder |

### Key Surfaces

**SMS receiver**:
```xml
<receiver android:name=".sms.SmsTransactionReceiver" android:exported="true">
    <intent-filter>
        <action android:name="android.provider.Telephony.SMS_RECEIVED" />
    </intent-filter>
</receiver>
```

**Activity deep link**:
```xml
<intent-filter>
    <action android:name="android.intent.action.VIEW" />
    <data android:scheme="anasexpenses" android:host="app" />
</intent-filter>
```

> **Full integration documentation**: see [API_Endpoints.md](./API_Endpoints.md), or `/generate-project-docs` → option 4

---

## Local Development Setup

### Prerequisites Checklist

- [ ] **JDK 17** — required by AGP 8.7
  ```bash
  java -version
  ```
- [ ] **Android SDK** with platforms 26 → 35 and build-tools matching AGP 8.7.2
  ```bash
  sdkmanager --list_installed | grep "platforms;android-35"
  ```
- [ ] **Real Android device** (or emulator) for full integration testing — the SMS receiver path requires a real device unless you trigger SMS via `adb shell am broadcast`
- [ ] **Gradle 8.x** (wrapper is checked in; just run `./gradlew`)

### Quick Start

```bash
# 1. Clone
git clone <repo>
cd anasExpenses

# 2. Build debug APK
./gradlew :app:assembleDebug

# 3. Install on connected device
./gradlew :app:installDebug

# 4. (Optional) build release APK with R8 + resource shrinking
./gradlew :app:assembleRelease
```

### Verify Setup

```bash
# Run unit tests
./gradlew :app:test

# Expected output (truncated)
> Task :app:testDebugUnitTest
BUILD SUCCESSFUL
```

To exercise the SMS path on an emulator, paste a test SMS body into the emulator's SMS dialog or send via `adb emu sms send <number> "Trx using Card 1234XXXXX5678 for JOD 12.50 ..."`.

---

## Testing

### Running Tests

```bash
# All unit tests (JVM, no device required)
./gradlew :app:test

# Single test class
./gradlew :app:testDebugUnitTest --tests "*.RegexBankSmsParserTest"

# Build debug APK (smoke build)
./gradlew :app:assembleDebug
```

### Testing the Integration Surfaces

**Method 1: ADB shell — fire boot receiver**
```bash
adb shell am broadcast -a android.intent.action.BOOT_COMPLETED -p com.anasexpenses.budget
```

**Method 2: ADB shell — open deep link**
```bash
adb shell am start -W -a android.intent.action.VIEW -d "anasexpenses://app" com.anasexpenses.budget
```

**Method 3: Trigger DailyBudgetWorker immediately**
```bash
adb shell cmd jobscheduler run -f com.anasexpenses.budget <job-id>
# or use WorkManager TestDriver in instrumented tests
```

### Understanding Results

For SMS ingestion, the key signals are:
- A new row in `transactions` (`adb shell` → `run-as com.anasexpenses.budget` → `sqlite3 databases/budget.db "SELECT id, merchant, amount_milli_jod, status FROM transactions ORDER BY id DESC LIMIT 5"`)
- `status = AUTO` if confidence ≥ 0.85 and currency is JOD; `NEEDS_REVIEW` otherwise
- A notification posted on channel `budget_alerts` if a threshold tier was crossed

---

## Key Concepts

| Term | Definition |
|------|------------|
| **JOD** | Jordanian Dinar — the canonical currency. All amounts stored as `milli-JOD` `Long` (3 decimal places). Never use `Double` for money. |
| **milli-JOD** | Long-encoded JOD × 1000. e.g. `12.500 JOD = 12500L`. See `JodMoney`. |
| **Labeled month** | The `YearMonth` a transaction belongs to under the user's budget cycle (which may not start on day 1). Computed by `BudgetCycle.labeledYearMonthForDate(date, cycleStartDay)`. |
| **Cycle start day** | User-configurable day of the month (1–28) on which the budget cycle begins. Stored in DataStore. |
| **AUTO vs NEEDS_REVIEW** | Transaction `status`. AUTO = parser confidence ≥ 0.85 and currency is JOD (or has a matched rule); NEEDS_REVIEW = unknown currency, low confidence, or non-JOD. |
| **DedupHash** | SHA-256 of `cardLast4 \| amountMilliJod \| instantEpochMillis \| merchantToken`. Stored on each row, used to link pending+settled. |
| **Dedup window** | ±5 minutes (`DEDUP_WINDOW_MS = 300_000`). `DedupMatcher` checks card-last4 equality, merchant similarity ≥ 0.9, and time within this window. |
| **Threshold tiers** | T70 (70%), T85 (85%), T100 (100%). One alert per `(categoryId, month, thresholdType)` enforced by unique index. |
| **Predictive alert** | Fires when `linear_projected_spend ≥ 110% × target` for the current cycle month. |
| **Quiet hours** | 22:00–08:00 — notifications are queued and flushed at 08:00. |
| **Small category gate** | Suppresses alerts for categories with target < 30 JOD or < 5% of total budget (PRD §4.7). |
| **BankTemplateEntity** | Row in Room storing a regex pattern for parsing a specific bank's SMS. User-editable. Seeds shipped via `BudgetSeed`. |
| **Arab Click (كليك)** | Click — Arabic-language card-charge SMS variant from Arab Bank. Parsed first because it's the most common Arabic format. |

---

## Troubleshooting

### Issue: SMS not being ingested

**Cause**: Default SMS app + permissions. On modern Android, `RECEIVE_SMS` and `READ_SMS` are runtime permissions and require the user to grant them; the app does *not* need to be the default SMS app to receive `SMS_RECEIVED`, but Play Store policy may flag the app if these are requested without justification.

**Solution**:
```bash
adb shell pm grant com.anasexpenses.budget android.permission.RECEIVE_SMS
adb shell pm grant com.anasexpenses.budget android.permission.READ_SMS
```
Then re-send a test SMS. Check logcat: `adb logcat -s BudgetLog`.

---

### Issue: Build fails with "Unresolved reference: <KSP-generated symbol>"

**Cause**: KSP cache is stale after a Hilt or Room change.

**Solution**:
```bash
./gradlew clean
./gradlew :app:assembleDebug
```

---

### Issue: Existing installs lose data after a Room schema change

**Cause**: The DB uses `fallbackToDestructiveMigration`. Adding/removing/renaming columns without a `Migration` will wipe local data on next install.

**Solution**: Write a real `Migration` in `BudgetDatabase.kt` and bump the version. Test with `./gradlew :app:test` and on a device with pre-change data.

---

### Issue: Notifications not appearing on Android 13+

**Cause**: `POST_NOTIFICATIONS` is a runtime permission on API 33+ that the user must grant.

**Solution**: Check the in-app permission banner / settings, or:
```bash
adb shell pm grant com.anasexpenses.budget android.permission.POST_NOTIFICATIONS
```

---

### Issue: DailyBudgetWorker not running

**Cause**: WorkManager's periodic flex window can defer execution; on some OEMs the app may be aggressively backgrounded (battery optimization).

**Solution**: Inspect with `adb shell dumpsys jobscheduler | grep com.anasexpenses.budget`. Whitelist the app from battery optimization in device settings if needed.

---

### Debugging Tips

- All logs go through `BudgetLog` (`util/BudgetLog.kt`). In release builds these are stripped by R8/ProGuard, so add temporary `Log.d` for release-only investigation.
- Inspect Room data on a debug build: `adb shell run-as com.anasexpenses.budget cp databases/budget.db /sdcard/Download/`, then pull and open with DB Browser for SQLite.
- For dedup/parser issues, isolate with a JVM unit test in `app/src/test/` rather than reproducing on device.

---

## Next Steps

### Learning Path

**Week 1 — Setup & Orientation:**
- [ ] Install JDK 17 + Android SDK and run `./gradlew :app:assembleDebug`
- [ ] Install on a device, complete onboarding, send a test SMS
- [ ] Run `./gradlew :app:test` and read one passing test (e.g., `RegexBankSmsParserTest`)
- [ ] Read this guide and skim `ARCHITECTURE.md`

**Week 2 — Core Understanding:**
- [ ] Read [SmsTransactionReceiver.kt](../app/src/main/java/com/anasexpenses/budget/sms/SmsTransactionReceiver.kt) and [TransactionRepository.kt](../app/src/main/java/com/anasexpenses/budget/data/TransactionRepository.kt) (`ingestSmsBodies` → `insertIfNotDuplicate`)
- [ ] Read [BudgetAlertCoordinator.kt](../app/src/main/java/com/anasexpenses/budget/alerts/BudgetAlertCoordinator.kt) end-to-end
- [ ] Trace one SMS through the system — see [Flow_SmsIngestion.md](./Flow_SmsIngestion.md)

**Week 3+ — Deep Dives & Advanced Topics:**
- [ ] Read [Component_BudgetAlertCoordinator.md](./Component_BudgetAlertCoordinator.md)
- [ ] Read [API_Endpoints.md](./API_Endpoints.md) for the Android integration surface
- [ ] Pick a backlog item from `TASKS.md` and ship a PR

### Priority Areas

| Priority | Area | Type | Why Important | Command |
|----------|------|------|---------------|---------|
| ⭐⭐⭐ | SMS Ingestion | Flow | Core data acquisition path | option 2 |
| ⭐⭐⭐ | BudgetAlertCoordinator | Component | Drives all user-facing alerts; idempotency rules live here | option 3 |
| ⭐⭐ | TransactionRepository | Component | Single mutation point for transactions; calls coordinator on every change | option 3 |
| ⭐⭐ | Daily Budget Worker | Flow | Background refresh + optional backup | option 2 |
| ⭐ | Android Integration Surface | API | Receivers, activities, deep links, SAF | option 4 |

### How to Use Other Workflows

| Need to understand... | Use | Command |
|-----------------------|-----|---------|
| How an SMS becomes a row in Room | Flow Documentation | option 2 |
| What `refreshAlerts` actually does | Component Analysis | option 3 |
| Every receiver/activity/worker the OS can reach | API Endpoints | option 4 |

---

## Additional Resources

### Documentation
- **[ARCHITECTURE.md](../ARCHITECTURE.md)** — design decisions for SMS pipeline, Room schema, WorkManager, alerts, security
- **[Budget_Tracker_PRD.md](../Budget_Tracker_PRD.md)** — full product requirements
- **[TASKS.md](../TASKS.md)** — implementation backlog ordered by dependency
- **[STORE_CHECKLIST.md](../STORE_CHECKLIST.md)** — Play Store release checklist
- **[docs/DATA_SAFETY_PLAY_CONSOLE.md](../docs/DATA_SAFETY_PLAY_CONSOLE.md)** — Play Console data safety form copy

### Communication
- This is a single-developer project; no team channels.

### Monitoring & Observability
- No external telemetry. All observability is local: `adb logcat -s BudgetLog`, Room queries via `adb shell run-as`, WorkManager state via `adb shell dumpsys`.

### Deployment
- **GitHub Actions** — `android.yml` runs assemble + unit tests on push/PR; `apk-test-build.yml` uploads a debug APK on workflow dispatch or `v*` tags. See `.github/workflows/`.
- Release APKs are built locally with `./gradlew :app:assembleRelease` (R8 minification + resource shrinking enabled in `app/build.gradle.kts`).

---

> **Note on diagrams**: Mermaid CLI (`mmdc`) was not installed when this document was generated. Diagrams remain as Mermaid code blocks. To render them, paste each block into the [Mermaid Live Editor](https://mermaid.live), or install `mmdc` and re-run the documentation generator.

*This document was generated by analyzing the codebase. It's your entry point — use the other documentation workflows to explore specific areas in depth.*
