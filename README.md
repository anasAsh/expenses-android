# Anas Expenses

Android budget tracker (spec: [Budget_Tracker_PRD.md](Budget_Tracker_PRD.md), architecture: [ARCHITECTURE.md](ARCHITECTURE.md), contributor/agent notes: [CLAUDE.md](CLAUDE.md), release history: [CHANGELOG.md](CHANGELOG.md)).

## Concepts

- **Cycle** — a user-defined budget period with explicit `start_epoch_day` and `end_epoch_day`. Categories and budget targets belong to a cycle. Cycles never overlap; starting a new one auto-closes the previous at `newStart − 1`. There is no "calendar month" / "cycle start day" anymore.
- **Categories** — bound to a cycle. The Home **Copy from last cycle** action seeds the current cycle from the immediately-preceding one and re-links any in-cycle transactions by name.
- **Transactions** — keyed by `date_epoch_day`; the cycle they belong to is resolved at query time from the date.

## Cycle UX entry points

- **Settings → Active cycle** shows the open cycle and a **Start a new cycle** dialog (pick start + end dates).
- **Home → cycle label** opens the cycle picker. Each row has a pencil icon to **edit** start/end (or delete the cycle when more than one exists).

## Build

1. Install **JDK 17** and **Android SDK** (Android Studio bundles both).
2. Create `local.properties` with `sdk.dir=/path/to/Android/sdk`.
3. From the repo root: `./gradlew :app:assembleDebug`
4. Open the `app` module in Android Studio to run on a device or emulator.

## CI

- **[android.yml](.github/workflows/android.yml)** — on push/PR to `main` or `master`: `assembleDebug` + `testDebugUnitTest` (no artifact upload).
- **[apk-test-build.yml](.github/workflows/apk-test-build.yml)** — manual **Build debug APK (testing)** workflow or push a `v*` tag; uploads **`app-debug-apk`** (retention ~21 days).

SMS-related features require a device/emulator with runtime SMS permission. If JDK/SDK are missing locally, use the workflows above or Android Studio to verify builds.
