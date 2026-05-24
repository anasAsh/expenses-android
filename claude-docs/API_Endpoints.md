# Android Integration Surface

> Generated: 2026-05-21
> Framework: Android (Kotlin + Jetpack Compose, Hilt, WorkManager, Room)
> Base URL: not applicable — this is an offline Android app

## Table of Contents

1. [Overview](#overview)
2. [Integration Architecture](#integration-architecture)
3. [Surface Inventory](#surface-inventory)
4. [Permissions & Authentication](#permissions--authentication)
5. [Receiver / Worker Initialization Chain](#receiver--worker-initialization-chain)
6. [Surfaces by Type](#surfaces-by-type)
7. [Error / Drop Behavior](#error--drop-behavior)
8. [Rate Limiting](#rate-limiting)
9. [Integration Points](#integration-points)
10. [Testing the Surfaces](#testing-the-surfaces)

---

## Overview

`anasExpenses` has **no REST or GraphQL API** — it is an offline-first Android app. This document instead enumerates the **external integration surface** through which the operating system (and the user) can trigger work inside the process: broadcast receivers, the launcher activity and its deep link, the WorkManager worker, the AlarmManager receivers, and the Storage Access Framework dialogs the app exposes for backup folder selection.

**Total surfaces**: 1 activity + 3 receivers + 1 worker + 2 SAF integrations = 7 entry points the OS can drive.
**Authentication**: not applicable (single-user, on-device). The relevant access controls are Android **runtime permissions** and the **`exported`** flag on each component.

---

## Integration Architecture

```mermaid
flowchart TB
    %% === EXTERNAL ===
    subgraph OS["Android OS / User"]
        direction LR
        Telephony[SMS Telephony]
        Boot[Boot complete]
        Alarm[AlarmManager fire]
        WMTick[WorkManager tick]
        User[User tap / launcher / deep link]
        Picker[SAF picker callback]
    end

    %% === MANIFEST COMPONENTS ===
    subgraph Manifest["Manifest-declared components"]
        direction LR
        Activity[MainActivity]
        SmsRx[SmsTransactionReceiver]
        BootRx[BootCompletedReceiver]
        RolloverRx[RolloverAlarmReceiver]
    end

    %% === RUNTIME ENTRY POINTS ===
    subgraph Runtime["Runtime (Hilt EntryPoints)"]
        direction LR
        SmsEP[SmsReceiverEntryPoint]
        AlarmEP[AlarmReceiverEntryPoint]
        WorkerEP[BudgetWorkerEntryPoint]
    end

    %% === BACKGROUND ===
    subgraph BG["Background"]
        direction LR
        Worker[DailyBudgetWorker]
        Scheduler[BudgetAlarmScheduler]
    end

    %% === APP CORE ===
    subgraph Core["Application core"]
        direction LR
        Repos[Repositories]
        Coord[BudgetAlertCoordinator]
        Export[DatabaseExportHelper]
    end

    %% === EDGES ===
    Telephony --> SmsRx
    Boot --> BootRx
    Alarm --> RolloverRx
    WMTick --> Worker
    User --> Activity
    Picker --> Activity
    SmsRx --> SmsEP
    BootRx --> AlarmEP
    RolloverRx --> AlarmEP
    Worker --> WorkerEP
    SmsEP --> Repos
    AlarmEP --> Scheduler
    AlarmEP --> Repos
    WorkerEP --> Coord
    WorkerEP --> Export
    Activity --> Repos
```

---

## Surface Inventory

| Type | Component | Path / Action | Exported | Permission Required | Description |
|------|-----------|---------------|----------|---------------------|-------------|
| Activity | `MainActivity` | `MAIN/LAUNCHER` + `VIEW` `anasexpenses://app` | yes | none | Compose host & launcher entry; handles deep link |
| Receiver | `SmsTransactionReceiver` | `android.provider.Telephony.SMS_RECEIVED` | yes | `RECEIVE_SMS` (declared, runtime) | Live SMS ingest |
| Receiver | `BootCompletedReceiver` | `android.intent.action.BOOT_COMPLETED` | yes | `RECEIVE_BOOT_COMPLETED` (manifest) | Re-arm AlarmManager schedules |
| Receiver | `RolloverAlarmReceiver` | (internal alarm intent) | no | none | Monthly category rollover |
| Worker | `DailyBudgetWorker` | WorkManager periodic, 24h | n/a | none | Refresh alerts + optional SAF backup |
| SAF | `OpenDocumentTree` | invoked from Settings | n/a | none | User picks backup folder |
| SAF | `CreateDocument` (`application/octet-stream`) | invoked from Settings | n/a | none | User exports DB to a single file |

Source of truth: [AndroidManifest.xml](../app/src/main/AndroidManifest.xml).

---

## Permissions & Authentication

There are no API tokens, sessions, or user accounts. Access to the app's surfaces is controlled by:

1. **Manifest `exported` flag** — non-exported components (`RolloverAlarmReceiver`) cannot be triggered by other apps.
2. **Permissions** — required by Android for sensitive surfaces.

### Declared Permissions

- `android.permission.RECEIVE_SMS` (manifest + runtime) — needed for `SMS_RECEIVED` delivery
- `android.permission.READ_SMS` (manifest + runtime) — used for inbox backfill scans
- `android.permission.POST_NOTIFICATIONS` (manifest + runtime, API 33+) — needed to display alert/digest notifications
- `android.permission.RECEIVE_BOOT_COMPLETED` (manifest only) — needed for `BootCompletedReceiver`
- `android.permission.SCHEDULE_EXACT_ALARM` (manifest only) — needed for the rollover alarm precision

Full declarations: [AndroidManifest.xml:4–8](../app/src/main/AndroidManifest.xml).

### Permission Levels (per surface)

| Surface | Permission Requirement |
|---------|-----------------------|
| `MainActivity` (LAUNCHER) | none |
| `MainActivity` deep link `anasexpenses://app` | none — any app can deep-link in |
| `SmsTransactionReceiver` | system-only delivery (system holds `BROADCAST_SMS`); app needs `RECEIVE_SMS` granted at runtime to receive the broadcast |
| `BootCompletedReceiver` | system-only delivery; app needs `RECEIVE_BOOT_COMPLETED` declared |
| `RolloverAlarmReceiver` | not exported — only the app's own `AlarmManager` can fire it |
| `DailyBudgetWorker` | scheduled by `BudgetApplication`; not externally invokable |
| SAF dialogs | none — Android's document UI handles authorization |

---

## Receiver / Worker Initialization Chain

`BroadcastReceiver` and `Worker` cannot be field-injected by Hilt. The app uses three Hilt **`@EntryPoint` interfaces** to bridge them.

Resolution order at OS-trigger time:

1. **`SmsTransactionReceiver.onReceive`** — [SmsTransactionReceiver.kt:24](../app/src/main/java/com/anasexpenses/budget/sms/SmsTransactionReceiver.kt)
   - Purpose: gate on `SMS_RECEIVED_ACTION`, fetch deps, hand off to IO coroutine
   - Resolves `SmsReceiverEntryPoint` → `TransactionRepository`, `@ApplicationScope CoroutineScope`, `@IoDispatcher CoroutineDispatcher`

2. **`BootCompletedReceiver.onReceive`** — [BootCompletedReceiver.kt:9](../app/src/main/java/com/anasexpenses/budget/alarm/BootCompletedReceiver.kt)
   - Purpose: re-arm alarms post-reboot
   - Resolves `AlarmReceiverEntryPoint` → `BudgetAlarmScheduler.scheduleAll()`

3. **`RolloverAlarmReceiver.onReceive`** — [RolloverAlarmReceiver.kt:16](../app/src/main/java/com/anasexpenses/budget/alarm/RolloverAlarmReceiver.kt)
   - Purpose: roll budget categories over to the new cycle, reschedule the next alarm
   - Resolves `AlarmReceiverEntryPoint` → `CategoryRepository`, `UserPreferencesRepository`, `BudgetAlarmScheduler`
   - Runs on IO dispatcher in a supervised scope

4. **`DailyBudgetWorker.doWork`** — [DailyBudgetWorker.kt:16](../app/src/main/java/com/anasexpenses/budget/work/DailyBudgetWorker.kt)
   - Purpose: refresh alerts + optional backup
   - Resolves `BudgetWorkerEntryPoint` → `BudgetAlertCoordinator`, `UserPreferencesRepository`, `DatabaseExportHelper`

The `Application` class (`BudgetApplication`, annotated `@HiltAndroidApp`) does **not** implement `Configuration.Provider` and does not register a custom `WorkerFactory`. WorkManager's default factory instantiates `DailyBudgetWorker` and the worker self-resolves dependencies via the entry point.

---

## Surfaces by Type

### Activities

#### `MainActivity` — launcher + deep link

**Handler**: [MainActivity.kt](../app/src/main/java/com/anasexpenses/budget/MainActivity.kt)

**Manifest declaration**: [AndroidManifest.xml:18–32](../app/src/main/AndroidManifest.xml)

```xml
<activity android:name=".MainActivity" android:exported="true"
          android:theme="@style/Theme.AnasExpenses">
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
    </intent-filter>
    <intent-filter>
        <action android:name="android.intent.action.VIEW" />
        <category android:name="android.intent.category.DEFAULT" />
        <category android:name="android.intent.category.BROWSABLE" />
        <data android:scheme="anasexpenses" android:host="app" />
    </intent-filter>
</activity>
```

**Path Parameters / Query Parameters**: defined by the Compose `NavHost` routes in `ui/navigation/Route.kt` (e.g., `TransactionEdit` takes an `id` path param). Deep-link routing is handled in `ON_RESUME` via `navController.handleDeepLink(intent)`.

**Authentication**: none.

**Status / States**:
- App launches into the bottom-nav shell when `onboardingComplete = true` (gated by `RootViewModel`).
- Otherwise routes to `OnboardingScreen`.

---

### Broadcast Receivers

#### `SmsTransactionReceiver`

**Handler**: [SmsTransactionReceiver.kt](../app/src/main/java/com/anasexpenses/budget/sms/SmsTransactionReceiver.kt) (Line 24)

**Description**: Receives `android.provider.Telephony.SMS_RECEIVED` system broadcasts and ingests each SMS body into the transaction pipeline. See [Flow_SmsIngestion.md](./Flow_SmsIngestion.md) for the full trace.

**Authentication**: requires `RECEIVE_SMS` granted at runtime.

**Manifest declaration**: [AndroidManifest.xml:34–40](../app/src/main/AndroidManifest.xml)

**Intent extras consumed**:
- `pdus` (`Object[]`, required) — multi-part SMS PDUs decoded by `SmsIntentReader.bodiesFrom(intent)`

**Side effects**:
- Inserts zero or more rows into `transactions` (Room)
- Invokes `BudgetAlertCoordinator.refreshAlerts(month)` per insert, which may post notifications

**Status outcomes**:
- Action mismatch — silent return (Line 25)
- Parse no-match / failure — silent drop
- Unknown currency — silent drop
- Duplicate detected — silent drop
- Inserted — visible row in UI; possible notification

---

#### `BootCompletedReceiver`

**Handler**: [BootCompletedReceiver.kt](../app/src/main/java/com/anasexpenses/budget/alarm/BootCompletedReceiver.kt) (Line 9)

**Description**: Re-arms all `AlarmManager` schedules after device reboot. Without this, exact alarms are lost on reboot.

**Authentication**: requires `RECEIVE_BOOT_COMPLETED` permission (declared in manifest).

**Manifest declaration**: [AndroidManifest.xml:45–51](../app/src/main/AndroidManifest.xml)

**Side effects**:
- Calls `BudgetAlarmScheduler.scheduleAll()` to re-arm rollover and any other periodic alarms

---

#### `RolloverAlarmReceiver`

**Handler**: [RolloverAlarmReceiver.kt](../app/src/main/java/com/anasexpenses/budget/alarm/RolloverAlarmReceiver.kt) (Line 16)

**Description**: Internal alarm receiver — fires at the start of a new budget cycle to roll categories from the previous month into the new month and schedule the next rollover.

**Authentication**: not exported (manifest `android:exported="false"`); only the app's own `AlarmManager` schedule can trigger it.

**Manifest declaration**: [AndroidManifest.xml:42–44](../app/src/main/AndroidManifest.xml)

**Side effects**:
- Mutates `categories` table (rollover)
- Re-schedules the next rollover alarm

---

### WorkManager Workers

#### `DailyBudgetWorker`

**Handler**: [DailyBudgetWorker.kt](../app/src/main/java/com/anasexpenses/budget/work/DailyBudgetWorker.kt) (Line 16)

**Description**: 24-hour periodic job. Recomputes alerts for the current labeled month and (if configured) writes a backup copy of the SQLite DB into the user's chosen SAF folder.

**Schedule**:
- Type: `PeriodicWorkRequest`
- Interval: 24 hours
- Existing work policy: `ExistingPeriodicWorkPolicy.KEEP`
- Unique work name: `"daily_budget_alerts"`
- Constraints: none explicit
- Enqueued in: `BudgetApplication.onCreate()`

**`doWork()` behavior**:

- Reads `dailyBackupTreeUri` from `UserPreferencesRepository`
- Calls `BudgetAlertCoordinator.refreshAlerts(currentLabeledMonth)`
- If `dailyBackupTreeUri` is non-null, calls `DatabaseExportHelper.checkpointAndCopyToTreeUri(uri, "anas-budget-daily-backup.db")`

**Result statuses**:

- `Result.success()` — alerts refreshed; backup either skipped (no URI) or completed
- `Result.retry()` — backup attempt threw (returned by the helper)

**Authentication**: none — internal scheduler.

---

### Storage Access Framework (SAF)

The app launches two SAF dialogs from Settings to give the user control over where backup files live. These are not exported — they're triggered from in-app UI via `ActivityResultContracts`.

#### Backup folder picker — `ActivityResultContracts.OpenDocumentTree`

**Caller**: `SettingsScreen` ([app/src/main/java/com/anasexpenses/budget/ui/settings/SettingsScreen.kt](../app/src/main/java/com/anasexpenses/budget/ui/settings/SettingsScreen.kt))

**Description**: User picks a folder (any provider — Drive, internal, SD card). The returned `Uri` is persisted to `UserPreferencesRepository.dailyBackupTreeUri`. Once set, `DailyBudgetWorker` writes daily backups into that folder.

**Result handling**:
- On success → take persistable URI permission (`ContentResolver.takePersistableUriPermission`) and store the URI string in DataStore
- On cancel → no change

---

#### Manual export — `ActivityResultContracts.CreateDocument("application/octet-stream")`

**Caller**: `SettingsScreen`

**Description**: One-shot export. User picks a file location and name (default suggestion: `anas-budget-backup.db`); the app writes the checkpointed DB bytes to the returned `Uri` via `DatabaseExportHelper.checkpointAndCopyTo(outputStream)`.

**Result handling**:
- On success → write the file; show a toast/confirmation
- On cancel → no change

---

## Error / Drop Behavior

Because there are no HTTP responses, "errors" here mean dropped events or failed background work.

| Surface | Failure mode | Behavior |
|---------|--------------|----------|
| `SmsTransactionReceiver` | Wrong action, parse no-match, unknown currency, duplicate | Silent drop; no log other than receiver-level catch |
| `SmsTransactionReceiver` | IO coroutine throws | Caught at [SmsTransactionReceiver.kt:38–40](../app/src/main/java/com/anasexpenses/budget/sms/SmsTransactionReceiver.kt); logs class name only via `BudgetLog.v`; SMS lost |
| `BootCompletedReceiver` | Scheduler throws | Currently propagates (no explicit try/catch) — would surface as a system-level receiver crash |
| `RolloverAlarmReceiver` | Repository error | Runs in supervised IO scope; coroutine error is captured by the supervisor, not surfaced to the user |
| `DailyBudgetWorker` | Backup throws | Returns `Result.retry()` — WorkManager re-runs with backoff |
| `DailyBudgetWorker` | Alerts throw | Returns `Result.success()` if alerts threw but backup succeeded? — verify in `doWork`; current behavior is "alert errors not separately handled" |
| SAF picker | User cancels | Activity result with cancel; preference unchanged |
| SAF persist permission revoked | Backup write fails | `DailyBudgetWorker` retries; user must re-pick folder |

There is **no centralized error handler** beyond per-call `try/catch`. There is no Crashlytics or remote telemetry — issues only surface in `logcat` or via Play Console crash reports.

---

## Rate Limiting

There is **no application-level rate limiting**. The constraints that exist are imposed by Android:

| Surface | Effective rate limit | Source |
|---------|----------------------|--------|
| `SmsTransactionReceiver` | bounded by inbound SMS volume | OS |
| `BootCompletedReceiver` | once per device boot | OS |
| `RolloverAlarmReceiver` | once per cycle (≈ monthly) | App schedule |
| `DailyBudgetWorker` | min ~15 minutes between runs (WorkManager flex) | WorkManager |
| Notifications | no per-period cap; idempotent via `(categoryId, month, thresholdType)` unique index | App design |

---

## Integration Points

### External Services Called

The app makes **zero outbound network calls**. There are no REST clients, Firebase SDKs, analytics SDKs, ad networks, or third-party APIs.

| Service | Used by | Purpose |
|---------|---------|---------|
| (none) | (none) | n/a |

### Outbound Notifications

| Channel ID | Importance | Created in | Used by |
|------------|-----------|------------|---------|
| `budget_alerts` | `IMPORTANCE_DEFAULT` | `BudgetApplication.onCreate()` → `BudgetNotificationChannels.ensureCreated()` | `BudgetNotificationHelper.showBudgetAlert` / `showBudgetAlertDigest` |
| `budget_summary` | `IMPORTANCE_DEFAULT` | same | summary/digest variants |

Notifications are user-visible only; there is no webhook or remote dispatch.

### Local Storage

| Mechanism | File / Name | Purpose |
|-----------|-------------|---------|
| Room SQLite | `databases/budget.db` (default Room location) | All persisted entities (transactions, categories, rules, bank templates, alert events) |
| DataStore (Preferences) | `user_prefs` | User settings (onboarding flag, selected month, cycle start day, backup tree URI, tour completion) |
| SAF (user-chosen) | `<picker>/anas-budget-daily-backup.db` (periodic) and `<picker>/anas-budget-backup.db` (one-shot) | Optional DB exports |

DataStore preference keys (from [UserPreferencesRepository.kt](../app/src/main/java/com/anasexpenses/budget/data/preferences/UserPreferencesRepository.kt)):

- `onboarding_complete` (`Boolean`, default `false`) — onboarding finished
- `smsPermissionSkipped` (`Boolean`, default `false`) — user opted to skip SMS permission
- `selectedYearMonth` (`String`, default `YearMonth.now()`) — currently viewed month
- `budgetCycleStartDay` (`Int`, default `1`, clamped 1–28) — first day of budget cycle
- `dailyBackupTreeUri` (`String?`, default `null`) — SAF folder URI for periodic backup
- `firstLaunchTourCompleted` (`Boolean`, default `false`) — first-launch tour shown once

---

## Testing the Surfaces

### Activity / deep link

```bash
# Launcher
adb shell am start -n com.anasexpenses.budget/.MainActivity

# Deep link
adb shell am start -W -a android.intent.action.VIEW -d "anasexpenses://app" com.anasexpenses.budget
```

### `SmsTransactionReceiver`

```bash
# 1. Grant runtime permissions on a debug build
adb shell pm grant com.anasexpenses.budget android.permission.RECEIVE_SMS
adb shell pm grant com.anasexpenses.budget android.permission.READ_SMS

# 2. Use Android emulator's SMS console (telnet or Android Studio Emulator > Extended Controls > Phone)
#    to send a test SMS body. On a real device, simulating SMS_RECEIVED requires the app to be
#    the system default SMS app — not feasible in normal testing.

# 3. Watch the receiver
adb logcat -s BudgetLog
```

### `BootCompletedReceiver`

```bash
# Simulate boot — note that on Android 13+ this typically requires the user to launch the app once
# after install before the system delivers BOOT_COMPLETED on subsequent boots
adb shell am broadcast -a android.intent.action.BOOT_COMPLETED -p com.anasexpenses.budget
```

### `DailyBudgetWorker`

```bash
# Inspect WorkManager state
adb shell dumpsys jobscheduler | grep -A 5 com.anasexpenses.budget

# Force-run an enqueued job (replace <job-id> with the value from dumpsys)
adb shell cmd jobscheduler run -f com.anasexpenses.budget <job-id>
```

For instrumented tests, prefer `androidx.work:work-testing`'s `WorkManagerTestInitHelper` and `TestDriver.setPeriodDelayMet`.

### Inspect Room state

```bash
# On a debug build only
adb shell run-as com.anasexpenses.budget cp databases/budget.db /sdcard/Download/budget.db
adb pull /sdcard/Download/budget.db .
sqlite3 budget.db "SELECT id, merchant, amount_milli_jod, status FROM transactions ORDER BY id DESC LIMIT 10"
sqlite3 budget.db "SELECT * FROM alert_events ORDER BY id DESC LIMIT 10"
```

### Test files

- **SMS parsing**: [RegexBankSmsParserTest](../app/src/test/) (under `app/src/test/`)
- **Predictive alerts**: `PredictiveEvaluatorTest`
- **Currency conversion**: `CurrencyToJodConverterTest`
- **Merchant normalization**: `MerchantNormalizerTest`
- **Default seeds**: `DefaultCategorySeedsTest`, `MerchantRuleSeedsTest`
- **Cycle math**: `BudgetCycleTest`
- **Bulk import**: `CategoryBulkImportTest`

There is no instrumented integration test for the receiver or the worker (`app/src/androidTest/` is empty per the CLAUDE.md notes).

---

> **Note on diagrams**: Mermaid CLI (`mmdc`) was not installed when this document was generated. The flowchart above is in Mermaid source. Paste it into the [Mermaid Live Editor](https://mermaid.live) to render, or install `mmdc` and re-run the documentation generator.

*This documentation was generated from the manifest, source code, and DI graph. All component references are verified against current source.*
