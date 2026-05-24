# BudgetAlertCoordinator Deep Dive

## Table of Contents
1. [Overview & Purpose](#overview--purpose)
2. [The Core Problem It Solves](#the-core-problem-it-solves)
3. [Key Features & Design Decisions](#key-features--design-decisions)
4. [Architecture](#architecture)
5. [Public Methods](#public-methods)
6. [Decision Guide: Which Method to Use?](#decision-guide-which-method-to-use)
7. [Real-World Scenarios](#real-world-scenarios)
8. [Debugging & Observability](#debugging--observability)
9. [Key Takeaways](#key-takeaways)
10. [Next Steps for Learning](#next-steps-for-learning)

---

## Overview & Purpose

### What is BudgetAlertCoordinator?

`BudgetAlertCoordinator` is the singleton orchestrator that decides when to post a budget notification. Whenever a transaction is inserted, updated, or deleted — or when the daily WorkManager job ticks — callers invoke `refreshAlerts(month)`, and this class evaluates whether the user has crossed a spending threshold (70%, 85%, 100% of any category target) or is on pace to overspend (linear projection ≥ 110% of target). Hits are persisted to `AlertEventEntity` with a unique `(categoryId, month, thresholdType)` index that makes re-evaluation idempotent.

It does not own state — it reads from `CategoryDao`, `TransactionDao`, and `UserPreferencesRepository`, writes alert events to `AlertEventDao`, and posts notifications through `BudgetNotificationHelper`. The class is small and procedural by design: two private evaluators, one stable-id helper, and a single public entry point.

**File**: [BudgetAlertCoordinator.kt](../app/src/main/java/com/anasexpenses/budget/alerts/BudgetAlertCoordinator.kt) (132 lines)

### Key Characteristics

- **Architecture Pattern**: Singleton service / facade — wraps two evaluation strategies (threshold vs predictive) behind one method
- **Key Responsibility**: Decide whether to post a budget alert and which alert to post, idempotently per `(category, month, threshold)`
- **Design Principles**: Single Responsibility (alert decisions only — does not mutate transactions or categories); Dependency Injection via Hilt `@Singleton` + constructor injection; idempotency via DB unique index rather than in-memory state
- **Core Dependencies**: `CategoryDao`, `TransactionDao`, `AlertEventDao`, `UserPreferencesRepository`, `BudgetNotificationHelper`
- **Stateless/Stateful**: **Stateless.** All state lives in Room; safe to call concurrently from multiple coroutines (DAO inserts are ABORT-on-conflict, so duplicate alert attempts fail at the SQL layer)

### The One-Line Summary

> **`BudgetAlertCoordinator` decides whether to fire a budget notification by evaluating threshold (70/85/100%) and predictive (110% projection) tiers against per-category spend, gated by `SmallCategoryGate` and made idempotent by a unique index on `AlertEventEntity`.**

---

## The Core Problem It Solves

### Without This Component

If every caller (the SMS path, manual entry, category edit, daily worker) tried to compute alerts inline, you'd duplicate this logic five times and almost certainly drift:

```mermaid
flowchart LR
    A[Transaction inserted] --> B{Each caller}
    B --> C[Look up category target]
    C --> D[Sum spend for cycle]
    D --> E[Compare to thresholds]
    E --> F[Check 'already alerted?']
    F --> G[Project month-end spend]
    G --> H[Build notification]
    H --> I[Post — risk: dupe alert]

    style B fill:#FFCDD2,stroke:#C62828,stroke-width:2px,color:#333
```

You'd also need a place to record "already alerted for category X at threshold Y this month" so you don't spam the user. Without a dedicated `AlertEventEntity` + unique index, that dedup ends up as ad-hoc in-memory caches that don't survive process death.

### With This Component

```kotlin
// One call from any caller
alertCoordinator.refreshAlerts(YearMonth.now())
// Done. Threshold + predictive evaluated; idempotent; small categories suppressed; quiet-hours aware via the notification helper.
```

---

## Key Features & Design Decisions

- **Idempotency at the database, not in memory**: `AlertEventEntity` has a unique index on `(categoryId, month, thresholdType)` with `OnConflictStrategy.ABORT`. Coordinators that re-run the same evaluation don't double-fire; the unique row + the `countFor` pre-check (line 59, 110) make this explicit.
- **Small-category suppression** via `SmallCategoryGate` (lines 48, 105): categories with target < 30 JOD or < 5% of total budget are excluded from alerts entirely. Rationale: a 5 JOD coffee budget at 105% is less actionable than a 200 JOD groceries budget at 75%.
- **Top-5 only**: lines 38–41 sort categories by `monthlyTargetMilliJod` desc and take 5. The PRD assumes alerts are about meaningful budget categories, not the long tail of small ones.
- **Three threshold tiers, declared as data**: lines 52–56 define `(T100, 100, "Budget exceeded") / (T85, 85, "Approaching limit") / (T70, 70, "Usage notice")` as a list, evaluated in descending order. The expected behavior is that crossing 100% fires a "Budget exceeded" alert and *also* leaves the 85/70 events recorded (the `countFor` guard prevents firing them again later when spend retracts and re-crosses).
- **Predictive only for the current cycle month** (line 90): `evaluatePredictive` returns early if `month != labeledYearMonthForDate(today, cycleStartDay)` — there's no value in projecting an already-closed month.
- **Linear projection** via `PredictiveEvaluator.projectedMonthEndSpend` (`current * daysInCycle / dayOfCycle`). Trade-off: simple, deterministic, easy to test; doesn't account for non-uniform spending (rent on day 1 dominates and skews projection). PRD accepts this.
- **Single vs digest notification** (lines 75–85): one alert posts via `showBudgetAlert(BigTextStyle)`; multiple in one evaluation collapse into `showBudgetAlertDigest(InboxStyle)`. Rationale: avoid notification spam when several thresholds cross simultaneously (e.g., backfilling old SMS).
- **Stable notification IDs** (lines 128–131): `(categoryId XOR month.hashCode() XOR thresholdType.hashCode()) AND 0x7fff_ffff` — same input always yields the same ID, so re-posting replaces the previous notification rather than stacking.
- **Currency assumption**: all targets and spend are milli-JOD `Long`. Non-JOD SMS rows are flagged `NEEDS_REVIEW` upstream in `TransactionRepository`; from this class's perspective everything is JOD.

---

## Architecture

### Component Position in System

```
TransactionRepository (mutates rows) ─┐
CategoryRepository  (mutates rows) ─┼─► BudgetAlertCoordinator (this) ─┐
DailyBudgetWorker   (24h tick)      ─┘                                  │
                                                                        ▼
                              ┌─────────────────────────────────────────┤
                              ▼                                         ▼
                    SmallCategoryGate              PredictiveEvaluator
                    BudgetCycle                    (pure-Kotlin domain)
                              │                                         │
                              └────────────────► AlertEventDao ◄────────┘
                                                         │
                                                         ▼
                                              BudgetNotificationHelper
                                                         │
                                                         ▼
                                              Android NotificationManager
```

### Component Structure

```mermaid
flowchart TB
    subgraph Coord["BudgetAlertCoordinator"]
        direction TB
        Refresh[refreshAlerts]
        Thresh[evaluateThresholds private]
        Predict[evaluatePredictive private]
        StableId[stableNotifId private]
    end

    subgraph DomainHelpers["Domain (pure Kotlin)"]
        direction LR
        Gate[SmallCategoryGate]
        Pred[PredictiveEvaluator]
        Cycle[BudgetCycle]
    end

    subgraph DataLayer["Data Layer"]
        direction LR
        CatDao[CategoryDao]
        TxDao[TransactionDao]
        EvtDao[AlertEventDao]
        Prefs[UserPreferencesRepository]
    end

    subgraph NotifLayer["Notifications"]
        Helper[BudgetNotificationHelper]
    end

    Refresh --> Thresh
    Refresh --> Predict
    Thresh --> Gate
    Thresh --> CatDao
    Thresh --> TxDao
    Thresh --> EvtDao
    Thresh --> Helper
    Thresh --> StableId
    Predict --> Gate
    Predict --> Pred
    Predict --> Cycle
    Predict --> CatDao
    Predict --> TxDao
    Predict --> EvtDao
    Predict --> Helper
    Predict --> StableId
    Refresh --> Prefs
```

---

## Public Methods

### Method: `refreshAlerts(month: YearMonth)`

**File**: [BudgetAlertCoordinator.kt](../app/src/main/java/com/anasexpenses/budget/alerts/BudgetAlertCoordinator.kt) (Lines 28–32)

**Purpose**: Recompute and post any due budget alerts for the given month. This is the only public entry point.

#### Signature

```kotlin
suspend fun refreshAlerts(month: YearMonth)
```

#### Parameters

- `month` (`YearMonth`, required) — The labeled budget month to evaluate. Callers compute this via `BudgetCycle.labeledYearMonthForDate(date, cycleStartDay)` so that mid-cycle dates land in the correct labeled month even when the cycle starts on, e.g., day 25.

#### Returns

- `Unit`. Side effects only: zero or more `AlertEventEntity` rows inserted, zero or more notifications posted.

#### Processing Behavior

**Step 1: Resolve cycle start day** (Line 29)

The user's configurable cycle start day (1–28) is read from DataStore. This drives both range computation and the labeled-month resolution.

```kotlin
// Line 29
val cycleStartDay = userPreferencesRepository.budgetCycleStartDay.first()
```

**Step 2: Evaluate threshold tiers** (Line 30)

Calls the private `evaluateThresholds(month, cycleStartDay)`. This handles the 70/85/100% tiers across the top-5 categories, posts a single alert or a digest depending on count, and writes rows to `AlertEventEntity` for any new firings.

**Step 3: Evaluate predictive projection** (Line 31)

Calls the private `evaluatePredictive(month, cycleStartDay)`. Only runs if `month` is the labeled current cycle month (line 90 guard). Computes a linear projection of month-end spend; if projected ≥ 110% of target, posts a "Spending pace" alert per category (one notification per category, no digest collapse).

```kotlin
// Lines 28–32 (full method)
suspend fun refreshAlerts(month: YearMonth) {
    val cycleStartDay = userPreferencesRepository.budgetCycleStartDay.first()
    evaluateThresholds(month, cycleStartDay)
    evaluatePredictive(month, cycleStartDay)
}
```

#### Flow Diagram

```mermaid
sequenceDiagram
    participant Caller
    participant Coord as BudgetAlertCoordinator
    participant Prefs as UserPreferencesRepository
    participant CatDao as CategoryDao
    participant TxDao as TransactionDao
    participant Gate as SmallCategoryGate
    participant Pred as PredictiveEvaluator
    participant EvtDao as AlertEventDao
    participant Notif as BudgetNotificationHelper

    Caller->>Coord: refreshAlerts(month)
    Coord->>Prefs: budgetCycleStartDay.first()
    Prefs-->>Coord: cycleStartDay

    Note over Coord: evaluateThresholds
    Coord->>CatDao: sumTargetsIncludedForMonth(monthStr)
    Coord->>CatDao: getByMonth(monthStr) → top 5
    loop per category
        Coord->>Gate: shouldSuppressPush(target, total)
        alt allowed
            Coord->>TxDao: sumSignedMilliJodForCategoryInRange(...)
            loop per tier (T100, T85, T70)
                Coord->>EvtDao: countFor(cat, month, type)
                alt threshold crossed AND not already alerted
                    Coord->>EvtDao: insert(AlertEventEntity)
                end
            end
        end
    end
    alt 1 pending alert
        Coord->>Notif: showBudgetAlert(id, title, body)
    else N pending alerts
        Coord->>Notif: showBudgetAlertDigest(month, pairs)
    end

    Note over Coord: evaluatePredictive
    alt month != current cycle month
        Coord-->>Caller: return (no predictive)
    else current month
        Coord->>CatDao: getByMonth(monthStr) → top 5
        loop per category
            Coord->>TxDao: sumSignedMilliJodForCategoryInRange(...)
            Coord->>Pred: projectedMonthEndSpend(spent, day, dim)
            Pred-->>Coord: projected
            Coord->>Pred: exceedsPredictiveThreshold(projected, target)
            alt exceeds AND not already alerted
                Coord->>EvtDao: insert(PREDICTIVE)
                Coord->>Notif: showBudgetAlert(...)
            end
        end
    end

    Coord-->>Caller: Unit
```

#### Edge Cases

- **Zero or negative target** (lines 47, 104): `if (target <= 0L) continue` — categories with no budget are skipped silently.
- **Small category** (lines 48, 105): `SmallCategoryGate.shouldSuppressPush` suppresses targets < 30 JOD or < 5% of total budget.
- **Already alerted for this `(category, month, type)`** (lines 59, 110): `alertEventDao.countFor(...) > 0` skips the firing. This is the primary idempotency path.
- **Predictive on past or future month** (line 90): `if (BudgetCycle.labeledYearMonthForDate(today, cycleStartDay) != month) return` — only the current cycle month is projected.
- **Invalid `dayOfCycle`** (line 99): `BudgetCycle.dayOfCycle(today, month, cycleStartDay) ?: return` — if today doesn't fall in the cycle, predictive is skipped.
- **Spend null from DAO** (lines 50, 107): `sumSignedMilliJodForCategoryInRange(...) ?: 0L` — null aggregate (no transactions) is coerced to zero.
- **Refunds and dismissed transactions**: `BudgetRollup.signedAmountMilliJod` (used by the DAO query) returns `0L` for `DISMISSED` and negates `isRefund` rows. Refunds therefore reduce spend toward thresholds rather than counting as new spending.
- **Concurrent calls firing the same alert**: race-safe because `AlertEventDao.insert` uses `OnConflictStrategy.ABORT` against the unique index. The losing coroutine's notification still posts (the `notify` call uses a stable ID, so two posts produce one visible notification, but the second insert throws — which would currently propagate. See "Debugging" below.)

---

## Decision Guide: Which Method to Use?

`BudgetAlertCoordinator` exposes only one public method (`refreshAlerts`); private helpers handle the dispatch internally. There is no method choice for callers.

| Method | Use Case |
|--------|----------|
| `refreshAlerts(month)` | The only public entry. Call after any mutation that could affect a category's spend (transaction insert/update/delete, category target change, category deletion) and on a 24h cadence from `DailyBudgetWorker`. |

---

## Real-World Scenarios

### Scenario 1: SMS pushes Groceries past 85%

**Context:** User sends a 25 JOD grocery purchase. Their Groceries category has a 200 JOD target and 165 JOD already spent for the cycle. The new total is 190 JOD = 95% of target.

```kotlin
// TransactionRepository.kt:171 (after insert)
alertCoordinator.refreshAlerts(BudgetCycle.labeledYearMonthForDate(txnDate, cycleStartDay))
```

**What happens internally:**
1. `evaluateThresholds` loads the top 5 categories; Groceries is in the top 5
2. Spend = 190,000 milli-JOD; target = 200,000 milli-JOD; 95% > 85% AND 95% > 70% AND 95% < 100%
3. `countFor(groceries, "2026-05", T85)` returns 0 (first time crossing) → insert `AlertEventEntity(T85)` → enqueue notification
4. `countFor(groceries, "2026-05", T70)` returns 0 → insert `AlertEventEntity(T70)` → enqueue notification
5. Two pending alerts → digest path → `showBudgetAlertDigest("2026-05", [("Approaching limit","Groceries: spent 190.0 / 200.0 JOD"), ("Usage notice","Groceries: spent 190.0 / 200.0 JOD")])`
6. `evaluatePredictive` runs: at day 18 of a 30-day cycle, projection = `190000 * 30 / 18 = 316666` ≥ `200000 * 1.10 = 220000` → predictive fires → separate notification

**Inserted alert events:**
```json
[
  {"categoryId": 12, "month": "2026-05", "thresholdType": "T85", "sentAtEpochMillis": 1747838400000},
  {"categoryId": 12, "month": "2026-05", "thresholdType": "T70", "sentAtEpochMillis": 1747838400000},
  {"categoryId": 12, "month": "2026-05", "thresholdType": "PREDICTIVE", "sentAtEpochMillis": 1747838400000}
]
```

**Notification payloads (conceptual):**
```json
[
  {"channelId": "budget_alerts", "style": "InboxStyle", "title": "Budget alert digest",
   "lines": ["Approaching limit — Groceries: spent 190.0 / 200.0 JOD",
             "Usage notice — Groceries: spent 190.0 / 200.0 JOD"]},
  {"channelId": "budget_alerts", "style": "BigTextStyle", "title": "Spending pace",
   "body": "Groceries: at this pace you may exceed budget this month."}
]
```

---

### Scenario 2: Same SMS replayed (no double alert)

**Context:** Same transaction as Scenario 1, but `refreshAlerts` is called a second time (e.g., the daily worker ticks an hour later before any new transactions land).

```kotlin
alertCoordinator.refreshAlerts(YearMonth.of(2026, 5))
```

**What happens internally:**
1. `evaluateThresholds` recomputes spend; Groceries still at 190 JOD = 95%
2. Loops through tiers:
   - T100: 95% < 100%, skip
   - T85: 95% ≥ 85%, but `countFor(groceries, "2026-05", T85) > 0` → skip (line 59)
   - T70: same — already alerted → skip
3. `pendingAlerts` is empty → no notifications posted
4. `evaluatePredictive` likewise skips on `countFor(groceries, "2026-05", PREDICTIVE) > 0` (line 110)

**Result**: zero notifications, zero new `AlertEventEntity` rows. The `(categoryId, month, thresholdType)` unique index makes the system convergent: any number of `refreshAlerts` calls for the same state produces the same alerts exactly once.

---

### Scenario 3: Tiny category does not alert

**Context:** User has a "Tips" category with a 10 JOD monthly target. They tip 11 JOD on day 5. Spend is 110% of target.

**What happens internally:**
1. `evaluateThresholds` loads the top 5 by target; Tips might or might not be in the top 5 depending on other categories — assume yes.
2. Line 48: `SmallCategoryGate.shouldSuppressPush(target=10000, totalBudget=...)` — `monthlyTargetMilliJod < 30_000` → returns `true`
3. `continue` — Tips is skipped without inserting any alert event
4. Same suppression applies in `evaluatePredictive` (line 105)

**Result**: no notification, no alert event. The user can still see the over-spend in the UI; we just don't push for it.

---

## Debugging & Observability

### Common Issues

**Issue: alert never fires for a category that's clearly over budget**

- **Cause**: `SmallCategoryGate.shouldSuppressPush` returned `true` — target < 30 JOD or < 5% of total. Confirmed by reading `SmallCategoryGate.kt`.
- **Solution**: Increase the category target above 30 JOD, or accept that small categories don't alert. There's no override.
- **Location**: [BudgetAlertCoordinator.kt:48](../app/src/main/java/com/anasexpenses/budget/alerts/BudgetAlertCoordinator.kt) and `domain/alerts/SmallCategoryGate.kt`

---

**Issue: the same threshold alert won't re-fire after I dismiss it**

- **Cause**: Idempotency is intentional. Line 59 / line 110 check `alertEventDao.countFor(...) > 0` — once an event row exists for `(categoryId, month, thresholdType)`, that tier won't fire again until the row is removed.
- **Solution**: Delete the `AlertEventEntity` row (currently no UI for this; would require a debug action or a SQL delete via `adb shell run-as com.anasexpenses.budget`).
- **Location**: [BudgetAlertCoordinator.kt:59,110](../app/src/main/java/com/anasexpenses/budget/alerts/BudgetAlertCoordinator.kt)

---

**Issue: predictive alert never fires for last month, even when totally blown**

- **Cause**: Line 90 explicitly returns when the requested month isn't the current labeled cycle month.
- **Solution**: Working as designed — predictive only makes sense for the in-flight month.
- **Location**: [BudgetAlertCoordinator.kt:90](../app/src/main/java/com/anasexpenses/budget/alerts/BudgetAlertCoordinator.kt)

---

**Issue: occasional `SQLiteConstraintException` from `AlertEventDao.insert` under concurrent load**

- **Cause**: `OnConflictStrategy.ABORT` on the unique `(categoryId, month, thresholdType)` index. Two coroutines that both pass the `countFor` pre-check before either inserts will collide; the loser throws.
- **Solution**: The exception currently propagates. If this becomes observable in production, switch the `@Insert` strategy to `IGNORE`, or wrap inserts in a try/catch that swallows `SQLiteConstraintException`. For single-user offline use, this race is theoretical.
- **Location**: `data/local/dao/AlertEventDao.kt` (`@Insert(onConflict = OnConflictStrategy.ABORT)`).

---

### Logging

The coordinator itself has **no log statements**. There is no observability inside this class beyond what callers and the notification helper print. The only signals are:

- New rows in `alert_events` table (inspect via `adb shell run-as com.anasexpenses.budget sqlite3 databases/budget.db "SELECT * FROM alert_events ORDER BY id DESC LIMIT 10"`)
- Notifications visible in Android's notification shade
- `BudgetLog.v` lines from upstream callers (e.g., `SmsTransactionReceiver`)

If you need finer-grained tracing, add `BudgetLog.v` calls at lines 30, 31, 47, 48, 58, 59, 109, 110.

---

## Key Takeaways

1. **One public method, two private evaluators.** `refreshAlerts` is the only entry point; it sequentially runs threshold evaluation then predictive evaluation. Keep new alert logic inside one of these helpers — don't expose more public surface.
2. **Idempotency is enforced at the database**, not in this class. The unique `(categoryId, month, thresholdType)` index on `AlertEventEntity` is what prevents duplicate notifications across re-evaluations and concurrent callers.
3. **Threshold tiers (T70/T85/T100) and predictive (≥110%) are independent.** Each tier is its own `AlertEventEntity` row with its own `thresholdType`. Crossing 100% does not automatically suppress the 85% record.
4. **Only the top 5 categories by target are considered.** If a category isn't in the top 5, it gets no alerts. This is a deliberate noise-reduction choice from the PRD.
5. **Small-category suppression is hard-coded** at 30 JOD or 5% of total budget. There's no per-user override.
6. **Predictive alerts only fire for the current labeled cycle month** (line 90). Past/future months silently skip predictive evaluation.
7. **The class is stateless and safe to call from anywhere.** All 11 known call sites just invoke `refreshAlerts(month)` and forget — no return value, no error handling needed beyond what callers already do.

---

## Next Steps for Learning

### Related Components

- **[PredictiveEvaluator](../app/src/main/java/com/anasexpenses/budget/domain/alerts/PredictiveEvaluator.kt)** — pure-Kotlin object that computes the linear projection and 110% threshold. Tiny (~13 lines); test coverage in `app/src/test/.../PredictiveEvaluatorTest.kt`.
- **[SmallCategoryGate](../app/src/main/java/com/anasexpenses/budget/domain/alerts/SmallCategoryGate.kt)** — pure-Kotlin object encoding the 30 JOD / 5% suppression rule. Worth reading before tuning alert sensitivity.
- **[AlertEventEntity](../app/src/main/java/com/anasexpenses/budget/data/local/entity/AlertEventEntity.kt)** + `AlertEventDao` — the schema and unique index that make this whole class idempotent.
- **[BudgetNotificationHelper](../app/src/main/java/com/anasexpenses/budget/notifications/BudgetNotificationHelper.kt)** — actually posts the notifications. Read this if a notification looks visually wrong (style, channel, content intent).
- **[BudgetCycle](../app/src/main/java/com/anasexpenses/budget/domain/time/BudgetCycle.kt)** — labeled month / cycle-day computations. Subtle: a transaction on the calendar 24th can belong to the labeled month *starting* on the 25th of the prior calendar month.
- **[TransactionRepository](../app/src/main/java/com/anasexpenses/budget/data/TransactionRepository.kt)** — the largest caller (6 invocations). Worth reading to understand which mutations trigger alerts.

### Common Questions

**Q: Why isn't the threshold list `100, 85, 70` evaluated in *ascending* order so the user gets the *first* tier they cross?**
A: Spend can re-cross thresholds (refunds, deletions). Each tier is recorded independently so that, e.g., crossing 100% doesn't shadow the historical 85% event. Ordering inside the loop doesn't affect correctness because each tier has its own `countFor` guard.

**Q: Where does the "70/85/100" come from? Is it configurable?**
A: Hard-coded at lines 53–55. Not configurable in the current build. Changing it would require editing the `tiers` list and (probably) updating notification copy.

**Q: Can multiple categories' alerts collapse into a single digest?**
A: Yes — `evaluateThresholds` collects all firings for the call into `pendingAlerts` and uses a digest if there are 2+. `evaluatePredictive` does *not* collapse — each predictive alert posts independently.

**Q: What if `notifications.showBudgetAlert(...)` throws (e.g., notification permission denied)?**
A: Exception would propagate out of `refreshAlerts`. Callers either ignore it (workers wrap in try/catch) or it surfaces in the parent coroutine. The DB row in `alert_events` is *already inserted* by that point, so the alert is recorded as "fired" even if it never reached the user. This is an asymmetry worth being aware of when debugging.

**Q: How is "current cycle month" computed?**
A: `BudgetCycle.labeledYearMonthForDate(LocalDate.now(), cycleStartDay)` (line 90). It accounts for cycles that don't start on day 1.

---

*Last Updated: 2026-05-21*

> **Note on diagrams**: Mermaid CLI (`mmdc`) was not installed when this document was generated. Paste the diagrams above into the [Mermaid Live Editor](https://mermaid.live) to render them, or install `mmdc` and re-run the documentation generator.
