package com.anasexpenses.budget.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v2 → v3: introduce `accounts` and `account_identifiers`, add `account_id` and
 * `transfer_account_id` columns to `transactions`, and seed a default "Cash" account.
 *
 * The seeded Cash account is the destination for ATM-withdrawal SMS and the default for manual
 * entries. Its id is **NOT** persisted to DataStore by this migration — the app layer reads
 * "the lone seeded account" lazily; the user can rename it freely.
 */
class Migration2to3 : Migration(2, 3) {

    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE accounts (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                kind TEXT NOT NULL DEFAULT 'BANK',
                opening_balance_milli_jod INTEGER NOT NULL DEFAULT 0,
                created_at_epoch_millis INTEGER NOT NULL
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE account_identifiers (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                account_id INTEGER NOT NULL,
                identifier TEXT NOT NULL,
                created_at_epoch_millis INTEGER NOT NULL,
                FOREIGN KEY(account_id) REFERENCES accounts(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE UNIQUE INDEX index_account_identifiers_identifier ON account_identifiers(identifier)")
        db.execSQL("CREATE INDEX index_account_identifiers_account_id ON account_identifiers(account_id)")

        db.execSQL("ALTER TABLE transactions ADD COLUMN account_id INTEGER")
        db.execSQL("ALTER TABLE transactions ADD COLUMN transfer_account_id INTEGER")
        db.execSQL("CREATE INDEX index_transactions_account_id ON transactions(account_id)")
        db.execSQL("CREATE INDEX index_transactions_transfer_account_id ON transactions(transfer_account_id)")

        // Seed a single "Cash" account. The name is a non-localizable placeholder; the UI shows
        // R.string.account_default_cash_name. Users can rename freely.
        val now = System.currentTimeMillis()
        db.execSQL(
            "INSERT INTO accounts(name, kind, opening_balance_milli_jod, created_at_epoch_millis) VALUES (?, ?, 0, ?)",
            arrayOf<Any>("Cash", "CASH", now),
        )
    }
}
