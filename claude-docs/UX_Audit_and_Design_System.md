# anasExpenses — UI/UX Audit + New Design System

> Generated: 2026-05-21
> Scope: Compose UI under `app/src/main/java/com/anasexpenses/budget/ui/`
> Goals: replace today's monotone-green light-only theme with a calm, trustworthy, dark-first finance UI; introduce a real component library; harden RTL + accessibility; lay out a phased migration

## Table of Contents

1. [Audit of Current UI](#1-audit-of-current-ui)
2. [Design System](#2-design-system)
3. [Screen Redesigns](#3-screen-redesigns)
4. [Implementation Plan](#4-implementation-plan)
5. [Migration Plan (Phased)](#5-migration-plan-phased)
6. [Pre-Delivery Checklist](#6-pre-delivery-checklist)

---

## 1. Audit of Current UI

### 1.1 Theme & tokens — what exists today

**File**: [Theme.kt](../app/src/main/java/com/anasexpenses/budget/ui/theme/Theme.kt) — single file, light-only

- `LightColors` only — no `darkColorScheme()`, no Material You / dynamic color.
- Seed palette is monotone green: primary `#1B5E20` and secondary/tertiary both `#4CAF50`. A finance app needs at least **trust + caution + danger + neutral surfaces** as distinct hues. Today there's no tonal differentiation between informational and warning UI.
- No `Typography` or `Shapes` overrides — Compose falls back to Material 3 defaults (Roboto). No custom font family for Latin or Arabic.
- `MaterialTheme(colorScheme = LightColors, content = content)` — correct shape, but no typography/shape parameters supplied.

### 1.2 Screen inventory (current)

| Feature | File | Composable | Purpose |
|---------|------|-----------|---------|
| Root | [MainActivity.kt](../app/src/main/java/com/anasexpenses/budget/MainActivity.kt) | `BudgetAppEntry`, `BudgetRootScaffold` | Loading → onboarding gate → bottom-nav shell |
| Home | [ui/home/HomeScreen.kt](../app/src/main/java/com/anasexpenses/budget/ui/home/HomeScreen.kt) | `HomeScreen` | Month rollup, category cards with linear progress, inline add/edit/delete |
| Transactions | [ui/transactions/TransactionsScreen.kt](../app/src/main/java/com/anasexpenses/budget/ui/transactions/TransactionsScreen.kt) | `TransactionsScreen` | List + filter + assign category |
| Tx edit | [ui/transactions/TransactionEditScreen.kt](../app/src/main/java/com/anasexpenses/budget/ui/transactions/TransactionEditScreen.kt) | `TransactionEditScreen` | Edit merchant/amount/category/date |
| Category edit | [ui/category/CategoryEditScreen.kt](../app/src/main/java/com/anasexpenses/budget/ui/category/CategoryEditScreen.kt) | `CategoryEditScreen` | Create/edit a category |
| Settings | [ui/settings/SettingsScreen.kt](../app/src/main/java/com/anasexpenses/budget/ui/settings/SettingsScreen.kt) | `SettingsScreen` | Cycle day, SMS, backup folder, export |
| Onboarding | [ui/onboarding/OnboardingScreen.kt](../app/src/main/java/com/anasexpenses/budget/ui/onboarding/OnboardingScreen.kt) | `OnboardingScreen` | Welcome + permission ask |
| First-launch tour | [ui/tour/FirstLaunchTourDialog.kt](../app/src/main/java/com/anasexpenses/budget/ui/tour/FirstLaunchTourDialog.kt) | `FirstLaunchTourOverlay` | 5-step intro modal |
| SMS banner | [ui/permissions/SmsBankPermissionBanner.kt](../app/src/main/java/com/anasexpenses/budget/ui/permissions/SmsBankPermissionBanner.kt) | `SmsBankPermissionBanner` | Inline grant card |
| Notif effect | `ui/permissions/PostNotificationsPermissionEffect.kt` | `PostNotificationsPermissionEffect` | One-shot runtime-permission ask |

**Empty / dead code**: `ui/screens/` directory exists but is empty.

### 1.3 Common components

**There is no shared component library.** Reusable shapes live inlined in feature screens:
- `CategoryCard` and `CategoryRowSwitch` inside `HomeScreen.kt`
- `CategoryDropdownField` and `TransactionRow` inside `TransactionsScreen.kt`

Consequence: card padding, list-item height, and badge styling drift between screens; visual fixes have to be made multiple times.

### 1.4 Bottom nav / scaffold

- `Scaffold { bottomBar = NavigationBar { ... } }` with **3 items**: Home / Transactions / Settings.
- All three icons set `contentDescription = null` — **broken for TalkBack** (the icons are decorative *visually* but they're the only label-bearing element when the label text is offscreen on accessibility scaling).
- FABs are per-screen (Home + Transactions). No top app bar on Home/Settings; `CenterAlignedTopAppBar` on detail screens.

### 1.5 Accessibility issues

| # | Issue | Where | Severity |
|---|-------|-------|----------|
| 1 | `contentDescription = null` on bottom-nav icons (Home/Transactions/Settings) | `MainActivity.kt` | High — TalkBack |
| 2 | `contentDescription = null` on dropdown chevron | `TransactionsScreen.kt` | Medium |
| 3 | No dark mode → users on AMOLED devices, low-light, or system dark mode get a forced light theme | `Theme.kt` | High |
| 4 | No support for `prefers-reduced-motion` analogue (Android animations toggle) | global | Medium |
| 5 | No font-scaling test pass — long Arabic strings + 200% font scale not verified | global | Medium |

Strengths to preserve:
- IconButtons use the Material 3 default 48-dp touch target.
- 99% of UI strings flow through `stringResource(R.string.*)` — `values/` and `values-ar/` exist and are comprehensive.
- No hardcoded `Color.Black`/`Color.White` and no inline `Color(0xFFFF5722)`-style hex in screens (palette is already routed through `MaterialTheme.colorScheme`).

### 1.6 RTL

- Manifest sets `android:supportsRtl="true"` ✓.
- Padding modifiers consistently use `start` / `end` (no `left` / `right`).
- Arabic translations exist in `values-ar/strings.xml`.
- **No `LayoutDirection` overrides anywhere** — Compose mirrors automatically. This is correct; just needs explicit visual QA on charts and date pickers (LTR digits inside an RTL row often need `LocalLayoutDirection provides LayoutDirection.Ltr` for the numeric span).

### 1.7 Spacing scale

Mostly 4 / 8 / 16 dp, with **stray 12 dp** values (`Arrangement.spacedBy(12.dp)` on the Home `LazyColumn`). Not catastrophic but breaks rhythm.

### 1.8 Charts / data viz

- Home shows per-category `LinearProgressIndicator` only.
- Color of the bar/card is hand-mixed in `categoryCardContainerColor(row)` — green → red gradient as `spent / target` increases. No legend, no axis, no trend.
- No month-over-month, no spend-distribution donut, no daily burn-down. The most informative chart in a budget app — the predictive line — is invisible despite the engine existing in `PredictiveEvaluator`.

### 1.9 Forms, dialogs, snackbar, empty/loading

- All `OutlinedTextField` uses visible labels + `supportingText` for errors. ✓
- `AlertDialog` is the only modal pattern. No `ModalBottomSheet`. For mobile add/edit flows, bottom sheets are typically a better fit (cheaper to dismiss, larger one-thumb target).
- `snackbarHostState` is wired in `TransactionsScreen` but **no code ever shows a snackbar** — pure dead infrastructure.
- Empty states are inline ("No categories yet"), no icon, no illustration, no clear primary action separation.
- Loading state is a single `CircularProgressIndicator()` at the root — no skeletons.

### 1.10 Composition root / system bars

- `enableEdgeToEdge()` is called.
- No explicit `WindowCompat.setDecorFitsSystemWindows(window, false)` and no manual status-bar color — relies on Material 3 + edge-to-edge defaults. On dark Android 12+ devices the status bar tints fine; on light devices the icons can become invisible against a light surface. Worth testing.

---

## 2. Design System

### 2.1 Visual style — chosen direction

**Bento Grid + Calm Minimalism, dark-first with a paired light theme.**

Why:
- **Bento grid** (multi-tile single-screen dashboard) gives a budget app a single glanceable summary instead of a long scroll. Cards become the primary spatial unit; the rest of the system (typography, spacing, elevation) supports them.
- **Calm minimalism** keeps numerical information legible and reduces the "anxiety surface" of a finance app — restrained palette, generous whitespace, weight-driven hierarchy rather than color-driven.
- **Dark-first** because (a) AMOLED is power-efficient on Android phones, (b) most personal-finance checking happens in low-light contexts (evening, commute), and (c) the existing app is light-only — adding dark first forces every token to be theme-routable, which fixes today's "is the green token a brand color or a 'good' status?" ambiguity.
- We pair light because brand consistency requires both modes; we'll design tokens together, not invert dark from light.

The first-pass recommendation from the design intelligence database suggested cyberpunk fonts (Orbitron + JetBrains Mono) and dark-only. **Both were rejected**: a calm finance app should feel like a quiet bank statement, not a hacker terminal, and the user explicitly asked for light + dark with full RTL. We're using IBM Plex Sans (the "Financial Trust" pairing, designed for tabular data) plus its Arabic sibling.

### 2.2 Color palette

#### Semantic tokens

| Token | Light | Dark | Usage |
|-------|-------|------|-------|
| `primary` | `#0F4C81` (Petrol Blue 700) | `#7FB3E3` (Petrol Blue 200) | Brand actions, primary buttons, active nav |
| `onPrimary` | `#FFFFFF` | `#0B2540` | Text/icons on primary |
| `primaryContainer` | `#D6E5F4` | `#163A60` | Primary tonal containers |
| `onPrimaryContainer` | `#0B2540` | `#D6E5F4` | Text on primary container |
| `secondary` | `#5C6B73` (Slate 600) | `#A3B0B8` | Subtle accent, dividers-with-emphasis |
| `onSecondary` | `#FFFFFF` | `#16202A` | Text on secondary |
| `tertiary` | `#9A6B00` (Amber 700) | `#FFC964` | Caution / approaching limit |
| `onTertiary` | `#FFFFFF` | `#3A2700` | Text on tertiary |
| `error` | `#B3261E` | `#FFB4AB` | Over-budget / destructive |
| `onError` | `#FFFFFF` | `#690005` | Text on error |
| `success` | `#1F7A4D` (Currency Green) | `#7FD0A1` | Refunds, positive deltas, "on pace" pill |
| `onSuccess` | `#FFFFFF` | `#063822` | Text on success |
| `background` | `#F7F8FA` (Cool White) | `#0E1116` (Near-black, not pure) | App background |
| `onBackground` | `#16202A` | `#E6EAEF` | Body text default |
| `surface` | `#FFFFFF` | `#161A22` (Bento card surface) | Cards, sheets |
| `onSurface` | `#16202A` | `#E6EAEF` | Body on cards |
| `surfaceVariant` | `#EEF1F5` | `#1E232C` | Elevated/secondary cards, disabled fills |
| `onSurfaceVariant` | `#5C6B73` | `#A3B0B8` | Captions, supporting text |
| `outline` | `#D2D7DE` | `#2A2F38` | Card borders, dividers |
| `outlineVariant` | `#E6E9EE` | `#1F242C` | Soft separators |
| `scrim` | `#000000` @ 40% | `#000000` @ 60% | Modal overlay |

**Rationale**:
- **Petrol blue** primary (not bank navy, not "Material default purple") signals trust without copying any specific bank brand.
- **Amber** tertiary instead of yellow — better contrast on both themes, used *only* for "approaching limit" predictive states. Never for primary actions.
- **Currency green** (`#1F7A4D`) is reserved for **positive money events** (refunds, under budget) — not used for the brand. This severs today's confusion where "primary green" and "good-status green" were the same token.
- **Background ≠ pure black** in dark mode (`#0E1116`). Pure black against AMOLED `#000` cards causes "smearing" during scroll and makes elevation invisible.

**AA contrast verification (text on background):**

| Pair (light) | Ratio | WCAG |
|--------------|-------|------|
| `onBackground` (`#16202A`) on `background` (`#F7F8FA`) | 14.7:1 | AAA |
| `onSurfaceVariant` (`#5C6B73`) on `surface` (`#FFFFFF`) | 5.4:1 | AA |
| `onPrimary` (`#FFFFFF`) on `primary` (`#0F4C81`) | 8.5:1 | AAA |
| `error` (`#B3261E`) on `surface` (`#FFFFFF`) | 5.9:1 | AA |

| Pair (dark) | Ratio | WCAG |
|-------------|-------|------|
| `onBackground` (`#E6EAEF`) on `background` (`#0E1116`) | 13.4:1 | AAA |
| `onSurfaceVariant` (`#A3B0B8`) on `surface` (`#161A22`) | 7.2:1 | AAA |
| `primary` (`#7FB3E3`) on `background` (`#0E1116`) | 8.7:1 | AAA |
| `tertiary` (`#FFC964`) on `surface` (`#161A22`) | 9.8:1 | AAA |

### 2.3 Typography

**Pairing**: IBM Plex Sans (Latin) + **IBM Plex Sans Arabic** (Arabic). Same family across scripts → consistent x-height and rhythm. Both are Google Fonts and ship with full weight ranges. IBM Plex was designed for data-heavy interfaces and has tabular figures.

We also include **IBM Plex Mono** for the *amount* style only — tabular amounts in lists and rollups need monospaced figures so columns align as the value updates.

| Role | Family | Size (sp) | Weight | Line-height | Letter-spacing | Usage |
|------|--------|-----------|--------|-------------|----------------|-------|
| `displayLarge` | Plex Sans | 48 | 700 | 56 | -0.5 | Onboarding headline |
| `displayMedium` | Plex Sans | 36 | 700 | 44 | -0.25 | Empty-state title |
| `headlineLarge` | Plex Sans | 28 | 600 | 36 | 0 | Home month rollup amount |
| `headlineSmall` | Plex Sans | 22 | 600 | 28 | 0 | Top app bar title |
| `titleLarge` | Plex Sans | 18 | 600 | 24 | 0 | Card titles |
| `titleMedium` | Plex Sans | 16 | 500 | 22 | 0.1 | List item primary text |
| `bodyLarge` | Plex Sans | 16 | 400 | 24 | 0 | Default body |
| `bodyMedium` | Plex Sans | 14 | 400 | 20 | 0.1 | Secondary text |
| `labelLarge` | Plex Sans | 14 | 500 | 20 | 0.5 | Buttons, chips |
| `labelMedium` | Plex Sans | 12 | 500 | 16 | 0.5 | Captions |
| **`amountLarge`** (custom) | **Plex Mono** | 28 | 600 | 36 | -0.5 | Home rollup amount, edit screen total |
| **`amountMedium`** (custom) | **Plex Mono** | 16 | 500 | 22 | 0 | Transaction list amount |
| **`amountSmall`** (custom) | **Plex Mono** | 14 | 500 | 20 | 0 | Category card spent / target |

Sizes never below 12 sp. Body never below 14 sp. All amounts use mono → digits never reflow when, say, `190.000 → 200.000` JOD ticks across.

### 2.4 Spacing scale

Strict 4-dp grid:

```
xs  =  4 dp   sm  =  8 dp   md  = 12 dp
lg  = 16 dp   xl  = 24 dp   2xl = 32 dp   3xl = 48 dp
```

The current 12 dp outlier becomes the canonical `md` slot (between list rows and inside compact cards). Card internal padding is `lg` (16 dp); page horizontal gutters are `lg`; section spacing is `xl` (24 dp); top-of-page above fold is `2xl` (32 dp).

### 2.5 Elevation / shadow scale

Material 3 tonal elevation, capped at 4 levels:

| Level | Light shadow | Dark tonal | Usage |
|-------|--------------|------------|-------|
| 0 | none | none | App background, in-page cards on a tinted surface |
| 1 | `0 1 2 rgba(16,24,32,0.06)` | `surface @ +2%` | Default bento cards |
| 2 | `0 4 8 rgba(16,24,32,0.08)` | `surface @ +5%` | Bottom nav, floating sheets |
| 3 | `0 8 16 rgba(16,24,32,0.10)` | `surface @ +8%` | FAB, dialogs |

Rule: never raise elevation to "convey importance" — use **size** and **color** for hierarchy. Elevation is only for "this surface lifts above the page".

### 2.6 Shape scale

Single rounded-rectangle scale, no chamfered corners (avoid the cyberpunk default):

```
ShapeXs  = 6.dp   (chips, small buttons)
ShapeSm  = 10.dp  (input fields)
ShapeMd  = 16.dp  (cards, bottom sheets — the bento radius)
ShapeLg  = 24.dp  (FAB, dialog containers)
ShapeXl  = 28.dp  (full-screen sheets if introduced)
```

The 16-dp card radius is the visual signature of the bento layout. Inputs use 10 to read as "writable" (less round than display surfaces).

### 2.7 Component specs

#### Buttons

| Variant | Bg / Border | Text color | Min height | Radius | Use |
|---------|-------------|-----------|-----------|--------|-----|
| Filled (primary) | `primary` | `onPrimary` | 48 dp | `ShapeXs` | One per screen |
| Tonal | `primaryContainer` | `onPrimaryContainer` | 48 dp | `ShapeXs` | Secondary affirmative |
| Outlined | transparent + 1.5dp `outline` | `onSurface` | 48 dp | `ShapeXs` | Tertiary, "Skip" |
| Text | transparent | `primary` | 40 dp | none | In-row affordances |
| Destructive | `error` | `onError` | 48 dp | `ShapeXs` | Delete |

Pressed: scale 0.98 + state-layer overlay 8%. Disabled: opacity 0.38, no state layer.

#### Cards (bento tile)

- Surface: `surface`. Border: 1 dp `outlineVariant` in light, none in dark. Radius: `ShapeMd` (16). Padding: `lg` (16 dp). Elevation: 1.
- Pressed (if interactive): scale 0.99 + state-layer 4%. Hold for 150 ms before showing the press to avoid jitter on scroll.

#### List items (transaction row)

- Height: 64 dp minimum. Padding: 16 dp horizontal, 12 dp vertical.
- Layout (LTR): leading 40-dp circular merchant avatar (initials in `primaryContainer`) → primary text (merchant) `titleMedium` + secondary text (date/category) `bodyMedium onSurfaceVariant` → trailing amount `amountMedium`.
- Status pill (12 dp tall, `labelMedium`) right-aligned under amount when `status = NEEDS_REVIEW` — uses `tertiaryContainer`.
- RTL: row reverses; the amount stays on the *trailing* edge (which becomes the left side in RTL). Mono digits keep LTR direction inside their span.

#### FAB

- Extended FAB on Home: leading `+` icon, label "Add" (or `إضافة`). Size: 56 dp tall. Radius: `ShapeLg`. Surface: `primary`. Elevation: 3.
- Hidden when scrolling down, shown when scrolling up (Compose `LazyListState.firstVisibleItemScrollOffset` heuristic).

#### Bottom nav

- Height 80 dp (Material 3 `NavigationBar`).
- 3 items: Home / Transactions / Settings. Active item: filled icon + `primary` color + visible text label. Inactive: outline icon + `onSurfaceVariant`. Active indicator pill: 32-dp tall × 64-dp wide rounded rect in `secondaryContainer`.
- **All three icons get a non-null `contentDescription`** (e.g., `stringResource(R.string.nav_home)`).

#### Input fields

- `OutlinedTextField`. Border: `outline` 1 dp; focused border `primary` 2 dp. Radius: `ShapeSm`. Min height 56 dp. Always-visible label that floats. `supportingText` is reserved for helper or error — never empty space.
- Currency input uses `keyboardType = KeyboardType.Decimal`, prefix "JOD" rendered as a leading static label inside the field.

#### Dialogs

- Material 3 `AlertDialog` for confirm/cancel only. Radius `ShapeLg` (24).
- For add/edit flows (currently `AlertDialog`): migrate to `ModalBottomSheet` — sheet handle, drag-to-dismiss, full keyboard available without resizing the dialog.

#### Snackbars

- Bottom sheet host on every screen. Use for **only** these events: backup-folder picked, transaction deleted (with Undo action), category seeded, alert event re-armed. Auto-dismiss 4 s. Action button never destructive.

#### Charts (new)

- **Sparkline** (daily burn-down) on Home: 1-dp stroke `primary`, area fill `primary @ 12%`, today's point as a 4-dp filled dot. Hand-rolled with `Canvas`.
- **Predictive line** overlaid on the same sparkline: dashed `tertiary` stroke; meets the y-axis at projected month-end spend. Invisible if `projected < 0.7 × target` (no need to alarm).
- **Donut** (category share) on the bento "Where it goes" tile: max 5 slices + "Other"; outline-only segments in dark mode (1.5-dp arc, no fill) with the selected slice filled to `primaryContainer`. Solid in light mode.
- All charts include a `contentDescription` summarizing the trend ("Spent 190 of 200 JOD; on track to exceed by 10%."), and a tabular text fallback opened from a "Show numbers" overflow.

### 2.8 Motion

| Token | Duration | Easing | Use |
|-------|----------|--------|-----|
| `motion.short` | 150 ms | `FastOutSlowInEasing` | State changes, snackbar in/out |
| `motion.medium` | 250 ms | `FastOutSlowInEasing` | Card press, sheet slide |
| `motion.long` | 350 ms | `EaseOutCubic` | Screen transitions, FAB show/hide |

Exit timing always 60 % of enter. Stagger list items at 30 ms. Respect `Settings.Global.ANIMATOR_DURATION_SCALE = 0` (set animations to no-op when the user has reduced motion enabled in Developer Options or accessibility settings).

---

## 3. Screen Redesigns

ASCII annotated wireframes below; each section calls out the tokens, components, and accessibility behaviors.

### 3.1 Home — bento dashboard

```
┌────────────────────────────────────────────────┐  ← edge-to-edge, status-bar transparent
│  Hello, May 2026 ▾           ⚙                │     headlineSmall + chevron month switcher,
│  ──────────────────────────────────────────── │     IconButton settings → Settings tab
│                                                │
│  ┌──────────────────────────────────────────┐  │  ← bento tile #1 (full-width):
│  │ Spent this month                          │  │     SUMMARY
│  │ 412.500 / 800.000 JOD     [on pace pill] │  │     amountLarge, success-color pill
│  │ ▁▁▂▃▄▅▆▆▇█  ─ ─ ─ ─ projected           │  │     sparkline 64dp tall + dashed predictive
│  └──────────────────────────────────────────┘  │
│                                                │
│  ┌──────────────────┐  ┌──────────────────┐    │  ← bento row of two
│  │ Where it goes    │  │ Needs review     │    │     left: donut + 5 slice legend
│  │  ◐ Groceries 38% │  │ 3 transactions   │    │     right: counter + tap-to-open list
│  │  ● Transport 22% │  │  → 2 unknown FX  │    │
│  │  ● Dining   18%  │  │  → 1 low conf.   │    │
│  └──────────────────┘  └──────────────────┘    │
│                                                │
│  Categories at risk                            │  ← section label, titleMedium
│  ┌──────────────────────────────────────────┐  │
│  │ Groceries     190.000 / 200.000   95%  ⚠ │  │  ← list-style cards, tertiary trim if T85+
│  │ Dining         95.000 /  80.000  119%  ✕ │  │     ✕ uses error color, not red emoji
│  │ Transport      62.000 / 100.000   62%    │  │     no trim
│  └──────────────────────────────────────────┘  │
│                                                │
│  [SMS permission inline card if missing]       │  ← reuses today's banner, restyled
│                                                │
└────────────────────────────────────────────────┘
       │                                    [+]   ← extended FAB "Add", hidden on scroll-down
 ┌─────┴───────────┬───────────┬───────────┐
 │ ⌂ Home (active) │ ▤ History │ ⚙ Settings │   ← bottom nav with active pill, all labels visible
 └─────────────────┴───────────┴───────────┘
```

Notes:
- One primary CTA: the FAB. The header settings icon is secondary.
- Empty state for "Where it goes" (no transactions yet): swap donut for an illustration + "Send a test SMS or add manually".
- Accessibility: each tile is a single `Modifier.semantics(mergeDescendants = true)`. Tile content description: "Spent this month: 412 of 800 JOD. On pace.".

### 3.2 Transactions — list with filters

```
┌────────────────────────────────────────────────┐
│  ← History                              ⊕      │  ← top app bar with back; ⊕ = manual add
│                                                │
│  [ Search merchant…                       ]    │  ← OutlinedTextField, leading search icon
│                                                │
│  ┌─────┐ ┌──────────┐ ┌───────────┐            │  ← filter chips, scrollable horizontally
│  │ All │ │ Needs ◉ 3│ │ Groceries │ …          │     ◉ = badge count
│  └─────┘ └──────────┘ └───────────┘            │
│                                                │
│  Today                                         │  ← sticky day header, labelLarge
│  ┌──────────────────────────────────────────┐  │
│  │ ⓒ  Carrefour            • Groceries      │  │  ← avatar + merchant + category chip
│  │     14:32                       12.450 ▾ │  │     amountMedium, mono
│  └──────────────────────────────────────────┘  │
│  ┌──────────────────────────────────────────┐  │
│  │ ⓤ  Unknown 7281         needs review     │  │  ← tertiaryContainer status pill
│  │     09:14                       45.000 ▾ │  │
│  └──────────────────────────────────────────┘  │
│  Yesterday                                     │
│  ┌──────────────────────────────────────────┐  │
│  │ ⓢ  STC Mobile                            │  │
│  │     22:01                        9.000   │  │
│  └──────────────────────────────────────────┘  │
│                                                │
└────────────────────────────────────────────────┘
       │                                    [+]
 ┌─────┴───────────┬───────────┬───────────┐
 │ ⌂ Home          │ ▤ History (active)    │ ⚙
 └─────────────────┴───────────┴───────────┘
```

Notes:
- Swipe-left on a row reveals "Recategorize" + "Delete" (destructive in error). Swipe-right snoozes/dismisses for 30 days. Both have visible hint tutorial first time.
- Empty state: illustration + "No transactions yet. Send a test SMS or tap +".
- Long-press = multi-select for bulk recategorize.
- Snackbar with **Undo** on delete (4 s).

### 3.3 Transaction edit — bottom sheet

Today this is `AlertDialog`. Move to `ModalBottomSheet` so it's one-thumb friendly:

```
══════ drag handle ═══════
Edit transaction
┌──────────────────────────────────────────┐
│ Merchant                                 │
│ [ Carrefour                       ]      │
│ Amount                                   │
│ [ JOD  12.450                     ]      │  ← prefix "JOD", mono digits, decimal kbd
│ Category                                 │
│ [ Groceries ▾                     ]      │  ← dropdown opens secondary sheet
│ Date                                     │
│ [ 21 May 2026                     ]      │  ← tap → date picker
│ Status                                   │
│ ( ) Confirmed   (●) Needs review         │
│                                          │
│ ⓘ Originally parsed from SMS at 14:32    │  ← supportingText, onSurfaceVariant
│                                          │
│ [ Delete ]              [   Save   ]     │  ← destructive on left, primary on right
└──────────────────────────────────────────┘
```

Notes:
- Sheet handle is a 32-dp tap target → drag-to-dismiss.
- Save disabled until form is valid; spinner inside Save during commit.
- Cancel via swipe-down → "Discard changes?" confirm if dirty.

### 3.4 Settings — sectioned list

```
┌────────────────────────────────────────────────┐
│  Settings                                      │
│                                                │
│  Budget cycle                                  │  ← sectionHeader, labelLarge
│  ┌──────────────────────────────────────────┐  │
│  │ Cycle starts on day            25 ▾      │  │  ← tonal-tile, tap → wheel picker sheet
│  │ Quiet hours       22:00 → 08:00 ▾        │  │
│  └──────────────────────────────────────────┘  │
│                                                │
│  Bank SMS                                      │
│  ┌──────────────────────────────────────────┐  │
│  │ Permission              ✓ Granted        │  │
│  │ Test parser                  →           │  │  ← opens debug paste box
│  │ Edit bank patterns           →           │  │
│  └──────────────────────────────────────────┘  │
│                                                │
│  Backup                                        │
│  ┌──────────────────────────────────────────┐  │
│  │ Daily auto-backup        [on]           │  │  ← Switch
│  │ Folder              /Drive/Budget…       │  │
│  │ Export now                   →           │  │
│  └──────────────────────────────────────────┘  │
│                                                │
│  About                                         │
│  ┌──────────────────────────────────────────┐  │
│  │ Version                       1.4.0      │  │
│  │ Open source licenses           →         │  │
│  │ Reset & start over             →         │  │  ← destructive — separate row, error color
│  └──────────────────────────────────────────┘  │
└────────────────────────────────────────────────┘
```

Notes:
- Destructive row sits in its own card at the very bottom and uses the `error` token.
- "Reset" goes through a confirm sheet that explicitly lists what will be deleted (transactions, rules, bank templates) and what won't (backup files in user folder).

### 3.5 Onboarding — single-screen, no slides

The current 4-step carousel is replaced with **one screen** + an inline permission ask:

```
┌────────────────────────────────────────────────┐
│                                                │
│           ◐  illustration / logo               │  ← 96-dp brand mark
│                                                │
│         Track every dinar.                     │  ← displayMedium
│         Automatically.                         │
│                                                │
│ anasExpenses reads your bank SMS, categorises  │  ← bodyLarge
│ what you spent, and warns you before you       │
│ blow your budget. All data stays on this       │
│ phone.                                         │
│                                                │
│  ●  SMS stays on device — never uploaded       │  ← three reassurance bullets
│  ●  Works offline                              │
│  ●  No account, no signup                      │
│                                                │
│ [          Allow SMS access            ]       │  ← primary button, full-width
│ [          Continue without SMS         ]      │  ← outlined button
│                                                │
└────────────────────────────────────────────────┘
```

Notes:
- "Continue without SMS" leads to the manual-only experience and surfaces the inline SMS-permission card on Home.
- After permission resolution: seed default categories (current behavior) → drop into the bottom-nav shell. The first-launch tour modal is replaced by an empty-state coachmark on the Home FAB only ("Tap to add manually") — far less intrusive than the current 5-step modal.

### 3.6 First-launch tour — replaced by inline coachmarks

Drop the modal `FirstLaunchTourOverlay`. Replace with two one-shot tooltip-style coachmarks anchored on:

1. **Home FAB** — "Tap + to add manually."
2. **First transaction row that needs review** — "Tap to assign a category."

Both dismiss on tap or auto-dismiss after 6 s. Persist completion via the existing `firstLaunchTourCompleted` flag.

---

## 4. Implementation Plan

### 4.1 New theme files

```
ui/theme/
├── Color.kt          ← all tokens: light + dark Color objects
├── Typography.kt     ← FontFamily + Type scale + amountLarge/Medium/Small
├── Shape.kt          ← Shapes(small=ShapeXs, medium=ShapeMd, large=ShapeLg, …)
├── Spacing.kt        ← LocalSpacing CompositionLocal (xs..3xl)
├── Motion.kt         ← LocalMotion CompositionLocal (short/medium/long durations + easings)
├── Theme.kt          ← BudgetTheme(darkTheme = isSystemInDarkTheme()) wrapper
└── res/
    ├── font/         ← ibm_plex_sans_*.ttf, ibm_plex_sans_arabic_*.ttf, ibm_plex_mono_*.ttf
    └── values-night/colors.xml ← system bar colors, fallback for non-Compose chrome
```

#### `Color.kt` skeleton

```kotlin
// ui/theme/Color.kt
package com.anasexpenses.budget.ui.theme

import androidx.compose.ui.graphics.Color

// Brand
val PetrolBlue700  = Color(0xFF0F4C81)
val PetrolBlue200  = Color(0xFF7FB3E3)
val PetrolBlue50   = Color(0xFFD6E5F4)
val PetrolBlueInk  = Color(0xFF0B2540)

val Slate600       = Color(0xFF5C6B73)
val Slate200       = Color(0xFFA3B0B8)
val SlateInk       = Color(0xFF16202A)

val Amber700       = Color(0xFF9A6B00)
val Amber200       = Color(0xFFFFC964)
val AmberInk       = Color(0xFF3A2700)

val Currency700    = Color(0xFF1F7A4D)
val Currency200    = Color(0xFF7FD0A1)
val CurrencyInk    = Color(0xFF063822)

val Danger700      = Color(0xFFB3261E)
val Danger200      = Color(0xFFFFB4AB)
val DangerInk      = Color(0xFF690005)

val NearBlack      = Color(0xFF0E1116)
val Bento          = Color(0xFF161A22)
val BentoLifted    = Color(0xFF1E232C)
val OutlineDark    = Color(0xFF2A2F38)
val OutlineSoft    = Color(0xFF1F242C)
```

`Theme.kt` then composes these into `lightColorScheme(...)` and `darkColorScheme(...)` and exposes:

```kotlin
@Composable
fun BudgetTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val scheme = if (darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = scheme,
        typography  = BudgetTypography,
        shapes      = BudgetShapes,
        content = {
            CompositionLocalProvider(
                LocalSpacing provides Spacing,
                LocalMotion  provides Motion,
                LocalContentColor provides scheme.onBackground,
                content = content,
            )
        },
    )
}
```

#### `Typography.kt` skeleton

```kotlin
val PlexSans       = FontFamily(/* R.font.ibm_plex_sans_400, _500, _600, _700 */)
val PlexSansArabic = FontFamily(/* R.font.ibm_plex_sans_arabic_400, _500, _600, _700 */)
val PlexMono       = FontFamily(/* R.font.ibm_plex_mono_400, _500 */)

// Compose picks the right family per locale via systemFontFamily fallback;
// for explicit RTL fallback we expose:
@Composable
fun rememberTextFamilyForLocale(): FontFamily {
    val isArabic = LocalConfiguration.current.locales[0].language == "ar"
    return if (isArabic) PlexSansArabic else PlexSans
}

val BudgetTypography = Typography(
    displayLarge   = TextStyle(fontFamily = PlexSans, fontWeight = FontWeight.Bold,    fontSize = 48.sp, lineHeight = 56.sp, letterSpacing = (-0.5).sp),
    displayMedium  = TextStyle(fontFamily = PlexSans, fontWeight = FontWeight.Bold,    fontSize = 36.sp, lineHeight = 44.sp, letterSpacing = (-0.25).sp),
    headlineLarge  = TextStyle(fontFamily = PlexSans, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 36.sp),
    headlineSmall  = TextStyle(fontFamily = PlexSans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge     = TextStyle(fontFamily = PlexSans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium    = TextStyle(fontFamily = PlexSans, fontWeight = FontWeight.Medium,   fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.1.sp),
    bodyLarge      = TextStyle(fontFamily = PlexSans, fontWeight = FontWeight.Normal,   fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium     = TextStyle(fontFamily = PlexSans, fontWeight = FontWeight.Normal,   fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelLarge     = TextStyle(fontFamily = PlexSans, fontWeight = FontWeight.Medium,   fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.5.sp),
    labelMedium    = TextStyle(fontFamily = PlexSans, fontWeight = FontWeight.Medium,   fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp),
)

// Custom money styles available via a local
@Immutable
data class AmountTypography(
    val large: TextStyle,
    val medium: TextStyle,
    val small: TextStyle,
)
val LocalAmountTypography = staticCompositionLocalOf {
    AmountTypography(
        large  = TextStyle(fontFamily = PlexMono, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp),
        medium = TextStyle(fontFamily = PlexMono, fontWeight = FontWeight.Medium,   fontSize = 16.sp, lineHeight = 22.sp),
        small  = TextStyle(fontFamily = PlexMono, fontWeight = FontWeight.Medium,   fontSize = 14.sp, lineHeight = 20.sp),
    )
}
```

#### `Spacing.kt` skeleton

```kotlin
@Immutable
data class Spacing(
    val xs: Dp = 4.dp, val sm: Dp = 8.dp, val md: Dp = 12.dp,
    val lg: Dp = 16.dp, val xl: Dp = 24.dp, val xxl: Dp = 32.dp, val xxxl: Dp = 48.dp,
)
val LocalSpacing = staticCompositionLocalOf { Spacing() }
```

### 4.2 New shared component library

Add `ui/components/` and create one file per primitive. Initial set:

- `BudgetCard.kt` — bento tile primitive, all cards extend it
- `BudgetButton.kt` — Filled / Tonal / Outlined / Text / Destructive
- `MoneyText.kt` — formats milli-JOD, applies `amountLarge/Medium/Small`, locale-aware grouping
- `StatusPill.kt` — `tertiaryContainer` / `errorContainer` / `successContainer` variants
- `TransactionRow.kt` — extracted from `TransactionsScreen.kt`
- `CategoryProgressCard.kt` — extracted from `HomeScreen.kt`
- `BudgetTopAppBar.kt` — wrapper around `CenterAlignedTopAppBar` with theme-correct status-bar handling
- `BudgetBottomNav.kt` — `NavigationBar` with `contentDescription` enforced and active-pill indicator
- `BudgetTextField.kt` — `OutlinedTextField` with always-visible label + helper-text slot
- `BudgetEmptyState.kt` — illustration + title + body + primary action
- `Sparkline.kt` — Canvas-based daily-spend line + projected dashed overlay
- `Donut.kt` — Canvas-based 5-slice donut
- `BudgetModalBottomSheet.kt` — wrapper with handle + scrim + correct keyboard inset

Every new screen renders **only** components from this folder + `MaterialTheme` primitives. No more inline styling.

### 4.3 Accessibility & RTL must-haves on every component

- Every `Icon` has a non-null `contentDescription` (or explicitly `null` only when redundant with adjacent text).
- Every interactive area is ≥ 48 dp; if visual is smaller, expand via `Modifier.minimumInteractiveComponentSize()`.
- Charts expose `Modifier.semantics { contentDescription = … }` summarizing the value and trend.
- All `Modifier.padding` uses `start` / `end` (never `left` / `right`).
- Numeric strings inside Arabic context wrap with `LocalLayoutDirection provides LayoutDirection.Ltr` so `JOD 190.000` doesn't get re-ordered.
- Currency formatting uses `NumberFormat.getCurrencyInstance(Locale.getDefault())` for grouping characters.
- Test pass at `Settings → Display → Font size → 200%` and `Display size → Largest` — every primary screen must remain usable without truncating critical numbers.

---

## 5. Migration Plan (Phased)

### Phase 0 — Set the foundation (1 PR, 0 visible change)

**Goal**: ship the new design system without changing what users see yet.

- Create `ui/theme/Color.kt`, `Typography.kt`, `Shape.kt`, `Spacing.kt`, `Motion.kt`.
- Add IBM Plex font files under `res/font/`.
- Update `Theme.kt` to compose all four into `BudgetTheme`, **but keep the old light scheme as the default for now** to avoid color regressions.
- Add `BudgetCard`, `BudgetButton`, `MoneyText`, `StatusPill`, `BudgetTopAppBar`, `BudgetBottomNav`, `BudgetTextField`, `BudgetEmptyState` skeletons in `ui/components/`. Each component is a thin wrapper around the current Material 3 primitive — no visual change.
- Wire `BudgetBottomNav` so the three nav icons get correct `contentDescription` from `R.string.nav_*`.

Risk: low. Tests: existing unit tests + a snapshot test per new component.

### Phase 1 — Light & dark together, new tokens (1 PR)

**Goal**: light and dark color schemes ship together; the app respects system theme.

- Implement the full `LightColors` / `DarkColors` token tables in §2.2.
- Update `BudgetTheme` to default `darkTheme = isSystemInDarkTheme()`.
- Migrate every screen's hardcoded `12.dp` to `LocalSpacing.current.md`. (Mechanical sweep.)
- Update `MainActivity` to use `WindowCompat.getInsetsController(window, decorView).isAppearanceLightStatusBars = !darkTheme` so status-bar icons remain readable in both modes.

Risk: medium — color regressions. Tests: visual diff on every screen in light + dark + RTL Arabic.

### Phase 2 — Bento Home (1 PR)

**Goal**: redesign Home as a bento dashboard.

- Replace `HomeScreen.kt` body with the layout in §3.1.
- Add `Sparkline.kt` and `Donut.kt`.
- Replace inline `CategoryCard` with `CategoryProgressCard` from `ui/components/`.
- Convert FAB to extended FAB; wire scroll-aware show/hide.
- Inline coachmark on FAB (replaces tour modal step 1).

Risk: medium — chart correctness. Tests: domain logic unchanged; UI snapshot tests.

### Phase 3 — Transactions list (1 PR)

- Replace `TransactionsScreen.kt` body with the layout in §3.2.
- Move `TransactionRow` into `ui/components/`.
- Add filter chips row and search field at the top.
- Implement swipe-to-recategorize and swipe-to-delete with snackbar undo.
- Replace `AlertDialog` add/edit with `BudgetModalBottomSheet`.

Risk: medium — gesture conflicts with bottom-nav swipe. Tests: instrumentation test for swipe + undo.

### Phase 4 — Edit screens migrate to bottom sheets (1 PR)

- `TransactionEditScreen` and `CategoryEditScreen` become full-height `ModalBottomSheet`s with a drag handle.
- Save/Delete buttons follow the destructive-on-leading, primary-on-trailing pattern.
- Sheet dismissal with dirty form prompts a confirm sheet (per `sheet-dismiss-confirm` UX rule).

Risk: low.

### Phase 5 — Settings + Onboarding (1 PR)

- Replace Settings list with the sectioned layout in §3.4. Move "Reset" to its own destructive card at the bottom.
- Replace the carousel-style `OnboardingScreen` with the single-screen layout in §3.5. Delete the old slide indicator code and the 4-step state machine.
- Delete `FirstLaunchTourOverlay`. Replace with two coachmarks; preserve the `firstLaunchTourCompleted` DataStore key (now means "coachmarks dismissed").

Risk: low — onboarding is gated on a fresh install, so QA is a clean-install pass.

### Phase 6 — Cleanup (1 PR)

- Delete the empty `ui/screens/` directory.
- Remove the unused `snackbarHostState` plumbing in `TransactionsScreen` if not adopted by Phase 3 (it should be).
- Run a sweep for any remaining `Color.Black` / `Color.White` / hardcoded hex (audit found none today; verify after Phase 2–5).
- Ship a `claude-docs/` update reflecting the final state.

Each phase is independently shippable behind no flag — these are pure UI changes, no schema or persistence impact. Total: 6 PRs over roughly 2–3 weeks of part-time work.

---

## 6. Pre-Delivery Checklist

Apply this list at the end of every phase's PR review:

### Visual
- [ ] No emojis used as icons (use Material Icons or vector drawables)
- [ ] Every screen renders correctly in light AND dark
- [ ] Every screen renders correctly in Arabic locale (forced via `adb shell setprop persist.sys.locale ar-JO`)
- [ ] Pressed state never causes layout shift (use scale/opacity, not size)
- [ ] Cards use `BudgetCard`; buttons use `BudgetButton`; amounts use `MoneyText` — no inline `Card { … }` with custom padding
- [ ] Spacing values are `LocalSpacing.current.xs..xxxl` only — no raw `13.dp` or `7.dp`

### Interaction
- [ ] Every clickable target ≥ 48 dp
- [ ] Every `Icon` has a non-null `contentDescription` (or is provably redundant)
- [ ] Tap feedback within 100 ms (no spinner-only loading states under 1 s)
- [ ] FAB hides on scroll-down, returns on scroll-up
- [ ] Swipe actions on transaction rows have visible affordance the first time

### Color & contrast
- [ ] Body-text contrast ≥ 4.5:1 in both themes
- [ ] Numeric-amount text contrast ≥ 4.5:1
- [ ] Status-pill foreground/background contrast ≥ 4.5:1
- [ ] Color is never the only signal: every alert pill carries an icon AND text

### Layout
- [ ] Status-bar and nav-bar insets respected via `WindowInsets`
- [ ] Bottom-nav doesn't obscure list content (last item reachable above the nav bar)
- [ ] Tested on 360 × 640 dp, 411 × 891 dp, and 800 × 1280 dp landscape

### Localization & RTL
- [ ] All user-facing strings in `values/strings.xml` (and translated in `values-ar/`)
- [ ] No hardcoded Arabic literals in Kotlin code
- [ ] Numeric currency span wraps with `LayoutDirection.Ltr` inside RTL rows
- [ ] Every screen tested with Arabic locale and confirmed mirrored correctly

### Performance
- [ ] `LazyColumn` used for every list ≥ 20 items
- [ ] No `mutableStateListOf` recompositions on every keystroke (debounce filter input by 300 ms)
- [ ] Charts render in ≤ 16 ms per frame on a 60 Hz device

### Accessibility
- [ ] App usable end-to-end with TalkBack (pair-tested on a clean install)
- [ ] System font size at 200 % — no critical numbers truncate
- [ ] System animation scale = 0 (Developer Options) — no broken UI

---

> **Implementation note**: Mermaid CLI (`mmdc`) was not installed when this document was generated. There are no Mermaid diagrams in this document — all screen renderings are ASCII to remain stable in any markdown viewer.

*This document was produced from a code audit of `app/src/main/java/com/anasexpenses/budget/ui/`. The design intelligence database (UI/UX Pro Max v2.5.0) was queried for the bento-grid pattern, dark-mode style, fintech color recommendations, and the Financial Trust font pairing; the cyberpunk default was rejected in favor of IBM Plex Sans for tonal fit with a calm finance use case.*

---

## Post-implementation notes

> **2026-12-16 refresh.** The look described above was restyled on `feat/ui-refresh`; where this
> document and the code disagree, the code is current. Differences from the original system:
> no bundled fonts (device sans via `AppSans`, tabular figures through the `tnum` feature rather
> than Plex Mono); a brighter `PetrolBlue700` and explicit `surfaceContainer*` roles; per-category
> accents (`categoryAccentFor`); 20-dp cards, 14-dp buttons, 28-dp sheet corners; Home's bento
> tiles, `Sparkline` and `Donut` replaced by a hero summary with a progress bar, a needs-review
> banner and a segmented breakdown; transactions grouped per day in `TransactionDayCard`.

> Implemented: 2026-05-24 (single session, all 6 phases shipped)

The 6-phase plan in `~/.claude/plans/abundant-soaring-pudding.md` was executed end-to-end. Every phase compiled, ran clean unit tests, and was verified on a `Medium_Phone` emulator (API 37). Highlights and deviations:

### What landed

| Phase | Outcome |
|-------|---------|
| 0 — Foundation | All 11 IBM Plex `.ttf` fonts (~1.81 MB) + OFL license bundled in `res/font/` and `assets/licenses/`. Theme primitives (`Color.kt`, `Typography.kt`, `Shape.kt`, `Spacing.kt`, `Motion.kt`) created. `ui/components/` library shipped with 8 primitives. `BudgetBottomNav` enforces non-null `iconContentDescription` at the type level — fixes 3 a11y bugs. |
| 1 — Dark mode | Full `LightColors` + `DarkColors` token tables active. `BudgetTheme` defaults to `isSystemInDarkTheme()`. Status-bar appearance follows scheme via `WindowCompat`. All 4 stray `12.dp` literals migrated to `LocalSpacing.current.md`. Two remaining `contentDescription = null` bugs in `TransactionsScreen.kt` fixed. |
| 2 — Bento Home | Hand-rolled `Sparkline` (Canvas with cumulative line + dashed predictive overlay) + `Donut` components. Three bento tiles (`SummaryTile`, `WhereItGoesTile`, `NeedsReviewTile`). Extended FAB with scroll-aware `expanded` state derived from `LazyListState`. New `dailyBurnDown` and `projectedMonthEndSpend` flows added to `HomeViewModel`. |
| 3 — Transactions | Search field + `FilterChipRow` ("All" / "Needs review" with badge count) + sticky day-grouped list ("Today" / "Yesterday" / `EEEE, d MMM`). New `TransactionRow` with merchant-initial avatar in `primaryContainer` and trailing mono `MoneyText`. `BudgetEmptyState` for the no-transactions case. **Skipped from plan**: `SwipeRevealRow` was deferred — the plan note flagged `restoreTransaction` as out-of-scope; revisiting it would require a soft-delete schema change. |
| 4 — Bottom sheets | `BudgetModalBottomSheet` with handle, IME-aware insets, `MaterialTheme.shapes.medium` corner, and `colorScheme.scrim` overlay. `TransactionEditScreen` and `CategoryEditScreen` rewrapped — both now have dirty-state tracking that routes through `DiscardConfirmDialog` on dismiss. |
| 5 — Settings + Onboarding | `SettingsScreen` restructured into 4 `SettingsSection`s ("Budget month", "On-device usage", "Backup", "About") with chevron-trailing `SettingsRow`s separated by `SettingsRowDivider`. `OnboardingScreen` collapsed from a 4-step carousel to a single screen: 96-dp brand mark, 2-line `displaySmall` headline (line 2 in `primary`), 3 reassurance bullets, primary "Allow SMS" + outlined "Continue without SMS". Tour modal removed (`FirstLaunchTourDialog.kt` deleted, 123 lines). Replaced with one `Coachmark` anchored on the FAB, gated by the existing `firstLaunchTourCompleted` DataStore flag. |
| 6 — Cleanup | `Color.Black` scrim in `BudgetModalBottomSheet` migrated to `MaterialTheme.colorScheme.scrim`. Deprecated `window.statusBarColor` removed from `Theme.kt` (relies on edge-to-edge + `WindowCompat` insets controller). Empty `ui/screens/` directory verified gone. Final `./gradlew clean :app:assembleDebug :app:assembleRelease :app:test` — all green, R8 minification + resource shrinking ship cleanly. |

### Deviations from the plan

- **Per-category filter chips on Transactions** — the plan called for "All / Needs review / per-category" chips but the existing `TransactionsViewModel.filterCategoryId` is `val` (set from `SavedStateHandle`), not a `MutableStateFlow`. Adding live per-category chips would require restructuring the VM. The shipped chips are "All" + "Needs review" only; per-category filtering remains accessible via the Home category-card → category-filtered transactions route.
- **Snackbar undo on transaction delete** — plumbing remains the same as before Phase 3 (the Snackbar host is wired but not invoked on delete). True undo would require either a soft-delete schema or a transient ViewModel cache; both were deemed out-of-scope per the plan note.
- **Predictive line on the sparkline** — only renders when `projectedMilliJod > cumulative.last()` (i.e. only when there's actually a forward-projected delta). With the empty-data path (zero transactions), the sparkline shows just the dashed target line + the today-dot at zero.

### Cross-cutting policies (now enforced repo-wide)

- **No raw hex outside `Color.kt`** — verified by sweep.
- **Spacing always via `LocalSpacing.current`** — only `0/4/8/12/16/24/32/48/56/64/72/80/96` dp literals remain (those are sizes, not spacing).
- **Every `Icon`/`IconButton` has a typed `contentDescription`** unless the icon is decorative AND paired with adjacent text (3 such cases remain in `NeedsReviewTile` and `OnboardingScreen` — WCAG-conformant).
- **Bottom-nav contentDescription is type-enforced** via `BudgetNavItem.iconContentDescription: String` (non-nullable).
- **Money rendering routes through `MoneyText`** — tabular Plex Mono with a mandatory LTR layout-direction wrap so digits don't reorder under Arabic locale.

### Outstanding follow-ups (deferred, not blockers)

1. Pre-existing `ExperimentalCoroutinesApi` opt-ins on `flatMapLatest` in `TransactionRepository`, `HomeViewModel`, `TransactionEditViewModel`, `TransactionsViewModel` — emit warnings, not errors. Adding `@OptIn` annotations is mechanical.
2. The `Edit transaction` button label inside the assign-category dialog (Transactions screen) reads "Open full transaction editor" — predates this work but worth tightening to "Edit details" in a future pass.
3. RTL pass on the new sparkline + donut Canvas drawings — Compose draws in pixel coordinates, so charts don't auto-mirror; the trailing "today" dot lands on the right in LTR and may need explicit handling for Arabic locale. Current behavior: works but unconfirmed visually.
4. TalkBack pass + 200% font scale + reduced-motion verification — checklist still applies; needs a dedicated QA session on a real device.

### Files of record

- Plan: [`~/.claude/plans/abundant-soaring-pudding.md`](file:///Users/aalhamdan/.claude/plans/abundant-soaring-pudding.md)
- Theme tokens: [`app/src/main/java/com/anasexpenses/budget/ui/theme/`](../app/src/main/java/com/anasexpenses/budget/ui/theme/)
- Component library: [`app/src/main/java/com/anasexpenses/budget/ui/components/`](../app/src/main/java/com/anasexpenses/budget/ui/components/)
- Bundled fonts: [`app/src/main/res/font/`](../app/src/main/res/font/)
- OFL license: [`app/src/main/assets/licenses/IBM_Plex_OFL.txt`](../app/src/main/assets/licenses/IBM_Plex_OFL.txt)
