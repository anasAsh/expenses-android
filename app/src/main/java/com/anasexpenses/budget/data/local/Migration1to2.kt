package com.anasexpenses.budget.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.anasexpenses.budget.domain.time.BudgetCycle
import java.time.YearMonth

/**
 * v1 → v2: replace `categories.month` and `alert_events.month` with `cycle_id`,
 * and introduce a `cycles` table populated from each distinct legacy month using the
 * user's saved [legacyCycleStartDay]. Categories and alert_events whose month maps
 * to the same epoch-day range share a single cycle row.
 */
class Migration1to2(
    private val legacyCycleStartDay: Int,
) : Migration(1, 2) {

    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cycles (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                start_epoch_day INTEGER NOT NULL,
                end_epoch_day INTEGER NOT NULL,
                label TEXT,
                created_at_epoch_millis INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_cycles_start_epoch_day ON cycles(start_epoch_day)")

        val now = System.currentTimeMillis()
        val monthToCycleId = HashMap<String, Long>()

        fun ensureCycleFor(month: String): Long {
            monthToCycleId[month]?.let { return it }
            val ym = runCatching { YearMonth.parse(month) }.getOrNull() ?: return -1L
            val range = BudgetCycle.epochDayRangeInclusive(ym, legacyCycleStartDay)
            db.execSQL(
                "INSERT INTO cycles(start_epoch_day, end_epoch_day, label, created_at_epoch_millis) VALUES (?, ?, NULL, ?)",
                arrayOf<Any>(range.first, range.last, now),
            )
            val cursor = db.query("SELECT last_insert_rowid()")
            val newId = cursor.use { c ->
                if (c.moveToFirst()) c.getLong(0) else -1L
            }
            monthToCycleId[month] = newId
            return newId
        }

        // Build cycles for every distinct month referenced in either table.
        val monthCursor = db.query(
            """
            SELECT DISTINCT month FROM categories
            UNION
            SELECT DISTINCT month FROM alert_events
            """.trimIndent(),
        )
        val monthsSeen = ArrayList<String>()
        monthCursor.use { c ->
            while (c.moveToNext()) {
                monthsSeen += c.getString(0)
            }
        }
        for (m in monthsSeen) ensureCycleFor(m)

        // Recreate `categories` with cycle_id and copy data over.
        db.execSQL(
            """
            CREATE TABLE categories_new (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                cycle_id INTEGER NOT NULL,
                name TEXT NOT NULL,
                monthly_target_milli_jod INTEGER NOT NULL,
                excluded_from_spend INTEGER NOT NULL DEFAULT 0,
                created_at_epoch_millis INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO categories_new(id, cycle_id, name, monthly_target_milli_jod, excluded_from_spend, created_at_epoch_millis)
            SELECT c.id,
                   COALESCE((SELECT cy.id FROM cycles cy
                              WHERE cy.start_epoch_day = (
                                SELECT MIN(cy2.start_epoch_day) FROM cycles cy2
                              )), 0),
                   c.name, c.monthly_target_milli_jod, c.excluded_from_spend, c.created_at_epoch_millis
            FROM categories c
            """.trimIndent(),
        )
        // Above placeholder maps everything to the earliest cycle; rewrite per-row by month below.
        for ((month, cycleId) in monthToCycleId) {
            db.execSQL(
                "UPDATE categories_new SET cycle_id = ? WHERE id IN (SELECT id FROM categories WHERE month = ?)",
                arrayOf<Any>(cycleId, month),
            )
        }
        db.execSQL("DROP TABLE categories")
        db.execSQL("ALTER TABLE categories_new RENAME TO categories")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_categories_cycle_id ON categories(cycle_id)")

        // Recreate `alert_events` similarly.
        db.execSQL(
            """
            CREATE TABLE alert_events_new (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                category_id INTEGER NOT NULL,
                cycle_id INTEGER NOT NULL,
                threshold_type TEXT NOT NULL,
                sent_at_epoch_millis INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO alert_events_new(id, category_id, cycle_id, threshold_type, sent_at_epoch_millis)
            SELECT id, category_id, 0, threshold_type, sent_at_epoch_millis
            FROM alert_events
            """.trimIndent(),
        )
        for ((month, cycleId) in monthToCycleId) {
            db.execSQL(
                "UPDATE alert_events_new SET cycle_id = ? WHERE id IN (SELECT id FROM alert_events WHERE month = ?)",
                arrayOf<Any>(cycleId, month),
            )
        }
        db.execSQL("DROP TABLE alert_events")
        db.execSQL("ALTER TABLE alert_events_new RENAME TO alert_events")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_alert_events_category_id_cycle_id_threshold_type ON alert_events(category_id, cycle_id, threshold_type)",
        )
    }
}
