# Changelog

All notable changes to the app are tracked here. Format loosely follows [Keep a Changelog](https://keepachangelog.com/) and [SemVer](https://semver.org/).

## [Unreleased]

### Added
- **Talabat notification capture (debug).** With notification access granted, the app saves the title and text of Talabat app notifications to a capped on-device file and lists them under Settings, to find out whether order notifications name the store. Nothing else is read and nothing leaves the phone.

### Changed
- **Visual refresh ("clean and airy").** White cards on a soft grey background, a brighter primary blue, and a stable accent colour per category. Home is rebuilt around one large "spent" figure with a progress bar, a one-line needs-review banner, and a segmented "Where it goes" breakdown that includes unassigned spend. Transactions are grouped into one card per day with compact rows (merchant, category, time). Categories, Settings, the edit sheet and the buttons follow the same style.
- **Typography.** Text uses the device's own font; amounts use tabular figures and thousands separators instead of a monospaced face. The bundled IBM Plex fonts are removed (about 2 MB).
- **Transaction date is picked from a calendar** instead of typed, and amount fields open the numeric keyboard.
- Settings actions report their result in a snackbar. The burn-down sparkline and donut chart are removed from Home.
- **Accounts are switched off** behind `FeatureFlags.ACCOUNTS_ENABLED`. The Accounts tab, the account field on transactions and card linking are hidden; the tables and existing data are untouched. SMS rows are no longer held in needs-review because their card isn't linked, and rows that were held only for that reason are released on the next launch. ATM withdrawal SMS are ingested as ordinary spend instead of a transfer to Cash.
- **Starting a new cycle copies the previous cycle's categories** into it, so the new cycle no longer opens with no budget.
- Budget alert text uses the same three-decimal amounts as the rest of the app.

### Fixed
- **Tapping a budget notification crashed the app.** Deep links are now handled once the navigation graph exists, for cold starts, a running app, and a process restored from the background.
- **Database export and the daily backup could miss recent transactions.** The WAL checkpoint before the copy never actually ran.
- **All Arabic merchant names shared one category rule.** Names without Latin letters now get their own token; existing rows are re-tokenised on launch and the catch-all `unknown` rule is removed and can no longer be created.
- **Inbox import duplicated and misdated Click payments.** SMS with no timestamp in the body are now dated from the message's own sent time, both live and on import.
- Needs-review rows showed "Converted from a foreign currency" for JOD transactions.
- "Unassigned spend" on Home counted transfers; the "Where it goes" donut included categories excluded from spend.
- Two categories with the same name could be created from the Add category dialog.
- Amounts above 1,000,000 JOD are rejected on manual entry and edit.
- Blank band at the top of every tab (system-bar inset applied twice); the last list row could not scroll clear of the add button.
- The first-launch tip appeared behind the notification permission prompt and timed out unseen; it now waits and sits above the add button.

## [0.3.0] — 2026-06-04

### Added
- **Accounts feature.** A new fourth tab in the bottom nav (Home / Categories / Accounts / Settings) lets you create accounts with a kind chip (**Bank**, **Card**, **Cash**), an optional opening balance, and any number of 4-digit identifiers (card last4 or bank-account suffix). SMS auto-resolves to the account whose identifier matches.
- **Merchant-history fallback for unmapped identifiers.** When an SMS arrives with a card last4 we haven't seen before, but the merchant has previously been bucketed to an account, the new row auto-resolves to that same account instead of landing in needs-review.
- **Identifier suggestions on the edit screen.** Below the "Add identifier" input we surface 4-digit suffixes seen in your SMS history but not yet linked to any account, frequency-ordered, as tap-to-fill chips. Identifiers can also be added during account creation (queued and persisted on save).
- **Transfer routing for ATM withdrawals.** The Arabic "حركة سحب" withdrawal SMS now parses as a single row with two account legs (`account_id` = bank, `transfer_account_id` = Cash). Category rollups exclude transfers; both accounts' balance lines reflect the move.
- **Per-account transactions filter.** Tapping an account opens a transactions list filtered to that account across the visible cycle.
- **Unified transaction edit screen.** Tapping any transaction row anywhere in the app opens the same full edit sheet (previously the Transactions list opened a smaller inline assign-category dialog). Category, account, "remember this card" mapping, and "apply to N siblings this cycle" controls all live there now.
- **JaCoCo coverage report + ratchet in CI.** `:app:jacocoTestReport` produces HTML + XML; `scripts/coverage-ratchet.sh` enforces no-regression against `coverage-baseline.txt` on every PR.

### Changed
- **Home shows transactions, not categories.** Categories moved to the new Categories tab. Home keeps the cycle picker, bento tiles, burn-down summary, manual-entry FAB, and now the cycle's transaction list grouped by day.
- **Bottom nav grows to four tabs.** "Transactions" tab is repurposed as "Categories"; the regular Transactions list is reachable as a sub-route from the needs-review tile, category tap, or account tap.
- **Multipart Arabic SMS now parse.** `SmsIntentReader` concatenates all PDUs from one broadcast into a single logical body before parsing. Previously each fragment was tried independently and long Arabic messages (≥70 chars in UCS-2) never matched.

### Fixed
- **Needs-review filter** on the Transactions screen now includes uncategorized rows (matches the home tile's count) and excludes transfer rows (which legitimately have no category).
- Tapping the Needs Review tile on Home no longer opens an empty list when the count is driven by uncategorized rows.

### Tests
- 230 new tests (266 total, was 36). Coverage 10.8% → 47.8% line. Robolectric-backed repository, DAO, migration, alerts, worker, and SMS-pipeline tests landed; pure-domain helpers (`BudgetRollup`, `DedupHash`, `DedupMatcher`, `ManualLineParser`, `SmallCategoryGate`, `PredictiveEvaluator` edges) gap-filled.

### Migration
- Room DB v2 → v3 via `Migration2to3`: adds `accounts` and `account_identifiers` tables, adds `account_id` + `transfer_account_id` columns to `transactions`, seeds a single "Cash" account (kind=CASH). Existing data preserved.

## [0.2.0] — 2026-05-28

### Changed
- **Replaced calendar months with user-defined cycles.** A cycle is a row with explicit `start_epoch_day` and `end_epoch_day`; categories and alerts now belong to a cycle, not a `YYYY-MM` string. The "Budget month starts on" setting is removed.
- Home now labels the period as `MMM d → MMM d` and auto-anchors to the cycle that contains today on launch. The picker lists all cycles in reverse-chronological order with an "Active" pill on whichever cycle contains today.
- "Spent this month" → "Spent this cycle"; section renamed from "Categories at risk" to "Your categories"; "Copy from last month" → "Copy from last cycle".

### Added
- **Settings → Active cycle** section with a **Start a new cycle** action. The dialog accepts both a **start date** and an **end date**; starting a new cycle auto-closes the previous one at `start − 1` so the timeline stays contiguous and non-overlapping.
- **Edit cycle** affordance on Home: tap the cycle label → pencil icon next to any cycle row → adjust start/end or **delete** the cycle (refused when only one cycle exists).
- "Copy from last cycle" empty-state and picker action on Home, with a destructive-replace confirmation when the target cycle already has categories. Re-links transactions by category name within the cycle's date range.
- Inline reason text on each `needs-review` transaction row (foreign-currency conversion vs. low parser confidence).
- Needs Review tile is now wired and opens the Transactions list pre-filtered to needs-review.

### Fixed
- Saving edits to a `NEEDS_REVIEW` row now promotes it to `AUTO` (or `MANUAL` for manual entries) instead of leaving it stuck in review.
- Tapping **Home** while on a needs-review-filtered Transactions list correctly returns to Home, and the Transactions tab stays highlighted while there.
- Home's **Needs Review** tile now counts only the selected cycle instead of every cycle ever ingested.
- **Copy from last cycle** now repairs stale category links — transactions inside the target cycle whose `category_id` still pointed at the source cycle's row (left there by an auto-cat rule) are re-linked to the matching name in the target cycle.

### Removed
- Auto-rollover at midnight (`RolloverAlarmReceiver`) and the implicit `rolloverFromPreviousMonth` invocation on month switch. Categories are only created via onboarding seeds, manual add, or the explicit Copy action.
- The legacy "Budget month starts on (1–28)" picker.

### Migration
- Room DB v2 migration `Migration1to2` builds a `cycles` row for each distinct legacy `categories.month` using the saved `budget_cycle_start_day`, then rewrites both `categories` and `alert_events` to point at `cycle_id` and drops the `month` column. Transactions are unchanged (they're keyed by `date_epoch_day`).

## [0.1.0] — initial

- Bank SMS ingestion (Arab Bank, Click) → Room with dedup, currency conversion to JOD.
- Budget categories with monthly targets, 70/85/100% threshold + predictive alerts.
- Onboarding flow with default category seeds and merchant rule seeds.
- Daily SAF-based DB backup (opt-in).
- Bottom-nav shell: Home, Transactions, Settings.
