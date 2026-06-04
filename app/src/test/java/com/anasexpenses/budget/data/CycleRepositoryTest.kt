package com.anasexpenses.budget.data

import app.cash.turbine.test
import com.anasexpenses.budget.data.local.entity.CycleEntity
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CycleRepositoryTest : BaseRepoTest() {

    private fun repo() = CycleRepository(db, db.cycleDao())

    @Test
    fun observeAll_emitsCyclesInDescendingStartOrder() = runTest {
        val r = repo()
        val a = db.cycleDao().insert(Builders.cycle(startEpochDay = 100, endEpochDay = 130))
        val b = db.cycleDao().insert(Builders.cycle(startEpochDay = 200, endEpochDay = 230))
        val c = db.cycleDao().insert(Builders.cycle(startEpochDay = 150, endEpochDay = 180))

        r.observeAll().test {
            val items = awaitItem()
            assertEquals(listOf(b, c, a), items.map { it.id })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun getCurrent_withinRange_returnsContainingCycle() = runTest {
        val r = repo()
        val today = LocalDate.of(2024, 10, 15)
        val id = db.cycleDao().insert(
            Builders.cycle(
                startEpochDay = LocalDate.of(2024, 10, 1).toEpochDay(),
                endEpochDay = LocalDate.of(2024, 10, 31).toEpochDay(),
            ),
        )

        val current = r.getCurrent(today)
        assertNotNull(current)
        assertEquals(id, current!!.id)
    }

    @Test
    fun getCurrent_outsideAnyRange_returnsNull() = runTest {
        val r = repo()
        db.cycleDao().insert(
            Builders.cycle(
                startEpochDay = LocalDate.of(2024, 10, 1).toEpochDay(),
                endEpochDay = LocalDate.of(2024, 10, 31).toEpochDay(),
            ),
        )

        val current = r.getCurrent(LocalDate.of(2025, 1, 1))
        assertNull(current)
    }

    @Test
    fun getById_unknownId_returnsNull() = runTest {
        val r = repo()
        assertNull(r.getById(999L))
    }

    @Test
    fun getByEpochDay_inRange_returnsCycle_outOfRange_returnsNull() = runTest {
        val r = repo()
        val start = LocalDate.of(2024, 10, 1).toEpochDay()
        val end = LocalDate.of(2024, 10, 31).toEpochDay()
        val id = db.cycleDao().insert(Builders.cycle(startEpochDay = start, endEpochDay = end))

        assertEquals(id, r.getByEpochDay(start)!!.id)
        assertEquals(id, r.getByEpochDay(end)!!.id)
        assertEquals(id, r.getByEpochDay((start + end) / 2)!!.id)
        assertNull(r.getByEpochDay(start - 1))
        assertNull(r.getByEpochDay(end + 1))
    }

    @Test
    fun startNewCycle_withNoExistingCycle_inserts() = runTest {
        val r = repo()
        val start = LocalDate.of(2024, 11, 1)
        val end = LocalDate.of(2024, 11, 30)

        val newId = r.startNewCycle(start, end, "November")

        val stored = r.getById(newId)!!
        assertEquals(start.toEpochDay(), stored.startEpochDay)
        assertEquals(end.toEpochDay(), stored.endEpochDay)
        assertEquals("November", stored.label)
    }

    @Test
    fun startNewCycle_autoClosesContainingCycle() = runTest {
        val r = repo()
        val oldStart = LocalDate.of(2024, 10, 1)
        val oldEnd = LocalDate.of(2024, 10, 31)
        val oldId = db.cycleDao().insert(
            Builders.cycle(startEpochDay = oldStart.toEpochDay(), endEpochDay = oldEnd.toEpochDay()),
        )

        val newStart = LocalDate.of(2024, 10, 15)
        val newEnd = LocalDate.of(2024, 11, 14)
        val newId = r.startNewCycle(newStart, newEnd)

        val old = r.getById(oldId)!!
        assertEquals(newStart.toEpochDay() - 1, old.endEpochDay)
        val new = r.getById(newId)!!
        assertEquals(newStart.toEpochDay(), new.startEpochDay)
        assertEquals(newEnd.toEpochDay(), new.endEpochDay)
    }

    @Test
    fun startNewCycle_rejectsRangeContainingAnotherCycleStart() = runTest {
        val r = repo()
        // Existing cycle that starts INSIDE the proposed range.
        db.cycleDao().insert(
            Builders.cycle(
                startEpochDay = LocalDate.of(2024, 11, 10).toEpochDay(),
                endEpochDay = LocalDate.of(2024, 11, 20).toEpochDay(),
            ),
        )

        var threw = false
        try {
            r.startNewCycle(
                start = LocalDate.of(2024, 11, 1),
                end = LocalDate.of(2024, 11, 30),
            )
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("expected IllegalArgumentException for colliding start", threw)
    }

    @Test
    fun startNewCycle_endBeforeStart_throws() = runTest {
        val r = repo()
        var threw = false
        try {
            r.startNewCycle(
                start = LocalDate.of(2024, 11, 10),
                end = LocalDate.of(2024, 11, 1),
            )
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("expected IllegalArgumentException for end<start", threw)
    }

    @Test
    fun startNewCycle_blankLabel_storedAsNull() = runTest {
        val r = repo()
        val id = r.startNewCycle(
            start = LocalDate.of(2024, 11, 1),
            end = LocalDate.of(2024, 11, 30),
            label = "   ",
        )
        assertNull(r.getById(id)!!.label)
    }

    @Test
    fun createInitialCycle_insertsAndReturnsId() = runTest {
        val r = repo()
        val id = r.createInitialCycle(
            start = LocalDate.of(2024, 10, 1),
            end = LocalDate.of(2024, 10, 31),
            label = "Onboarding",
        )
        assertEquals("Onboarding", r.getById(id)!!.label)
        assertEquals(1, r.count())
    }

    @Test
    fun createInitialCycle_endBeforeStart_throws() = runTest {
        val r = repo()
        var threw = false
        try {
            r.createInitialCycle(LocalDate.of(2024, 10, 5), LocalDate.of(2024, 10, 1))
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun updateCycle_validRange_persists() = runTest {
        val r = repo()
        val id = db.cycleDao().insert(Builders.cycle(startEpochDay = 100, endEpochDay = 130))
        val existing = r.getById(id)!!

        r.updateCycle(existing.copy(label = "Renamed", endEpochDay = 140))

        val updated = r.getById(id)!!
        assertEquals("Renamed", updated.label)
        assertEquals(140L, updated.endEpochDay)
    }

    @Test
    fun updateCycle_endBeforeStart_throws() = runTest {
        val r = repo()
        val id = db.cycleDao().insert(Builders.cycle(startEpochDay = 100, endEpochDay = 130))
        val existing = r.getById(id)!!

        var threw = false
        try {
            r.updateCycle(existing.copy(endEpochDay = existing.startEpochDay - 1))
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("expected IllegalArgumentException for invalid range", threw)
    }

    @Test
    fun deleteCycle_refusesToDeleteOnlyCycle() = runTest {
        val r = repo()
        val id = db.cycleDao().insert(Builders.cycle(startEpochDay = 100, endEpochDay = 130))

        val ok = r.deleteCycle(id)
        assertFalse(ok)
        assertEquals(1, r.count())
        assertNotNull(r.getById(id))
    }

    @Test
    fun deleteCycle_succeedsWhenMultiplePresent() = runTest {
        val r = repo()
        val a = db.cycleDao().insert(Builders.cycle(startEpochDay = 100, endEpochDay = 130))
        val b = db.cycleDao().insert(Builders.cycle(startEpochDay = 200, endEpochDay = 230))

        val ok = r.deleteCycle(a)
        assertTrue(ok)
        assertEquals(1, r.count())
        assertNull(r.getById(a))
        assertNotNull(r.getById(b))
    }

    @Test
    fun getPrevious_returnsClosestEarlierCycle() = runTest {
        val r = repo()
        val a = db.cycleDao().insert(Builders.cycle(startEpochDay = 100, endEpochDay = 130))
        val b = db.cycleDao().insert(Builders.cycle(startEpochDay = 200, endEpochDay = 230))
        val c = db.cycleDao().insert(Builders.cycle(startEpochDay = 300, endEpochDay = 330))

        assertEquals(b, r.getPrevious(c)!!.id)
        assertEquals(a, r.getPrevious(b)!!.id)
        assertNull(r.getPrevious(a))
    }

    @Test
    fun getPrevious_unknownId_returnsNull() = runTest {
        val r = repo()
        assertNull(r.getPrevious(999L))
    }

    @Test
    fun observeCurrent_emitsContainingCycle() = runTest {
        val r = repo()
        val today = LocalDate.of(2024, 10, 15)
        val id = db.cycleDao().insert(
            Builders.cycle(
                startEpochDay = LocalDate.of(2024, 10, 1).toEpochDay(),
                endEpochDay = LocalDate.of(2024, 10, 31).toEpochDay(),
            ),
        )

        r.observeCurrent(today).test {
            val item = awaitItem()
            assertNotNull(item)
            assertEquals(id, item!!.id)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun count_reflectsInsertsAndDeletes() = runTest {
        val r = repo()
        assertEquals(0, r.count())

        val a = db.cycleDao().insert(Builders.cycle(startEpochDay = 100, endEpochDay = 130))
        db.cycleDao().insert(Builders.cycle(startEpochDay = 200, endEpochDay = 230))
        assertEquals(2, r.count())

        r.deleteCycle(a)
        assertEquals(1, r.count())
    }

    @Test
    fun startNewCycle_defaultsLabelToNull() = runTest {
        val r = repo()
        val id = r.startNewCycle(
            start = LocalDate.of(2024, 11, 1),
            end = LocalDate.of(2024, 11, 30),
        )
        assertNull(r.getById(id)!!.label)
    }

    @Test
    fun startNewCycle_doesNotAutoCloseGapCycle() = runTest {
        val r = repo()
        // Past cycle that ends before the new start; not "containing".
        val oldId = db.cycleDao().insert(
            Builders.cycle(
                startEpochDay = LocalDate.of(2024, 9, 1).toEpochDay(),
                endEpochDay = LocalDate.of(2024, 9, 30).toEpochDay(),
            ),
        )
        val originalEnd = (r.getById(oldId) as CycleEntity).endEpochDay

        r.startNewCycle(
            start = LocalDate.of(2024, 11, 1),
            end = LocalDate.of(2024, 11, 30),
        )

        // Old cycle untouched.
        assertEquals(originalEnd, r.getById(oldId)!!.endEpochDay)
    }
}
