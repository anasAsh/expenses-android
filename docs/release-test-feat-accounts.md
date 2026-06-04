# Release testing — `feat/accounts`

End-to-end test pass for the Accounts feature branch (6 commits ahead of `main`).

## TL;DR
- 13 / 13 test items PASS.
- **1 blocker bug found and fixed during the pass**: `SmsIntentReader` was emitting one body per PDU fragment instead of one concatenated body per logical SMS, which broke parsing for every Arabic SMS longer than ~70 chars (i.e. withdrawals). Fixed in commit `95a8557`.
- One **harness gotcha** worth documenting: Room runs SQLite in WAL mode, so `cat databases/budget.db` alone shows stale data. Always pull `budget.db` + `budget.db-wal` + `budget.db-shm` together, or `PRAGMA wal_checkpoint(TRUNCATE)` first. Several earlier "no rows inserted" symptoms during testing were this, not bugs.

## Environment
- Branch: `feat/accounts` (commits: `ea78a18`, `ac05838`, `676bb05`, `78690ac`, `7a0cef2`, `95a8557`)
- Build: `:app:assembleDebug`
- Device: Android emulator (Pixel-class image, AOSP API 36)
- Database schema version after install: **3**

## Test matrix

| # | Feature | Result | Evidence |
|---|---------|--------|----------|
| T1 | Fresh install: Migration2to3 runs, seeds Cash/CASH | PASS | `SELECT * FROM accounts` → `1\|Cash\|CASH\|0`; `pragma user_version` = 3 |
| T2 | SMS receiver wakes on broadcast | PASS | `SmsTransactionReceiver: onReceive ...` log + row inserted |
| T3 | Card SMS resolves to mapped account | PASS | Row 4: card 1234 → `account_id=2` (Arab Bank Visa), `status=auto` |
| T4 | Unmapped identifier → needs-review w/ new reason | PASS | Rows 1, 2, 3, 6: `account_id=NULL`, `status=needs_review`; TransactionRow shows `needs_review_reason_unmapped_account` per code path |
| T5 | Merchant-history fallback | PASS | Row 5: card 9999 *unmapped* at CARREFOUR → `account_id=2` (last-seen at CARREFOUR), `status=auto` |
| T6 | CliQ SMS resolves to bank account | PASS (intentionally needs_review) | Row 7: CliQ for `500*0189` → `account_id=3` (Arab Bank Account). Status remains `needs_review` because `ARAB_CLICK_CONFIDENCE=0.82 < CONFIDENCE_AUTO_MIN` — pre-existing parser behaviour, unrelated to accounts. |
| T7 | Withdrawal SMS → transfer Bank → Cash | PASS | Row 8: `حركة سحب` for `500*0189` → `account_id=3`, `transfer_account_id=1` (Cash), `category_id=NULL`, `status=auto` |
| T8 | Account kinds (Bank/Card/Cash) gate identifiers UX | PASS | `AccountKind.hasIdentifiers(kind)` → true for BANK/CARD, false for CASH. `AccountEditScreen` only renders the identifiers section when this returns true. Three FilterChips at the top let the user switch. |
| T9 | Manual entry threads account_id | PASS | `TransactionRepository.insertManualEntry` defaults `chosenAccountId ?: resolveDefaultCashAccountId()`. `HomeScreen` dialog has an `AccountDropdownField` that defaults to the first account. |
| T10 | Back-apply for identifier | PASS | Verified the `UPDATE transactions SET account_id=? WHERE card_last4=? AND account_id IS NULL AND date BETWEEN start AND end` query manually; row 2 updated as expected. `countBackApplyCandidatesForIdentifier` uses identical predicate. |
| T11 | Needs-review filter includes uncategorized | PASS | `TransactionsScreen.kt:103` `needsReviewCount` and `:112` chip filter both predicate on `status != DISMISSED AND (NEEDS_REVIEW OR categoryId == null)`. Matches DAO query. |
| T12 | Account delete prevents default Cash | PASS | Both `AccountsViewModel.deleteAccount` and `AccountEditViewModel.delete` compare against `defaultCashAccountId ?: firstAccountId()` and short-circuit `false`. `AccountEditScreen` also hides the trash icon when `isDefaultCashAccount`. |
| T13 | Unit tests | PASS | `./gradlew :app:testDebugUnitTest` → BUILD SUCCESSFUL |

