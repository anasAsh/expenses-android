# Changelog

All notable changes to the app are tracked here. Format loosely follows [Keep a Changelog](https://keepachangelog.com/) and [SemVer](https://semver.org/).

## [Unreleased]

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
