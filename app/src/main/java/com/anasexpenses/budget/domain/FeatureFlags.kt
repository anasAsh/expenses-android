package com.anasexpenses.budget.domain

/** Compile-time switches for features that are built but not currently shipped. */
object FeatureFlags {
    /**
     * Accounts (tab, per-transaction account, card/identifier linking, withdrawal → cash
     * transfers). While off, the tables and DAOs stay in place but nothing reads or writes
     * account links: SMS rows are never held for review just because their card is unlinked,
     * and withdrawal SMS are ingested as ordinary spend.
     */
    const val ACCOUNTS_ENABLED = false
}
