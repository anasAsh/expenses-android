package com.anasexpenses.budget.data.local

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.anasexpenses.budget.domain.time.BudgetCycle
import java.io.File
import java.time.YearMonth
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
 * Verifies [Migration1to2]: the v1 schema (`categories`/`alert_events` keyed by `month`) is
 * rewritten to v2 (cycle_id FK + `cycles` table). We bypass [androidx.room.testing.MigrationTestHelper]
 * because schema export is disabled on this project — we build the v1 schema by hand with the
 * framework SQLite helper and call [Migration1to2.migrate] directly.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = android.app.Application::class)
class Migration1to2Test {

    private lateinit var ctx: Context
    private lateinit var dbFile: File
    private var helper: SupportSQLiteOpenHelper? = null

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        dbFile = File(ctx.cacheDir, "migration1to2_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()
    }

    @After
    fun tearDown() {
        helper?.close()
        if (dbFile.exists()) dbFile.delete()
    }

    private fun openV1(): SupportSQLiteDatabase {
        val factory = FrameworkSQLiteOpenHelperFactory()
        val cfg = SupportSQLiteOpenHelper.Configuration.builder(ctx)
            .name(dbFile.absolutePath)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE categories (
                            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            month TEXT NOT NULL,
                            name TEXT NOT NULL,
                            monthly_target_milli_jod INTEGER NOT NULL,
                            excluded_from_spend INTEGER NOT NULL DEFAULT 0,
                            created_at_epoch_millis INTEGER NOT NULL
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TABLE alert_events (
                            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            category_id INTEGER NOT NULL,
                            month TEXT NOT NULL,
                            threshold_type TEXT NOT NULL,
                            sent_at_epoch_millis INTEGER NOT NULL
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

    private fun queryLong(db: SupportSQLiteDatabase, sql: String): Long {
        db.query(sql).use { c ->
            return if (c.moveToFirst()) c.getLong(0) else -1L
        }
    }

    private fun queryInt(db: SupportSQLiteDatabase, sql: String): Int {
        db.query(sql).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else -1
        }
    }

    @Test
    fun migrate_emptySource_createsEmptyCyclesTableAndPreservesEmptyChildren() {
        val db = openV1()
        Migration1to2(legacyCycleStartDay = 1).migrate(db)

        assertEquals(0, queryInt(db, "SELECT COUNT(*) FROM cycles"))
        assertEquals(0, queryInt(db, "SELECT COUNT(*) FROM categories"))
        assertEquals(0, queryInt(db, "SELECT COUNT(*) FROM alert_events"))
        // cycle_id column was added to both child tables.
        db.query("PRAGMA table_info(categories)").use { c ->
            val cols = mutableListOf<String>()
            while (c.moveToNext()) cols += c.getString(c.getColumnIndexOrThrow("name"))
            assertTrue("categories must have cycle_id", cols.contains("cycle_id"))
            assertTrue("month must be dropped", !cols.contains("month"))
        }
        db.query("PRAGMA table_info(alert_events)").use { c ->
            val cols = mutableListOf<String>()
            while (c.moveToNext()) cols += c.getString(c.getColumnIndexOrThrow("name"))
            assertTrue("alert_events must have cycle_id", cols.contains("cycle_id"))
            assertTrue("month must be dropped", !cols.contains("month"))
        }
    }

    @Test
    fun migrate_singleMonth_categoryAndAlertShareSameCycle() {
        val db = openV1()
        db.execSQL(
            "INSERT INTO categories(month, name, monthly_target_milli_jod, excluded_from_spend, created_at_epoch_millis) VALUES (?, ?, ?, ?, ?)",
            arrayOf<Any>("2024-10", "Groceries", 100_000L, 0, 1L),
        )
        db.execSQL(
            "INSERT INTO alert_events(category_id, month, threshold_type, sent_at_epoch_millis) VALUES (?, ?, ?, ?)",
            arrayOf<Any>(1L, "2024-10", "EXCEEDED", 2L),
        )

        Migration1to2(legacyCycleStartDay = 1).migrate(db)

        assertEquals(1, queryInt(db, "SELECT COUNT(*) FROM cycles"))
        val expectedRange = BudgetCycle.epochDayRangeInclusive(YearMonth.of(2024, 10), 1)
        val start = queryLong(db, "SELECT start_epoch_day FROM cycles")
        val end = queryLong(db, "SELECT end_epoch_day FROM cycles")
        assertEquals(expectedRange.first, start)
        assertEquals(expectedRange.last, end)

        val cycleId = queryLong(db, "SELECT id FROM cycles")
        assertEquals(cycleId, queryLong(db, "SELECT cycle_id FROM categories"))
        assertEquals(cycleId, queryLong(db, "SELECT cycle_id FROM alert_events"))
        assertEquals("Groceries", run {
            db.query("SELECT name FROM categories").use { c ->
                c.moveToFirst(); c.getString(0)
            }
        })
    }

    @Test
    fun migrate_multipleMonths_createsCyclePerMonthAndRowsPointToCorrectCycle() {
        val db = openV1()
        db.execSQL(
            "INSERT INTO categories(month, name, monthly_target_milli_jod, excluded_from_spend, created_at_epoch_millis) VALUES (?, ?, ?, ?, ?)",
            arrayOf<Any>("2024-09", "Sept Groceries", 100_000L, 0, 1L),
        )
        db.execSQL(
            "INSERT INTO categories(month, name, monthly_target_milli_jod, excluded_from_spend, created_at_epoch_millis) VALUES (?, ?, ?, ?, ?)",
            arrayOf<Any>("2024-10", "Oct Groceries", 110_000L, 0, 1L),
        )
        db.execSQL(
            "INSERT INTO alert_events(category_id, month, threshold_type, sent_at_epoch_millis) VALUES (?, ?, ?, ?)",
            arrayOf<Any>(1L, "2024-11", "APPROACHING", 2L),
        )

        Migration1to2(legacyCycleStartDay = 1).migrate(db)

        // 3 distinct months → 3 cycles.
        assertEquals(3, queryInt(db, "SELECT COUNT(*) FROM cycles"))
        // Each category mapped to its own cycle.
        val septRange = BudgetCycle.epochDayRangeInclusive(YearMonth.of(2024, 9), 1)
        val octRange = BudgetCycle.epochDayRangeInclusive(YearMonth.of(2024, 10), 1)
        val novRange = BudgetCycle.epochDayRangeInclusive(YearMonth.of(2024, 11), 1)

        val septCycleId = queryLong(db, "SELECT id FROM cycles WHERE start_epoch_day = ${septRange.first}")
        val octCycleId = queryLong(db, "SELECT id FROM cycles WHERE start_epoch_day = ${octRange.first}")
        val novCycleId = queryLong(db, "SELECT id FROM cycles WHERE start_epoch_day = ${novRange.first}")

        assertEquals(
            septCycleId,
            queryLong(db, "SELECT cycle_id FROM categories WHERE name = 'Sept Groceries'"),
        )
        assertEquals(
            octCycleId,
            queryLong(db, "SELECT cycle_id FROM categories WHERE name = 'Oct Groceries'"),
        )
        assertEquals(novCycleId, queryLong(db, "SELECT cycle_id FROM alert_events"))
    }

    @Test
    fun migrate_respectsLegacyCycleStartDay() {
        val db = openV1()
        db.execSQL(
            "INSERT INTO categories(month, name, monthly_target_milli_jod, excluded_from_spend, created_at_epoch_millis) VALUES (?, ?, ?, ?, ?)",
            arrayOf<Any>("2024-10", "Groceries", 100_000L, 0, 1L),
        )

        // Pay-cycle anchored on the 25th: Oct cycle = Sep 25 – Oct 24.
        Migration1to2(legacyCycleStartDay = 25).migrate(db)

        val expected = BudgetCycle.epochDayRangeInclusive(YearMonth.of(2024, 10), 25)
        val start = queryLong(db, "SELECT start_epoch_day FROM cycles")
        val end = queryLong(db, "SELECT end_epoch_day FROM cycles")
        assertEquals(expected.first, start)
        assertEquals(expected.last, end)
    }

    @Test
    fun migrate_preservesAllCategoryFields() {
        val db = openV1()
        db.execSQL(
            "INSERT INTO categories(month, name, monthly_target_milli_jod, excluded_from_spend, created_at_epoch_millis) VALUES (?, ?, ?, ?, ?)",
            arrayOf<Any>("2024-10", "Savings", 250_000L, 1, 1_700_000_000_000L),
        )

        Migration1to2(legacyCycleStartDay = 1).migrate(db)

        db.query(
            "SELECT name, monthly_target_milli_jod, excluded_from_spend, created_at_epoch_millis FROM categories",
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Savings", c.getString(0))
            assertEquals(250_000L, c.getLong(1))
            assertEquals(1, c.getInt(2))
            assertEquals(1_700_000_000_000L, c.getLong(3))
        }
    }

    @Test
    fun migrate_alertEventUniqueIndexOnCategoryCycleThreshold_isCreated() {
        val db = openV1()
        Migration1to2(legacyCycleStartDay = 1).migrate(db)

        db.query(
            "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'alert_events'",
        ).use { c ->
            val names = mutableListOf<String>()
            while (c.moveToNext()) names += c.getString(0)
            assertTrue(
                "expected unique idx on (category_id, cycle_id, threshold_type); got $names",
                names.any { it.contains("category_id") && it.contains("cycle_id") && it.contains("threshold_type") },
            )
        }
    }

    @Test
    fun migrate_categoryCycleIdIndex_isCreated() {
        val db = openV1()
        Migration1to2(legacyCycleStartDay = 1).migrate(db)

        db.query(
            "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'categories'",
        ).use { c ->
            val names = mutableListOf<String>()
            while (c.moveToNext()) names += c.getString(0)
            assertTrue("expected cycle_id idx; got $names", names.any { it.contains("cycle_id") })
        }
    }

    @Test
    fun migrate_cyclesTable_hasUniqueStartIndex() {
        val db = openV1()
        Migration1to2(legacyCycleStartDay = 1).migrate(db)

        db.query("SELECT sql FROM sqlite_master WHERE type='index' AND tbl_name='cycles'").use { c ->
            var foundUnique = false
            while (c.moveToNext()) {
                val sql = c.getString(0) ?: continue
                if (sql.contains("UNIQUE") && sql.contains("start_epoch_day")) foundUnique = true
            }
            assertTrue("cycles must have UNIQUE(start_epoch_day) index", foundUnique)
        }
    }

    @Test
    fun migrate_invalidMonthString_isSkipped() {
        val db = openV1()
        // An unparseable month string in the v1 data should not crash the migration.
        db.execSQL(
            "INSERT INTO categories(month, name, monthly_target_milli_jod, excluded_from_spend, created_at_epoch_millis) VALUES (?, ?, ?, ?, ?)",
            arrayOf<Any>("not-a-month", "Junk", 1L, 0, 1L),
        )
        db.execSQL(
            "INSERT INTO categories(month, name, monthly_target_milli_jod, excluded_from_spend, created_at_epoch_millis) VALUES (?, ?, ?, ?, ?)",
            arrayOf<Any>("2024-10", "Good", 1L, 0, 1L),
        )

        Migration1to2(legacyCycleStartDay = 1).migrate(db)

        // Only the parseable month produced a cycle.
        assertEquals(1, queryInt(db, "SELECT COUNT(*) FROM cycles"))
        // The "Junk" row's cycle_id was assigned by the bulk INSERT INTO ... SELECT
        // (the COALESCE placeholder maps to the earliest existing cycle) but never updated
        // because its month is unparseable. Verify it stayed at that fallback value.
        val onlyCycleId = queryLong(db, "SELECT id FROM cycles")
        val junkCycleId = queryLong(db, "SELECT cycle_id FROM categories WHERE name = 'Junk'")
        val goodCycleId = queryLong(db, "SELECT cycle_id FROM categories WHERE name = 'Good'")
        assertEquals(onlyCycleId, goodCycleId)
        assertEquals(onlyCycleId, junkCycleId)
    }

    @Test
    fun migrate_idempotentColumns_dropMonthAndAddCycleId() {
        val db = openV1()
        Migration1to2(legacyCycleStartDay = 1).migrate(db)

        // Verify the alert_events table now has exactly the v2 columns we expect.
        val cols = mutableListOf<String>()
        db.query("PRAGMA table_info(alert_events)").use { c ->
            while (c.moveToNext()) cols += c.getString(c.getColumnIndexOrThrow("name"))
        }
        assertTrue(cols.contains("id"))
        assertTrue(cols.contains("category_id"))
        assertTrue(cols.contains("cycle_id"))
        assertTrue(cols.contains("threshold_type"))
        assertTrue(cols.contains("sent_at_epoch_millis"))
        assertNull("legacy month column should be gone", cols.firstOrNull { it == "month" })
    }

    @Test
    fun migrate_preservesIds() {
        val db = openV1()
        db.execSQL(
            "INSERT INTO categories(id, month, name, monthly_target_milli_jod, excluded_from_spend, created_at_epoch_millis) VALUES (?, ?, ?, ?, ?, ?)",
            arrayOf<Any>(42L, "2024-10", "Groceries", 100_000L, 0, 1L),
        )

        Migration1to2(legacyCycleStartDay = 1).migrate(db)

        assertEquals(42L, queryLong(db, "SELECT id FROM categories WHERE name = 'Groceries'"))
    }

    @Test
    fun migrate_cyclesTableSchema_hasExpectedColumns() {
        val db = openV1()
        Migration1to2(legacyCycleStartDay = 1).migrate(db)

        val cols = mutableListOf<String>()
        db.query("PRAGMA table_info(cycles)").use { c ->
            while (c.moveToNext()) cols += c.getString(c.getColumnIndexOrThrow("name"))
        }
        assertEquals(
            listOf("id", "start_epoch_day", "end_epoch_day", "label", "created_at_epoch_millis").sorted(),
            cols.sorted(),
        )
        assertNotNull(cols)
    }
}
