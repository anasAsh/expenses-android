package com.anasexpenses.budget.data.local

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies [Migration2to3]: introduces `accounts`/`account_identifiers`, adds account FK columns
 * to `transactions`, and seeds a "Cash" account. We bypass [androidx.room.testing.MigrationTestHelper]
 * (schema export is disabled) and exercise the migration directly against a hand-built v2 schema.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = android.app.Application::class)
class Migration2to3Test {

    private lateinit var ctx: Context
    private lateinit var dbFile: File
    private var helper: SupportSQLiteOpenHelper? = null

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        dbFile = File(ctx.cacheDir, "migration2to3_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()
    }

    @After
    fun tearDown() {
        helper?.close()
        if (dbFile.exists()) dbFile.delete()
    }

    private fun openV2(): SupportSQLiteDatabase {
        val factory = FrameworkSQLiteOpenHelperFactory()
        val cfg = SupportSQLiteOpenHelper.Configuration.builder(ctx)
            .name(dbFile.absolutePath)
            .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    // v2 `transactions` schema — pre-account columns.
                    db.execSQL(
                        """
                        CREATE TABLE transactions (
                            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            amount_milli_jod INTEGER NOT NULL,
                            currency TEXT NOT NULL,
                            merchant TEXT NOT NULL,
                            normalized_merchant TEXT NOT NULL,
                            normalized_merchant_token TEXT NOT NULL,
                            category_id INTEGER,
                            date_epoch_day INTEGER NOT NULL,
                            time_second_of_day INTEGER NOT NULL,
                            source TEXT NOT NULL,
                            confidence REAL NOT NULL,
                            status TEXT NOT NULL,
                            is_refund INTEGER NOT NULL DEFAULT 0,
                            raw_sms TEXT,
                            card_last4 TEXT,
                            dedup_hash TEXT,
                            bank_template_id INTEGER,
                            created_at_epoch_millis INTEGER NOT NULL,
                            updated_at_epoch_millis INTEGER NOT NULL
                        )
                        """.trimIndent(),
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    /* not used */
                }
            })
            .build()
        val h = factory.create(cfg)
        helper = h
        return h.writableDatabase
    }

    private fun queryInt(db: SupportSQLiteDatabase, sql: String): Int {
        db.query(sql).use { c -> return if (c.moveToFirst()) c.getInt(0) else -1 }
    }

    private fun queryLong(db: SupportSQLiteDatabase, sql: String): Long {
        db.query(sql).use { c -> return if (c.moveToFirst()) c.getLong(0) else -1L }
    }

    private fun queryString(db: SupportSQLiteDatabase, sql: String): String? {
        db.query(sql).use { c -> return if (c.moveToFirst()) c.getString(0) else null }
    }

    private fun insertSampleTransaction(db: SupportSQLiteDatabase, id: Long, merchant: String) {
        db.execSQL(
            """
            INSERT INTO transactions(
              id, amount_milli_jod, currency, merchant, normalized_merchant,
              normalized_merchant_token, category_id, date_epoch_day, time_second_of_day,
              source, confidence, status, is_refund, raw_sms, card_last4, dedup_hash,
              bank_template_id, created_at_epoch_millis, updated_at_epoch_millis
            ) VALUES (?, ?, 'JOD', ?, ?, ?, NULL, 20000, 0, 'SMS', 0.9, 'AUTO', 0, NULL, '1234', NULL, NULL, 1, 1)
            """.trimIndent(),
            arrayOf<Any>(id, 10_000L, merchant, merchant.lowercase(), merchant.lowercase()),
        )
    }

    @Test
    fun migrate_emptyTransactions_seedsCashAccountAndEmptyIdentifiers() {
        val db = openV2()
        Migration2to3().migrate(db)

        assertEquals(1, queryInt(db, "SELECT COUNT(*) FROM accounts"))
        assertEquals(0, queryInt(db, "SELECT COUNT(*) FROM account_identifiers"))
        assertEquals(0, queryInt(db, "SELECT COUNT(*) FROM transactions"))

        assertEquals("Cash", queryString(db, "SELECT name FROM accounts"))
        assertEquals("CASH", queryString(db, "SELECT kind FROM accounts"))
        assertEquals(0L, queryLong(db, "SELECT opening_balance_milli_jod FROM accounts"))
    }

    @Test
    fun migrate_existingTransactions_areAllPreserved() {
        val db = openV2()
        insertSampleTransaction(db, 1L, "Carrefour")
        insertSampleTransaction(db, 2L, "Costa")
        insertSampleTransaction(db, 3L, "Spinneys")

        Migration2to3().migrate(db)

        assertEquals(3, queryInt(db, "SELECT COUNT(*) FROM transactions"))
        assertEquals("Carrefour", queryString(db, "SELECT merchant FROM transactions WHERE id = 1"))
        assertEquals("Costa", queryString(db, "SELECT merchant FROM transactions WHERE id = 2"))
        assertEquals("Spinneys", queryString(db, "SELECT merchant FROM transactions WHERE id = 3"))
    }

    @Test
    fun migrate_newColumnsOnTransactions_areAddedAndNullByDefault() {
        val db = openV2()
        insertSampleTransaction(db, 1L, "Carrefour")

        Migration2to3().migrate(db)

        val cols = mutableListOf<String>()
        db.query("PRAGMA table_info(transactions)").use { c ->
            while (c.moveToNext()) cols += c.getString(c.getColumnIndexOrThrow("name"))
        }
        assertTrue("account_id missing", cols.contains("account_id"))
        assertTrue("transfer_account_id missing", cols.contains("transfer_account_id"))

        db.query("SELECT account_id, transfer_account_id FROM transactions WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue("account_id should be NULL", c.isNull(0))
            assertTrue("transfer_account_id should be NULL", c.isNull(1))
        }
    }

    @Test
    fun migrate_accountIdentifiersTable_hasExpectedColumnsAndIndices() {
        val db = openV2()
        Migration2to3().migrate(db)

        val cols = mutableListOf<String>()
        db.query("PRAGMA table_info(account_identifiers)").use { c ->
            while (c.moveToNext()) cols += c.getString(c.getColumnIndexOrThrow("name"))
        }
        assertEquals(
            listOf("account_id", "created_at_epoch_millis", "id", "identifier"),
            cols.sorted(),
        )

        val indexSql = mutableListOf<String>()
        db.query("SELECT sql FROM sqlite_master WHERE type='index' AND tbl_name='account_identifiers'").use { c ->
            while (c.moveToNext()) indexSql += (c.getString(0) ?: "")
        }
        assertTrue(
            "expected UNIQUE(identifier) index",
            indexSql.any { it.contains("UNIQUE") && it.contains("identifier") },
        )
        assertTrue(
            "expected account_id index",
            indexSql.any { it.contains("account_id") && !it.contains("UNIQUE") },
        )
    }

    @Test
    fun migrate_transactionsAccountIndices_areCreated() {
        val db = openV2()
        Migration2to3().migrate(db)

        val indexCols = mutableListOf<String>()
        db.query("SELECT sql FROM sqlite_master WHERE type='index' AND tbl_name='transactions'").use { c ->
            while (c.moveToNext()) indexCols += (c.getString(0) ?: "")
        }
        assertTrue(
            "expected account_id idx; got $indexCols",
            indexCols.any { it.contains("account_id") && !it.contains("transfer_account_id") },
        )
        assertTrue(
            "expected transfer_account_id idx; got $indexCols",
            indexCols.any { it.contains("transfer_account_id") },
        )
    }

    @Test
    fun migrate_accountsTable_hasExpectedColumns() {
        val db = openV2()
        Migration2to3().migrate(db)

        val cols = mutableListOf<String>()
        db.query("PRAGMA table_info(accounts)").use { c ->
            while (c.moveToNext()) cols += c.getString(c.getColumnIndexOrThrow("name"))
        }
        assertEquals(
            listOf("created_at_epoch_millis", "id", "kind", "name", "opening_balance_milli_jod"),
            cols.sorted(),
        )
    }

    @Test
    fun migrate_seededCashAccount_hasNonZeroCreatedAtTimestamp() {
        val db = openV2()
        Migration2to3().migrate(db)

        val createdAt = queryLong(db, "SELECT created_at_epoch_millis FROM accounts")
        assertTrue("Cash account created_at should be > 0; got $createdAt", createdAt > 0L)
    }

    @Test
    fun migrate_isIdempotentOverPriorRowIds() {
        // Existing transaction ids must be preserved across the ALTER ADD COLUMN path.
        val db = openV2()
        insertSampleTransaction(db, 99L, "Carrefour")

        Migration2to3().migrate(db)

        assertEquals(99L, queryLong(db, "SELECT id FROM transactions"))
        assertNull("transfer_account_id must be null on legacy rows", run {
            db.query("SELECT transfer_account_id FROM transactions").use { c ->
                c.moveToFirst()
                if (c.isNull(0)) null else c.getLong(0)
            }
        })
    }

    @Test
    fun migrate_emptyTransactionsTable_stillAddsColumnsClean() {
        val db = openV2()
        Migration2to3().migrate(db)

        assertEquals(0, queryInt(db, "SELECT COUNT(*) FROM transactions"))
        // Confirm the new columns exist by attempting to query them; this throws if absent.
        assertNotNull(queryString(db, "SELECT account_id || '' FROM transactions LIMIT 1") ?: "")
    }
}
