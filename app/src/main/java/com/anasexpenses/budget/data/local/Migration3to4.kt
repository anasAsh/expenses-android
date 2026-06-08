package com.anasexpenses.budget.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v3 → v4: remove `kind` and `opening_balance_milli_jod` from `accounts`.
 * SQLite doesn't support DROP COLUMN reliably before API 35, so we recreate the table.
 */
class Migration3to4 : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE accounts_new (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                created_at_epoch_millis INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            "INSERT INTO accounts_new (id, name, created_at_epoch_millis) SELECT id, name, created_at_epoch_millis FROM accounts",
        )
        db.execSQL("DROP TABLE accounts")
        db.execSQL("ALTER TABLE accounts_new RENAME TO accounts")
    }
}