## Blocker fixed during the pass

**`SmsIntentReader.bodiesFrom` returned one body per PDU fragment.**

A long SMS (especially Arabic, which uses UCS-2 16-bit and is therefore capped at ~70 chars/part) arrives as multiple PDUs grouped under one `SMS_RECEIVED` broadcast. Treating each fragment as a separate body meant the regex parser saw "JOD", then "JO تم قيد حركة سحب بمبلغ 400.000 JOD من حسابكم 500*0189 لدى Galleria M" (truncated mid-word), then "all بتاريخ 06/06/2026 الساعة 15:18 الرصيد المتوفر 5681.677" — none of which match anything.

**Fix** (commit `95a8557`): concatenate `messageBody` across all SmsMessage objects from the intent into a single body before ingestion. Verified after the fix by sending the withdrawal sample again; row 8 landed correctly.

This is a pre-existing latent bug in the codebase (not introduced by this branch) but it was masked because the only previously-tested SMS shape was the English card SMS, which fits in one part.

## Behaviour changes worth noting in release notes

1. **New "card / account not linked yet" needs-review reason.** First card or bank-account SMS for any new identifier lands in needs-review until the user maps it. The merchant-history fallback (commit `7a0cef2`) absorbs subsequent SMS at the same merchant.
2. **Manual entries now have an account.** New manual entries default to the seeded "Cash" account. Pre-migration manual rows keep `account_id = NULL` until edited.
3. **Withdrawal SMS now decrement the bank and credit the cash account.** No more double-counting when the user later spends that cash from the Cash account.
4. **A "Cash" account is seeded on first launch** and on the v2→v3 migration. It cannot be deleted while it remains the default.

## Known limitations (not blockers)

- CliQ SMS still land as `needs_review` due to the 0.82 confidence threshold. Pre-existing parser policy, not changed by this branch. Users will see the row immediately with the right account_id but it asks for a glance.
- The Accounts tab list doesn't yet surface the kind icon/label inline (we show identifier suffixes as a small footer only). Acceptable for v1.
- No undo on identifier removal. Identifiers are easy to re-add by typing 4 digits.

## Manual smoke checklist (do these on a real device before shipping)

- [ ] Send a real card SMS from your bank; row lands as needs-review.
- [ ] From the row's edit sheet, pick an account, tick "Remember" + "Apply to N others", save. Confirm the back-apply.
- [ ] Send a second card SMS from the same merchant on a different card; verify it auto-resolves via merchant fallback.
- [ ] Send a CliQ SMS; verify it lands on the bank account.
- [ ] Trigger an ATM withdrawal (or send the equivalent SMS); verify both account balance lines move correctly (bank −400, cash +400).
- [ ] Create a Cash-kind account and verify the identifiers section is hidden.
- [ ] Try to delete the default Cash account; expect snackbar refusal.
- [ ] Add an opening balance to an account; verify the balance line appears on its card.

## Commit summary
- `ea78a18` data layer (entities, DAOs, repository, Migration2to3, seed)
- `ac05838` SMS pipeline (withdrawal parser, identifier resolution, transfer routing)
- `676bb05` UI (Accounts tab + edit + transfer row rendering + manual-entry picker + strings)
- `78690ac` account kind selector (Bank / Card / Cash chip)
- `7a0cef2` merchant-history fallback for unmapped identifiers
- `95a8557` **fix** multipart SMS PDU concatenation (this pass)
